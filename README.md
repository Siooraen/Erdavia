# Erdavia

基于 TabooLib、Gradle Kotlin DSL 与 Kotlin 编写的模块化 Paper 服务端插件。包含 16 个模块，覆盖语言、基础规则、MOTD、存档、个人仓库、等级、聊天、好友、公会、Tab、探索地图、物品、自制、货币、交易市场和勋章。

## 环境与版本

- TabooLib Gradle Plugin: `2.0.38`
- TabooLib: `6.3.0-9627760`
- Kotlin: `2.4.20`
- Gradle Wrapper: `8.14.4`
- Minecraft/Paper: `26.1+`（NMS 编译映射 `v260100`）
- 构建使用 JDK 21（Gradle 8.14.4 不支持使用 JDK 26 启动）；运行环境跟随对应 Paper 版本要求，26.1 服务端使用 Java 25+。

## 构建

Windows：

```powershell
.\gradlew.bat build
```

Linux/macOS：

```bash
./gradlew build
```

构建同时输出 `dist/Erdavia-1.7.2.jar` 和 `dist/Erdavia-Pack-26.1.2.zip`。离线构建可将 `paperLibraries` 指向 Paper 26.1.2 build 74 的 libraries 目录，路径包含中文时推荐设置环境变量 `ORG_GRADLE_PROJECT_paperLibraries`。Paper 和 Adventure 由服务端提供。

## 地图与装备展示

停服后只保留一个 Erdavia 插件，移走单独的 ErdaviaHUD 插件。客户端启用配套 ZIP，停用旧 HUD 资源包。旧探索记录可在停服后从 `plugins/ErdaviaHUD/trails` 复制至 `plugins/Erdavia/trails`，不要覆盖已有记录。

使用 `/atlas small` 打开地图，`/atlas large` 展开，`/atlas off` 关闭。普通装备、自制装备的卡片由 Item 模块渲染，鼠标悬停在背包物品上按 F 翻页。详见 [地图架构](doc/Map模块架构.md) 与 [装备 HUD](doc/Item模块架构.md)。

查看[使用文档](doc/使用文档.md)、[多语言与配置](doc/多语言与配置.md)和[架构文档目录](doc/README.md)。该文件会在执行 `build` 时自动更新，也可以单独执行 `.\gradlew.bat generatePluginDocs` 重新生成。

Item 模块的分层、数据流、需求判断、鉴定状态机、游戏内文件后台和发包机制详见 `doc/Item模块架构.md`；等级曲线、经验结算和奖励扩展点详见 `doc/Level模块架构.md`；货币、订单托管、交易事务和市场 UI 详见 `doc/TradeMarket模块架构.md`。这些文档都会在构建时从模板更新。

## MOTD 配置

首次启动后编辑 `plugins/Erdavia/motd.yml`：

- `enabled`: 是否启用 MOTD。
- `motds`: MOTD 文本池，每次服务器列表 Ping 随机选择一条；使用 `\\n` 换行。
- `{online}`: 当前在线人数。
- `{max_players}`: 服务端最大人数。
- `max-players`: 覆盖客户端看到的最大人数，`-1` 表示不覆盖。
- 支持 Bukkit `&` 颜色代码。

修改后执行 `/erdavia reload` 重载，权限节点为 `erdavia.admin`，默认仅 OP 可用。

## 基础模块

`basic.yml` 提供与 Cres Basic 类似的基础服务器能力：虚空保护、首次进入/重生出生点、合成与配方显示限制、容器和方块交互限制、世界特性与传送原因限制、展示实体保护、投射物清理、死亡消息、彩色告示牌和可选命令白名单。

基础模块命令均可直接执行：

- `/heal [玩家]`：恢复生命、饥饿、饱和度并清除燃烧。
- `/gamemode <模式> [玩家]`（别名 `/gm`）：设置游戏模式。
- `/flyspeed <速度|reset> [玩家]`（别名 `/fs`）：设置飞行速度。
- `/walkspeed <速度|reset> [玩家]`（别名 `/ws`）：设置行走速度。
- `/setspawn`：设置当前世界出生点。
- `/lore add|insert|remove|name`：修改手中物品名称与描述。

公开帮助命令为 `/ehelp`。管理权限为 `erdavia.basic.admin`，规则绕过权限为 `erdavia.basic.bypass`，帮助权限为 `erdavia.basic.help`。

