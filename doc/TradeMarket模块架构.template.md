# Erdavia Currency 与 TradeMarket 模块架构

> 对应插件版本：`@VERSION@`
> 本文件由 Gradle 自动生成，源文件为 `doc/TradeMarket模块架构.template.md`。

## 1. 数据归属

货币余额不是单独账户文件，而是 `Player` 聚合的一部分：

```text
players/<uuid>.yml
├── schema-version: 1
├── profiles.<存档 UUID>.class
├── profiles.<存档 UUID>.skill-points
└── currency
```

`CurrencyModule` 负责范围校验、显示格式和串行转账，`PlayerModule` 继续负责在线缓存及原子写盘。新玩家余额取自 `currency.yml/default-balance`；最大余额由 `maximum-balance` 约束。测试环境 schema 固定为 `1`，没有迁移或缺失字段兜底。

市场订单保存在 `plugins/Erdavia/trademarket-data.yml`，schema 同样固定为 `1`。配置文件 `trademarket.yml` 只描述规则和 UI，不混入运行时订单。

## 2. 托管订单模型

```kotlin
data class TradeListing(
    val id: UUID,
    val sellerId: UUID,
    val sellerName: String,
    val price: Long,
    val createdAt: Long,
    val itemId: String,
    val category: ItemCategory,
    val equipmentType: EquipmentKind?,
    val requirements: ItemRequirements,
    val item: ItemStack,
)
```

上架时从玩家主手移除整个原始 `ItemStack` 并交给市场托管，不按定义重新生成。Bukkit 对象流保存完整物品，因此数量、UUID、鉴定 Roll、`rerolls`、自制范围和 `minecraft:custom_data/erdavia` Component 都随同一个物品保留。撤单或购买时返还该托管物品的副本；背包已满则掉落在玩家位置。

订单另外保存类别、装备细分类型和需求快照。这些字段是搜索索引，不代替物品 Component，也不会被写回物品。需求快照让市场无需在每次筛选时重新解析 YAML。

## 3. 搜索状态

每名在线浏览者拥有独立的 `MarketSearchState`：

- 本地化显示名称关键词。
- `ANY`、`EQUIPMENT`、`MATERIAL` 或具体 `EquipmentKind`。
- 最低/最高等级需求。
- 职业需求。
- 一个技能点类型及其最低/最高需求。
- `NEWEST`、`OLDEST`、`CHEAPEST`、`MOST_EXPENSIVE` 排序。

名称搜索只在设置关键词时调用 `ItemViewRenderer.displayName` 生成本地化名字，跳过物品克隆和 Lore 分页，再去除颜色后进行不区分大小写的包含匹配。其他筛选直接读取订单索引。排序使用订单 UUID/创建时间作为稳定次级键，避免同价订单翻页时顺序抖动。

## 4. 箱子 UI 状态机

```mermaid
flowchart LR
    Browse[市场浏览] --> Search[聊天输入名称]
    Browse --> Filters[类型/等级/职业/技能筛选]
    Browse --> ConfirmBuy[购买确认]
    Browse --> Mine[我的上架]
    Mine --> ConfirmCancel[撤单确认]
    ConfirmBuy --> Transaction[购买事务]
    ConfirmCancel --> EscrowReturn[返还托管物品]
```

`TradeMarketMenus` 只处理页面与交互状态，`TradeMarketInputController` 统一接管一次性聊天输入，`TradeMarketService` 处理业务事务，`TradeMarketStorage` 只处理 schema 与原子文件替换。菜单层不直接修改余额或订单文件。

UI 的标题、按钮材质、槽位、按钮文字、订单追加 Lore、提示信息和日期格式均来自 `trademarket.yml` 与双语语言文件。玩家切换语言后重新打开页面即可看到对应语言的物品名、需求 Lore 和市场文本。

## 5. 发包 Lore 与市场追加信息

普通受管物品携带 Erdavia Component，出站时会被 `ItemPacketProjector` 重新渲染。如果市场直接在这类图标上追加价格 Lore，投影器会用正常物品 Lore 覆盖它。

市场因此使用以下顺序创建图标：

1. `ItemViewRenderer.render(rawItem, viewer)` 按查看玩家语言和属性生成最终 Name/Lore，并实时显示需求勾叉。
2. `ItemComponentCodec.removeManagedData` 只从预览副本移除 `minecraft:custom_data` 下的 `erdavia` 子节点，保留其他插件数据。
3. 在无业务 Component 的预览副本上追加卖家、价格、时间和点击提示。
4. 点击逻辑使用菜单闭包中的订单 UUID，不信任图标 Lore 或 Component。

真实托管物品从未经过这一步，权威 Component 保持不变。

## 6. 购买一致性与回滚

`TradeMarketService` 在主线程串行核对订单并执行变更。`InventoryTransaction` 记录背包、装备、副手、光标和账号余额，完成变更后立即保存玩家文件。

1. 上架时移除主手整组物品，保存玩家数据，再保存含新订单的候选集合。成功后发布内存订单。
2. 购买时根据订单 UUID 重新检查所有权、余额和卖家余额上限。先扣买家余额并加入物品，再写入买家文件、卖家文件和移除订单后的市场文件。只有最后一步成功才移除内存订单。重复购买同一订单只会成功一次。
3. 撤单时核对卖家 UUID，返还原有物品并保存背包，再移除订单。
4. 背包放不下的物品只在所有文件保存成功后才掉落。写入异常时尝试恢复原背包和双方余额，反向补写已提交的数据。市场保留原订单，日志记录操作与错误。

每个文件分别写入同目录临时文件再替换。多份 YAML 没有共同的事务日志，服务端进程在两次写盘之间被强杀或补写再次失败时，仍需通过备份核查。

## 7. 性能边界

- 配置只在启用或重载时解析。
- 订单常驻内存，浏览不会反复读取磁盘。
- 市场文件只在改变订单集合时保存，不在翻页或筛选时写盘。
- 非名称筛选只比较预计算索引。
- 每次菜单只为当前页生成物品预览。
- Player 在线对象继续复用 `PlayerModule` 缓存；离线卖家只在交易时读取一次。

## 8. 扩展点

后续可在不修改 UI 状态机的情况下扩展：上架税、成交税、订单到期、离线成交邮件、分页数据库查询、跨服锁或价格历史。若加入税费，应把税额计算放入服务事务并将显示值作为占位符交给 UI，不应从 Lore 反向解析业务数据。
