# Player 模块架构

## 账号与存档

Player 是两级数据聚合。账号由 Minecraft 玩家 UUID 标识，保存 language、badges、currency、active-profile、shared-vault 和 trash。`active-profile` 只记录最后一次成功进入的存档，以便持久化结构保持完整；强制选择界面打开期间，运行时明确处于“未进入任何存档”状态。货币、共享仓库和 TradeMarket 订单始终属于账号，不因切换或恢复存档而变化。

每个 profiles.<UUID> 保存独立职业、等级、经验、技能点、生命/魔法/耐力、背包、私有 vault 与 `creation-order`。存档 ID 在创建时由 UUID.randomUUID 生成；改名、选择、回收和恢复均不改变 ID 或创建序号。创建序号在每个账号内从 1 递增，列表始终按它升序排列，因此选择存档不会改变显示顺序。没有 main、profile_2 或玩家自定义 ID，显示名称与身份无关。

PlayerInventorySnapshot 包含 36 格储存栏、4 格盔甲、副手、快捷栏位置和光标物品。class 仍是无行为的 MAGE、ASSASSIN、WARRIOR、ARCHER、SHAMAN 枚举。

## 首次创建与登录

新玩家第一次加入时不创建 Player 聚合或玩家 YAML；清空临时 Bukkit 背包、装备、生命映射和原版等级条并进入强制 Profile UI。选择职业只负责创建并保存第一份存档，然后返回列表；玩家点击某个存档并成功进入后才解除登录门禁。

已有玩家登录也不会自动恢复最后使用的存档，而是先进入无存档状态并显示全部已有存档。输入 `/profile` 时会保存并退出当前存档，同样进入该状态。选择界面被关闭会在下一 tick 重开，使用会话身份和页面 revision 检查避免旧关闭回调干扰新页面。界面始终支持左键进入、右键聊天改名、Shift + 右键移入垃圾桶；列表不显示“当前存档”标记。

## 修改与回滚

进入存档前检查光标为空。退出当前存档时先捕获真实背包并保存，再清除实时 Profile 状态；进入目标存档时应用其快照、等级条和动态 Lore，然后保存账号。即使目标就是最后使用的同一存档，只要玩家处于选择状态，也会执行一次完整进入并发布选择事件。失败时恢复同一 Player 对象；选择状态下继续保持空实时状态，不替换缓存对象，避免其他调用者持有失效引用。

重命名、回收、恢复、彻底删除及管理员修改职业/技能点之前同样同步当前背包，防止回滚覆盖玩家刚刚拿到的物品。具体业务规则由 PlayerModule 返回 PlayerProfileOperationResult，界面负责显示可本地化消息。

## 垃圾桶生命周期

选择界面中没有运行时当前存档，因此可回收列表里的任一存档，但账号至少保留一份正常存档。若回收的是最后使用记录，聚合会选择创建顺序最早的剩余存档作为持久化锚点。回收后从正常存档集合移到 trash，不再占用 profiles.maximum-count 名额。垃圾桶自身有 maximum-count 上限，未到期条目占满时拒绝继续回收，不会自动挤掉旧条目。

回收保存完整 PlayerProfileSnapshot，包括私有仓库及解锁页数，并记录 expires-at。保留期是现实时间，离线和停服照常计算。保留期配置只影响之后回收的条目，不重写既有过期时间。

- 左键垃圾桶条目：恢复到正常存档列表，不自动激活；正常存档名额满时拒绝恢复。
- 右键：打开独立的彻底删除确认页，确认后不可恢复。
- 已到期：立即拒绝恢复；定时扫描每 tick 最多处理一个账号，最终从 YAML 中清除。物理清理可能晚于到期时刻，但不延长恢复窗口。

恢复不回滚账号余额、账号共享仓库、语言、勋章或交易市场。垃圾桶清空也不会删除账号数据。

## 持久化与调度

YamlPlayerStorage 严格读取 schema-version: 1、UUID 和必需字段，没有历史数据迁移或补字段兜底。真实 ItemStack 使用统一 Bukkit 对象流/Base64 编码，保留 Minecraft Component；用于显示的发包副本不参与持久化。

账号文件位于 players/<账号UUID>.yml。一个文件包含正常存档和回收存档；同目录临时文件完成后原子替换，不支持原子移动时采用替换移动。每次写盘在账号对象和分片文件锁内执行。

自动保存采用主线程分批，每个 tick 最多保存一个在线账号，避免异步旧快照覆盖刚完成的 Vault 事务；退出和停服也同步保存。垃圾桶离线扫描使用独立队列，同样每 tick 最多一个账号。批处理不能消除单个大型账号的磁盘成本。

## 配置和使用

- /profile、/profile list：存档管理。
- /profile create：职业选择，新建成功后返回存档列表，不会自动激活。
- /profile：先保存并退出当前存档的实时状态，列表显示全部存档且不标记当前项；选择任意存档后才恢复并进入。
- /profile class <player> <class>、/profile skill <player> <skill> <points>：管理员修改当前存档。
- player.yml 的 profiles.maximum-count：可游玩存档名额；profile-slots 需容纳这些存档。
- profiles.ui.trash：retention-seconds、maximum-count、cleanup-period-ticks、入口、列表和彻底删除确认页。
- 中英文文本位于 player.profile.* 和 player.trash.*；箱子图标、槽位与按钮配置均严格读取 YAML。

测试环境 schema 始终为 1，旧字符串 ID 玩家文件不兼容；部署前备份并另行移走旧测试数据。本次实现不迁移或删除既有服务器数据。本文由 generatePluginDocs 从模板生成。