## 玩家数据模块

玩家完成第一次职业选择后，数据才会保存到 `plugins/Erdavia/players/<uuid>.yml`，并分为账号级数据和多个 profile 存档：

- 账号级：UUID、最后已知玩家名、`language`、`badges`、`currency`、`active-profile`。
- 存档级：`health`、`max-health`、`mana`、`max-mana`、`stamina`、`max-stamina`、`level`、`experience`、`class`、`skill-points`。
- 存档级背包：36 格储存栏、4 格盔甲、副手和快捷栏位置；切换存档会完整替换这些内容。

第一次加入的玩家没有默认存档，也不会提前生成玩家 YAML；登录后会被强制打开不可跳过的 Profile 箱子 UI，必须新建存档并选择 `MAGE`、`ASSASSIN`、`WARRIOR`、`ARCHER` 或 `SHAMAN`。已有玩家每次登录也必须在该 UI 中确认一个存档。关闭强制 UI 后会在下一 tick 自动重新打开；选择完成后可通过 `/profile` 先保存并退出当前存档，再在按创建顺序排列的完整列表中切换、重命名、回收或继续创建。新建存档后返回列表，不会自动进入；切换保存失败会回滚到原存档。`player.yml` 可以配置全部 UI 槽位、图标材质、CustomModelData、新玩家资源上限、自动保存周期以及耐力消耗与恢复速度。

当前 `class` 仅提供 `MAGE`、`ASSASSIN`、`WARRIOR`、`ARCHER`、`SHAMAN` 五个无行为枚举，供未来独立 Class 模块使用。货币与 TradeMarket 始终绑定账号 UUID，所有存档共享。

玩家用 `/language` 查看语言偏好，`/lang zh`、`/lang en` 切换默认中英文。语言归账号所有。新安装的翻译按 `languages/<语言 ID>/` 和模块拆分。旧版 `language.yml` 中的 `file` 单文件配置仍可读取。见[添加语言与修改翻译](doc/多语言与配置.md)。

客户端强制退出后，服务器检测到断线时会归还菜单输入并保存背包。光标上装不下的物品会随对应存档恢复。临时写盘失败时会保留待写入的账号并重试。进程强杀或断电仍可能丢失未落盘的变更。见[断线与存档恢复](doc/Player模块架构.md)。

其他模块可通过 `PlayerModule[playerUuid]` 读取在线数据，使用 `PlayerModule.load(playerUuid)` 读取离线数据，并使用 `PlayerModule.save(player)` 显式保存。`Player` 类提供带范围约束的 `setHealth`、`setMana`、`consumeMana`、`setStamina`、`consumeStamina` 等接口。

## Vault 与存档垃圾桶

存档 ID 使用 UUID，改名与恢复会保留 ID。选档列表中的任意存档都可回收，回收条目不占正常名额。默认保留 7 天、最多 20 份，左键可恢复，保留期满后自动清理。离线与停服计入保留期限。所有正常存档都回收后，玩家必须先恢复或创建存档才能进入游戏。

Vault 提供账号共用与存档独立仓库，默认各一页，按顺序付费解锁，默认最大 11 页。管理员用 /vault block add [shared|private] 登记准星方块，玩家只能右键入口打开。/vault block remove 取消登记，/vault block list 查看入口；管理权限 erdavia.vault.admin 默认 OP。vault.yml 配置两种仓库的页数上限、每页费用、存储槽、翻页/跳页/切换按钮和购买确认界面。next 按钮会在翻页、解锁、已达上限三种状态间切换，默认底部提供 1/3/5/7/9/11 快速跳转。

每次有效存取将背包、光标、仓库和余额一起保存，失败回滚。物品保存原始数据，Lore 继续由 Item 模块发包渲染。恢复存档包括私有仓库和已购买页数，不回滚账号货币/共享仓库。

详见 [Vault 模块](doc/Vault模块架构.md) 与 [Player 模块](doc/Player模块架构.md)。玩家数据 `schema-version` 仍为 `1`，此版本不迁移旧字符串 ID。

## 等级模块

`level.yml` 可设置最低/最高等级，并选择逐级经验表、内置函数、自定义公式或分段公式。表达式支持等级/偏移变量、常用算术运算与函数；分段必须完整覆盖全部可升级等级，并在加载时一次性编译和验证。等级数字和当前等级内经验可以映射到原版等级条，原版经验来源也可转换为 Erdavia 经验。

