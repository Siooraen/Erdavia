# Player 模块架构

适用于 Erdavia `@VERSION@`。

## 账号与存档

Player 是两级数据聚合。账号由 Minecraft 玩家 UUID 标识，保存 language、badges、currency、active-profile、shared-vault 和 trash。`active-profile` 记录持久化时选中的存档 ID，回收后可指向剩余的最早存档或为空。强制选择界面打开期间，运行时明确处于“未进入任何存档”状态。货币、共享仓库和 TradeMarket 订单始终属于账号，不因切换或恢复存档而变化。

每个 profiles.<UUID> 保存独立职业、等级、经验、技能点、生命/魔法/耐力、背包、私有 vault 与 `creation-order`。存档 ID 在创建时由 UUID.randomUUID 生成；改名、选择、回收和恢复均不改变 ID 或创建序号。创建序号在每个账号内从 1 递增，列表始终按它升序排列，因此选择存档不会改变显示顺序。没有 main、profile_2 或玩家自定义 ID，显示名称与身份无关。

PlayerInventorySnapshot 包含 36 格储存栏、4 格盔甲、副手、快捷栏位置和光标物品。class 仍是无行为的 MAGE、ASSASSIN、WARRIOR、ARCHER、SHAMAN 枚举。

## 首次创建与登录

新玩家第一次加入时不创建 Player 聚合或玩家 YAML；清空临时 Bukkit 背包、装备、生命映射和原版等级条并进入强制 Profile UI。选择职业只负责创建并保存第一份存档，然后返回列表；玩家点击某个存档并成功进入后才解除登录门禁。

已有玩家登录也不会自动恢复最后使用的存档，而是先进入无存档状态并显示全部已有存档。输入 `/profile` 时会保存并退出当前存档，同样进入该状态。选择界面被关闭会在下一 tick 重开，使用会话身份和页面 revision 检查避免旧关闭回调干扰新页面。界面始终支持左键进入、右键聊天改名、Shift + 右键移入垃圾桶；列表不显示“当前存档”标记。

## 修改与回滚

进入存档前检查光标为空。退出当前存档时先捕获真实背包并保存，再清除实时 Profile 状态；进入目标存档时应用其快照、等级条和动态 Lore，然后保存账号。即使目标就是最后使用的同一存档，只要玩家处于选择状态，也会执行一次完整进入并发布选择事件。失败时恢复同一 Player 对象；选择状态下继续保持空实时状态，不替换缓存对象，避免其他调用者持有失效引用。

重命名、回收、恢复及管理员修改职业/技能点之前同样同步当前背包，防止回滚覆盖玩家刚刚拿到的物品。具体业务规则由 PlayerModule 返回 PlayerProfileOperationResult，界面负责显示可本地化消息。

## 垃圾桶生命周期

选择界面中没有运行时当前存档，因此可回收列表里的任一存档，包括最后一份存档。正常存档为空时，玩家须新建或恢复后再选择进入。若回收的是最后使用记录，聚合会选择创建顺序最早的剩余存档作为持久化锚点。回收后从正常存档集合移到 trash，不再占用 profiles.maximum-count 名额。垃圾桶自身有 maximum-count 上限，未到期条目占满时拒绝继续回收，不会自动挤掉旧条目。

回收保存完整 PlayerProfileSnapshot，包括私有仓库及解锁页数，并记录 expires-at。保留期是现实时间，离线和停服照常计算。保留期配置只影响之后回收的条目，不重写既有过期时间。

- 左键垃圾桶条目：恢复到正常存档列表，不自动激活；正常存档名额满时拒绝恢复。
- 右键不执行操作。回收的存档只能在保留期结束后由系统清除。
- 已到期：立即拒绝恢复；定时扫描每 tick 最多处理一个账号，最终从 YAML 中清除。物理清理可能晚于到期时刻，但不延长恢复窗口。

恢复不回滚账号余额、账号共享仓库、语言、勋章或交易市场。垃圾桶清空也不会删除账号数据。

## 断线与选档

玩家账号和当前游戏存档有不同的生命周期。登录和运行 `/profile` 时，账号仍提供语言、共享余额与垃圾桶。`getOrNull` 只对已进入存档的玩家返回数据。账号读取失败会阻止进入，避免把不可读文件当成空账号。进入选档界面前先保存，写入失败则保留当前存档。选档时 `ProfileSelectionGuard` 拦截伤害、拾取、普通交互和其他命令，防止临时背包获得随后会被覆盖的物品。

1. 原版容器可能在 [PlayerQuitEvent](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/player/PlayerQuitEvent.html) 前关闭。`DisconnectInventory` 检查 [关闭原因](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/inventory/InventoryCloseEvent.Reason.html) 和连接状态，在断线时接管光标并清空原槽。普通关闭界面仍由原有逻辑处理。
2. 鉴定、自制等界面先归还输入。退出回调在 `HIGHEST` 阶段将光标物品放回储存栏，剩余数量写入 `inventory.cursor`，再捕获背包、装备、副手和生命。选档期间断开时不会用空背包覆盖原存档。
3. 恢复先完整解码，再修改实时物品栏。在死亡画面退出且当前生命为零时，重进按最大生命恢复，沿用死亡后实际保存的背包。
4. 退出写入失败会把数据留在内存中，每 100 tick 重试。重连优先取这份数据，停服时再次尝试写入。直接关掉客户端要等服务器检测到连接断开。强制结束服务端进程、断电或长期磁盘故障仍有未保存风险。

## 持久化与调度

YamlPlayerStorage 严格读取 schema-version: 1、UUID 和必需字段，没有历史数据迁移或补字段兜底。真实 ItemStack 使用统一 Bukkit 对象流/Base64 编码，保留 Minecraft Component；用于显示的发包副本不参与持久化。

账号文件位于 players/<账号UUID>.yml。一个文件包含正常存档和回收存档；同目录临时文件完成后原子替换，不支持原子移动时采用替换移动。每次写盘在账号对象和分片文件锁内执行。

自动保存采用主线程分批，每个 tick 最多保存一个在线账号，避免异步旧快照覆盖刚完成的 Vault 事务；退出和停服也同步保存。启动和重载校验仓库容量时，`AccountDirectory` 同时索引名称、存档摘要与最早回收到期时间。定时任务只为到期账号排队，每 tick 最多读取一个账号。批处理不能消除单个大型账号的磁盘成本。

## 配置和使用

- /profile、/profile list：存档管理。
- /profile create：职业选择，新建成功后返回存档列表，不会自动激活。
- /profile：先保存并退出当前存档的实时状态，列表显示全部存档且不标记当前项；选择任意存档后才恢复并进入。
- /profile class <player> <class>、/profile skill <player> <skill> <points>：管理员修改当前存档。
- player.yml 的 profiles.maximum-count：可游玩存档名额；profile-slots 需容纳这些存档。
- `profiles.ui.trash` 控制保留时间、容量、清理周期、入口和列表。
- `profiles.ui.blindness` 控制选档失明效果，离开时还原原有效果。
- 中英文文本位于 player.profile.* 和 player.trash.*；箱子图标、槽位与按钮配置均严格读取 YAML。

测试环境 schema 始终为 1，旧字符串 ID 玩家文件不兼容；部署前备份并另行移走旧测试数据。本次实现不迁移或删除既有服务器数据。本文由 generatePluginDocs 从模板生成。
