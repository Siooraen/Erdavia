# Erdavia Level 模块设计架构

> 对应插件版本：`@VERSION@`  
> 本文件由 Gradle 自动生成，源文件为 `doc/Level模块架构.template.md`。

## 1. 模块边界

Level 模块负责等级规则、经验结算、原版经验条投影、升级表现和奖励扩展点；Player 模块仍是唯一持久化入口。`Player` 领域对象保存 `level` 与当前等级内 `experience`，`players/<uuid>.yml` 的 schema 在测试阶段继续固定为 `1`，不包含历史迁移代码。

```mermaid
flowchart LR
    Source[经验来源/管理员命令] --> Level[LevelModule]
    Level --> Curve[ExperienceCurve]
    Level --> Player[Player 领域数据]
    Level --> Effects[升级 Effects]
    Level --> Hooks[LevelRewardHook]
    Player --> Storage[YamlPlayerStorage]
    Player --> Bar[原版等级与经验条]
```

## 2. 经验曲线、公式与分段策略

`ExperienceCurve` 是策略接口，输入当前等级和最低等级，输出升级到下一级所需的正 `Long`：

- `TableExperienceCurve`：逐级显式表，加载时校验恰好覆盖 `[minimum-level, maximum-level)`。
- `LinearExperienceCurve`：`base + increment × offset`。
- `QuadraticExperienceCurve`：`base + linear × offset + quadratic × offset²`。
- `ExponentialExperienceCurve`：`base × multiplier^offset`。
- `FormulaExperienceCurve`：使用管理员填写的任意合法算术表达式。
- `SegmentedExperienceCurve`：先按当前等级命中唯一分段，再执行该段预编译公式。

`FORMULA` 模式使用 `experience.formula`；`SEGMENTED` 模式使用 `experience.segments`，每段的 `min-level` 与 `max-level` 均为包含边界，并且所有分段必须无重叠、无缺口地覆盖 `[minimum-level, maximum-level)`。每段的 `formula` 会在配置加载时编译为不可变表达式树，获得经验时不会重新解析字符串。

公式变量包括 `level`、`next_level`、`minimum_level`、`maximum_level`、全局 `offset` 和每段从零开始的 `segment_offset`；支持 `+ - * / % ^`、括号，以及 `abs`、`ceil`、`floor`、`round`、`sqrt`、`min`、`max`、`pow`。公式结果必须有限、为正且不超过 `Long`，最后向上取整。配置启用或重载时会预计算验证全部等级，因此除零、非法开方、未知变量、区间缺级等问题会在模块启动阶段直接失败，不会延迟到玩家升级时出现。

## 3. 状态与结算

玩家的 `experience` 是当前等级内经验，不是累计总经验。`addExperience` 使用饱和加法避免 `Long` 溢出，并循环执行：

```text
while level < maximum && experience >= required(level):
    experience -= required(level)
    level += 1
    trigger effects and hooks
```

到达最高等级后经验归零。`setProgress` 与配置重载会调用无奖励的规范化逻辑，把等级限制在最低/最高范围内，并把超出当前需求的经验折算到后续等级。一次跨越多个等级时，每一级都会分别触发升级效果和奖励接口。

## 4. 原版经验条投影

启用 `vanilla-bar.enabled` 后：

- `BukkitPlayer.level = Player.level`。
- `BukkitPlayer.exp = experience / required(level)`。
- 满级进度使用 `max-level-progress`。

`PlayerExpChangeEvent` 在 `capture-vanilla-experience` 开启时把正数原版经验转入 Level 模块，并把事件经验设为零，避免客户端和自定义数据重复增长。加入服务器、配置重载和每次等级数据变化后都会重新同步显示。

## 5. 升级效果与扩展接口

`level-up.effects` 是每次升级都会执行的有序密封效果列表，`level-up.levels.<目标等级>` 则是在到达该等级时追加执行的效果列表。一次跨越多级时，每个到达等级都会分别组合“全局效果 + 当前目标等级效果”，顺序稳定且互不覆盖：

- `MessageLevelUpEffect`：聊天消息。
- `TitleLevelUpEffect`：Title、Subtitle 与淡入/停留/淡出时间。
- `ActionBarLevelUpEffect`：ActionBar。

效果文字先按查看玩家语言解析 `@lang:`，再替换 `{old-level}`、`{level}`、`{experience}`、`{required}`。`level-up.levels` 的键必须位于 `minimum-level + 1` 到 `maximum-level`，因为它表达升级完成后的目标等级。ActionBar 的版本发送细节封装在 `ActionBarUtil`，领域结算器不依赖聊天组件实现。

未来模块通过 `LevelModule.registerRewardHook` 注册 `LevelRewardHook`。钩子收到 `LevelUpContext`，其中包含 Bukkit 玩家、持久化玩家模型和前后等级。技能点模块可以在钩子中增加技能点；单个扩展异常只记录日志，不会中断其他奖励或等级结算。

## 6. 配置和生命周期

Level 模块在 Player 模块之前加载配置，使新玩家可以直接使用 `minimum-level` 初始化。Player 模块仍负责加载和保存数据；Level 模块不创建第二份数据文件。`/erdavia reload` 会重建不可变 `LevelSettings`，规范化在线玩家进度并刷新经验条。

完整默认配置由使用文档中的 `level.yml` 配置块自动嵌入。修改 `minimum-level`、`maximum-level` 或曲线后，应在测试环境确认既有玩家进度的规范化结果。

## 7. 验证边界

- 最低等级必须非负，最高等级必须大于最低等级。
- 每一级需求必须为正数。
- 分段公式必须完整、唯一覆盖所有可升级的当前等级。
- 公式只能使用已声明变量、运算符和函数，计算结果必须有限且能转换为正 `Long`。
- 特定等级效果只能配置可实际到达的目标等级。
- 原版经验条满级进度必须位于 `0.0..1.0`。
- 等级与经验命令只接受合法整数；管理操作需要 `erdavia.level.admin`。
- 固定 schema 为 `1`，新增字段后旧测试数据必须清理重建，不执行迁移。