升级效果支持聊天消息、Title 与 ActionBar；`level-up.effects` 对全部等级生效，`level-up.levels.<等级>` 可追加特定等级效果。未来技能点等模块可注册 `LevelRewardHook` 获取升级上下文。玩家使用 `/level` 查看进度，管理员使用 `/level add` 与 `/level set` 修改在线玩家数据，权限为 `erdavia.level.admin`。

## 聊天模块

`chat.yml` 提供全局聊天、私信、回复、屏蔽和聊天昵称功能：

- `/msg <玩家> <消息>`（别名 `/tell`、`/w`）发送私信。
- `/reply <消息>`（别名 `/r`）回复最近一次私信。
- `/ignore add|remove <玩家>` 管理屏蔽列表，直接输入 `/ignore` 查看在线屏蔽对象。
- `/nickname [昵称]`（别名 `/nick`）设置聊天显示名称，不带参数可查看当前名称。

聊天格式支持 `{player}`、`{display_name}`、`{message}` 占位符。模块数据保存在 `plugins/Erdavia/chat-data.yml`，包括昵称、屏蔽 UUID 和最近私信对象。修改配置后使用 `/erdavia reload` 重载。

## 好友模块

好友关系绑定账号 UUID，不绑定 Profile；关系为双向，申请支持在线与离线目标，名称解析使用玩家历史数据中的 `last-known-name`。命令包括 `/friend`、`/friend add <玩家名>`、`/friend remove <玩家名>`、`/friend accept <玩家名>`、`/friend deny <玩家名>` 和 `/friend cancel <玩家名>`。好友、收件申请和发件申请分别使用可配置箱子 UI，切换标签时直接替换菜单，不关闭旧菜单，因此不会造成光标归中。

好友数据集中保存于 `plugins/Erdavia/friend-data.yml`，schema 固定为 `1`，关系、申请和离线接受通知使用一次原子替换提交。申请有效期、数量上限、排序、头颅 Lore、删除确认、好友私信名称格式、好友上线 Toast 和聊天通知均配置在 `friend.yml`，所有可见文字位于中英文语言文件。Chat Ignore 任一方向存在时，双方不能新建好友申请；已有好友会标记为“已屏蔽”，不会发送上线 Toast，解除屏蔽后自动恢复好友样式。

## 公会和 Tab

使用 `/g` 打开公会菜单。公会包含六级 Rank、邀请审批、聊天、旗帜、等级、操作记录及两类共享仓库。存取以一组为单位，成员正在查看的仓库会同步更新。详见 [Guild 模块](doc/Guild模块架构.md)。

Tab 展示服务器玩家、好友、队伍和公会四列，逐名玩家渲染。首次发送 80 个位置，后续只发送发生变化的行。标题、空列表提示和头像模式在 `tab.yml` 中配置。详见 [Tab 模块](doc/Tab模块架构.md)。

## 勋章模块

`/badge` 供 OP 打开勋章管理箱子，可新增、修改、删除勋章，并向已有玩家数据的在线或离线玩家发放和收回勋章。`/badges`（别名 `/medals`）供玩家查看自己拥有的勋章。

勋章定义及 UI 标题、行数、槽位、按钮材质和文字均位于 `badge.yml`。勋章图标固定使用 `PAPER`，每个勋章可独立配置 `custom-model-data` 供资源包显示不同外观；品质可配置 `display-name` 和颜色。物品 Lore 通过 `display.lore`、`display.admin-lore` 模板渲染，可调用勋章简介、品质和获取方式等字段。玩家拥有的勋章 ID 随 Player 模块保存到 `players/<uuid>.yml`。

## 物品模块

物品类别由代码固定为 `equipment` 与 `material`；装备再固定分为 `WEAPON`、`ARMOR`、`ACCESSORY` 三组，具体包含弓、长枪、剑、法杖、匕首、图腾、弩、头盔、胸甲、护腿、鞋子、项链、手镯和戒指。`item.yml` 只保存全局模板、稀有度、基础属性/词条显示和鉴定 UI；具体物品位于 `plugins/Erdavia/items/equipment/**/*.yml` 与 `items/material/**/*.yml`，每个文件的 `items` 映射可定义任意数量物品，文件名不参与 ID 或业务逻辑。具体物品不再写顶层 `lore`，Name/Lore 完全由 identified、unidentified 和 material 的 `pages` 模板渲染。武器可以配置 `attack-speed`，Armor 和 Accessory 共用模板时会自动隐藏攻击速度行。`description` 支持全局默认、每物品启用/关闭和自定义多语言文本。装备的 `base-stats` 是物理伤害、魔法伤害、生命等固定纯数值，使用独立模板且不参与鉴定；`stats` 独占鉴定和重复 Roll，`{damage%}` 与 `{overall%}` 根据最终实际值在实际范围中的位置计算。材料使用不可鉴定的静态 `properties` 和独立 material 模板。词条 `value-suffix` 支持如 `6/s`、`5/s - 7/s` 的显示，百分比词条内部保持浮点、显示为整数百分比。玩家悬停物品按 F 可在模板分页间切换。真实物品只保存 `minecraft:custom_data` Component 和内部 Lore，玩家名称/Lore 由 26.1 NMS 出站包投影生成。

装备和材料均支持等级、职业和技能点 `requirements`。`{requirements}` 会依据查看玩家当前 Player 数据动态显示绿色勾或红色叉。自制装备从材料继承需求：等级和每项技能取最高值，非空职业集合取交集；自制武器模板可以配置默认攻击速度。

具体装备类型固定为 `BOW`、`SPEAR`、`SWORD`、`WAND`、`DAGGER`、`TOTEM`、`CROSSBOW`、`HELMET`、`CHESTPLATE`、`LEGGINGS`、`BOOTS`、`NECKLACE`、`BRACELET`、`RING`；`WEAPON`、`ARMOR`、`ACCESSORY` 只作为上层分类，不是可制作的具体类型。

- `/item give <玩家> <物品ID> [数量]`：OP 发放物品。
- `/item inspect`：OP 检查主手物品原始数据。
- `/item raw`：OP 查看主手物品在服务端保存的原始 Name 与 Lore。
- `/item manage`：OP 使用箱子 UI 浏览 `items` 子目录和文件、新建 YAML 与物品，并编辑公共字段、description、材质模板、武器攻击速度、鉴定模板/覆盖、覆盖分页、装备类型、Base Stats、Stats、Properties 及中英文文本；模板模式会自动清理不再使用的独立语言节点。
- `/item identifier [remove]`：OP 创建或移除村民鉴定师。
- `/identify`（别名 `/identifier`）：打开与 NPC 相同的一行鉴定界面。

## 自制模块

`/craft`（别名 `/workbench`）打开三行工作台 UI。玩家可向前八个材料槽放入 1 至 8 件 Erdavia `material`，使用类型按钮选择任意装备细分类型，再点击制作按钮生成固定为 `CRAFTED`（独特）稀有度的装备。

同名材料属性会先分别累加最小值和最大值；只有所有贡献项均为固定值时，合并词条才保持固定。可变区间在制作时生成一次 Roll，并复用 Item 模块的 `{damage}`、`{damage%}`、`{overall%}`、`{stats}` 等占位符。`craft.yml` 可配置 UI、每类装备选用的分页展示模板、材质、CustomModelData、名称和武器默认攻击速度。材料来源、装备类型、合并范围、Roll 与 UUID 会持久化到 Component，因此服务器重启或之后修改材料定义不会破坏已制成装备。

自制装备同样只在出站包副本上生成可见名称与 Lore；服务端原物品只包含 `minecraft:custom_data/erdavia` 和内部 Lore 镜像。

## 货币与交易市场

`/money` 查看余额，`/money pay` 转账；管理员可使用 `set/add/take`。`/market` 打开交易市场，`/market sell <价格>` 托管上架主手整组 Erdavia 物品，`/market mine` 管理自己的订单。

市场支持本地化名称、类别、具体装备类型、等级需求、职业需求和技能点需求筛选，以及最新、最老、最便宜、最贵排序。订单保存原始 ItemStack，购买和撤单不会重新生成物品；UUID、Roll、重复鉴定次数、自制数据与 Component 均保持不变。运行数据使用 schema `1` 保存到 `trademarket-data.yml`。

## 扩展新模块

1. 实现 `ErdaviaModule` 接口。
2. 将模块加入 `ModuleManager` 的模块列表。
3. 在模块内部维护自己的监听器、配置与状态。

模块按依赖顺序启用和重载。启动失败时已启用的模块会逆序清理，重载失败时返回出错模块名称。正常停服也按逆序清理。
