# Erdavia Item 模块架构（@VERSION@）

## 装备 HUD

六档品质依次为 COMMON 普通（白）、UNIQUE 独特（绿）、RARE 稀有（蓝）、EPIC 史诗（紫）、LEGENDARY 传说（金）和 PEERLESS 无双（红）。无双使用方形红宝石、金翼边框和王冠旗帜。CRAFTED 自制保持独立。旧服需同步 item.yml、item-visuals.yml、两种语言的 item/display.yml 和 item/definitions.yml，以及 items/equipment 和 items/material 内的示例与自定义品质。最高品质使用 rarity: PEERLESS，示例 ID 为 visuals_peerless。请同步更新资源包并停用旧预览包。没有自动迁移。

装备内容目标宽度为 128 GUI 像素。九宫格贴图左右各保留 6 像素、上下各保留 1 像素透明区，让可见边框与光标分开。武器图标为 20×20 像素，斜向武器越过 16×16 菱形底板，其他装备图标高 18 像素，属性图标高 14 像素，列中心距 26 像素。五项属性点需求均为零或未配置时，跳过图标、占位空行和数值行。任一项非零时展示全部五项，零值使用灰色。基础属性和词条合为一页，仅在存在描述时增加第二页。非零技能需求与职业、等级需求均使用 lore_icons 的 met 和 unmet 图标，技能数字与词条均使用原版字体，页脚用白色标记当前页、黑芯灰边标记其他页，最多两页。F 键帽与页脚文字对齐。装备使用原版字体，仅武器名称加粗。类型图标和旗帜随 Lore 发送，快捷栏仅展示居中的名称。分隔线在同一页的相邻分组间居中显示。HudText.raised 与文字顶点着色器通过保留色将默认武器标题及属性点数行上移 1 像素。默认武器稀有度、斜杠和类型通过 weaponSubtitleMask 同步上移 2 像素，图标和旗帜位置不变。自定义色保持原位，其他界面应避开着色器列出的保留色。Shader 以 GameTime 驱动 14 种图标的斜向扫光和 F 键提示，保留色为 F7FBFA 至 F7FBFC。FE62 加整数百分比驱动 16 和 26 像素进度条，固定词条显示深灰文字且不计入平均值。旗帜通过 F7FBFD 上移 6 像素。总条以绿色通道 98 加上移量编码，单行 12 像素、换行 10 像素，标题上移时再增加 1 像素。总条通过 Lore 上移绘制，避免进入快捷栏名称。请配套更新插件与资源包。所有 PNG 位于资源包的 assets/erdavia/textures 下。font/equipment 按 types、rarity、requirements、pagination 分类，font/inline 用于普通文本，font/relic 用于演示物品，font/map 用于地图。gui/sprites/tooltip 存放九宫格背景和边框。

ItemModule 从 `item-hud.yml` 加载装备卡片设置。ItemViewRenderer 解析普通物品或 CraftModule 生成的装备，仅对匹配模板且已鉴定或无需鉴定的装备启用 EquipmentHud。材料、未鉴定装备和未选中的模板保留原有 ItemLoreRenderer 逻辑。物品栏发包时只修改客户端副本。实际翻页和页数计算使用相同渲染规则。

卡片按查看者的语言和选中存档显示装备类型、攻速、基础属性、五项技能需求、职业、等级、词条与品质。固定词条不计入整体品质。ItemListener 在多页物品的 F 翻页分支更新页码后，仅对当前玩家播放 HudSettings 缓存的 page-turn-sound。刷新物品和单页物品不会触发音效。F 在背包中翻页，描述另起一页。HUD 字体、外框与品质条由配套资源包提供。交易市场追加信息时保留原有字体组件。

装备定义中的可选示例

```yaml
base-stats:
  physical_damage: {min: 300, max: 350}
requirements:
  level: 18
  classes: [WARRIOR]
  skills: {STRENGTH: 12}
  quest:
    name: "星辉试炼"
    permission: "erdavia.quest.starlight"
```

基础属性可继续写单个数值。范围只用于展示。任务行可省略，设置后以查看者是否有对应权限显示勾叉，不负责执行任务或限制穿戴。名称可引用 `@lang:` 文本。

> 本文档是 Item 模块的架构源文档，由 Gradle 在构建时复制生成 `Item模块架构.md`。配置结构以源码和 `src/main/resources/item.yml` 为准。

## 1. 设计目标

Item 模块将“服务端保存的数据”和“玩家看到的物品外观”彻底分离：

```text
ItemStack Component 数据
        ↓
ManagedItemData
        ↓
ItemDefinition / CraftedItemData
        ↓
分类、模板、分页、玩家状态
        ↓
ItemLoreRenderer
        ↓
ItemViewRenderer
        ↓
26.1 Component 发包投影
        ↓
玩家客户端
```

服务端原始物品只保存物品 ID、UUID、鉴定状态、Roll、制作数据等内部数据。Name、Lore、未鉴定材质和 CustomModelData 均属于客户端投影，不写回服务端权威物品，因此玩家切换语言、等级变化、职业变化或翻页时可以实时更新。

模块不在配置中任意声明新的物品大类。可扩展点由 Kotlin 枚举和类型处理器固定，配置只负责创建具体物品和选择模板。

## 2. 类型层次

```text
ItemCategory
├── EQUIPMENT
│   └── EquipmentCategory
│       ├── WEAPON
│       │   ├── BOW
│       │   ├── SPEAR
│       │   ├── SWORD
│       │   ├── WAND
│       │   ├── DAGGER
│       │   ├── TOTEM
│       │   └── CROSSBOW
│       ├── ARMOR
│       │   ├── HELMET
│       │   ├── CHESTPLATE
│       │   ├── LEGGINGS
│       │   └── BOOTS
│       └── ACCESSORY
│           ├── NECKLACE
│           ├── BRACELET
│           └── RING
└── MATERIAL
```

`EquipmentKind.category` 是唯一可信的细分类型来源。物品文件可以写 `equipment.category` 用于可读性和校验；省略时系统根据 `equipment.type` 推导。若两者不一致，物品拒绝加载。

### 2.1 武器

武器拥有 `attack-speed`。它的值必须存在于 `item.yml/attack-speeds`，例如 `VERY_SLOW`、`NORMAL` 或 `FAST`。模板中使用 `{attack-speed}` 显示攻击速度。非武器没有攻击速度；即使模板共用同一行，渲染器也会自动省略包含 `{attack-speed}` 的整行。

### 2.2 装备和饰品

Armor 使用头盔、胸甲、护腿、鞋子；Accessory 使用项链、手镯、戒指。它们与武器共享基础属性、需求、Stats、鉴定和描述模板，但不显示攻击速度行。

### 2.3 材料

材料不能鉴定，也没有 `stats` 或 `identification` 节点，只使用 `properties`。`properties` 的格式与装备 Stats 相同，支持 `fixed/value` 或 `min/max`，但材料不会生成鉴定百分比。材料使用独立的 `templates.material`，因此可以与装备共用占位符体系，又能保持自己的属性展示顺序。

## 3. 具体物品文件

一个 YAML 文件可以包含任意数量的物品，文件名只用于组织，不参与物品 ID 解析。具体物品不再写顶层 `lore`；所有玩家可见 Lore 都来自模板的 `pages`。

### 3.1 Equipment 示例

```yaml
items:
  ember_sword:
    name: "@lang:item.catalog.ember-sword"
    description:
      - "@lang:item.catalog.weapon-lore"
    material: IRON_SWORD
    rarity: LEGENDARY
    custom-model-data: 12001
    generate-uuid: true
    equipment:
      type: SWORD
      category: WEAPON
      attack-speed: FAST
    requires-identification: true
    requirements:
      level: 35
      classes: [WARRIOR, MAGE]
      skills:
        STRENGTH: 24
    base-stats:
      physical_damage: 48
      magic_damage: 12
    stats:
      damage:
        fixed: false
        min: 12
        max: 27
      mana_cost:
        fixed: false
        min: -18
        max: -8
    identification:
      identified:
        override: false
        template: default
      unidentified:
        override: false
        template: default
```

无需鉴定的物品可以省略 `identification`，只保留 `identified` 的模板选择方式：

```yaml
items:
  oracle_ring:
    name: "@lang:item.catalog.oracle-ring"
    material: PAPER
    rarity: RARE
    equipment:
      type: RING
      category: ACCESSORY
    requires-identification: false
    display-template: compact
    stats:
      mana_regen:
        fixed: true
        value: 5
```

Armor 和 Accessory 不需要写 `attack-speed`。即使全局 identified 模板中包含 `{attack-speed}`，该行也不会出现在客户端 Lore 中。

### 3.2 Material 示例

```yaml
items:
  refined_arcane_dust:
    name: "@lang:item.examples.dust-name"
    description:
      - "@lang:item.examples.dust-lore"
    material: GLOWSTONE_DUST
    rarity: RARE
    custom-model-data: 30001
    generate-uuid: false
    display-template: default
    properties:
      damage:
        fixed: false
        min: 5
        max: 7
      mana_regen:
        fixed: true
        value: 5
```

材料的 `generate-uuid: false` 时可以自然堆叠。若某一个材料需要独立追踪，只需在该具体物品覆盖为 `true`，不需要改变材料类型的默认行为。

## 4. Description 规则

`description` 是独立于属性区的说明文本，适用于 Weapon、Armor、Accessory 和 Material。可以写成：

```yaml
# 使用 item.yml/description/default
description: true

# 明确关闭
description: false

# 直接写多语言引用或普通文本
description:
  - "@lang:item.custom.example.description.0"

# 显式控制开关和内容
description:
  enabled: true
  lines:
    - "@lang:item.custom.example.description.0"
```

完全省略 `description` 时，使用 `item.yml/description.enabled` 和 `item.yml/description.default`。因此可以用一个全局开关让所有没有描述的物品自动获得统一说明；单个物品仍可用 `description: false` 关闭。

## 5. 模板和分页

模板位于 `item.yml`：

```yaml
templates:
  identified:
    default:
      name: "{rarity-color}{name}"
      pages:
        - lore:
            - "{attack-speed}"
            - "{base-stats}"
            - "{stats}"
            - "{requirements}"
        - lore:
            - "{description}"
  material:
    default:
      name: "{rarity-color}{name}"
      pages:
        - lore:
            - "{properties}"
            - "{requirements}"
        - lore:
            - "{description}"
```

每一页是一个 `lore` 列表。模板决定基础属性、Stats、需求、稀有度、UUID 和描述的顺序；具体物品只提供数据，不再复制 Lore 排版。identified/unidentified 允许使用模板，也允许使用 `override: true` 提供物品专用的 `name` 和 `pages`。当使用模板时，物品不拥有独立语言节点；编辑器切换回模板会清理所有语言中的 override 文本。

玩家鼠标悬停在物品上按 `F` 时，Bukkit 会产生 `SWAP_OFFHAND` 点击事件。ItemListener 更新 `ItemPageState`，随后 ItemModule 重新发送当前物品投影。页码状态按玩家和物品数据隔离，退出服务器时清理；没有 UUID 的材料使用物品 ID 和制作类型作为短期键。

## 6. 占位符

### 6.1 公共占位符

| 占位符 | 作用 |
| --- | --- |
| `{name}` / `{id}` | 物品名称、物品 ID |
| `{rarity}` / `{rarity-id}` / `{rarity-color}` | 稀有度文本、ID、颜色 |
| `{category}` / `{category-id}` | `EQUIPMENT` 或 `MATERIAL` |
| `{equipment-type}` / `{equipment-type-id}` | 武器、装备或饰品的具体类型 |
| `{equipment-category}` / `{equipment-category-id}` | `WEAPON`、`ARMOR`、`ACCESSORY` |
| `{attack-speed}` | 武器攻击速度；非武器所在行自动隐藏 |
| `{uuid}` | UUID；没有 UUID 的物品所在行自动隐藏 |
| `{custom-model-data}` | 物品 CustomModelData |
| `{identified}` / `{rerolls}` | 鉴定状态、重复鉴定次数；`rerolls` 为 `Int?`，不可鉴定物品没有该占位符值 |
| `{description}` | 展开 description，每行生成一行 Lore；`{lore}` 仅作为兼容别名 |
| `{requirements}` | 按 `requirements.display.lore` 的顺序展开需求 |
| `{base-stats}` / `{all-base-stats}` | 按 `display.base-stats` 或 `base-stat-line` 展开固定基础属性 |
| `{stats}` / `{all-stats}` | 按 `display.stats` 或 `stat-line` 展开鉴定词条 |
| `{properties}` | 按 `material-property-line` 展开材料属性 |
| `{overall%}` | 所有非 fixed 词条实际数值品质百分比的平均值 |

### 6.2 动态 Stats 占位符

对 `damage`、`health`、`mana_regen` 等 `item.yml/stats` 中存在的 ID，可以直接使用：

```text
{damage}       实际显示值，例如 +5/s
{damage%}      该词条相对真实 min/max 的品质百分比
{damage-min}   配置的最小值
{damage-max}   配置的最大值
```

`fixed: true` 的词条只填写 `value`，其品质为 100%，但不会参与 `{overall%}` 平均值。百分比词条内部仍使用浮点数，显示时转换为整数并附加 `value-suffix`；例如内部 `0.44` 可以显示为 `+44%`。普通词条也可以配置后缀，如 `5/s - 7/s`。

`reverse-color: true` 会同时反转颜色和品质方向：负数绝对值越大越好。未反转时，负数绝对值越小品质越高。正负号、颜色和后缀由 `display.value-colors`、词条 `value-suffix` 与 `reverse-color` 共同控制。

### 6.3 Base Stats 占位符

基础属性是固定数值，不参与鉴定百分比：

```text
{base-stats}                 使用 display.base-stats 模板
{all-base-stats}             按 base-stat-line 输出所有基础属性
{base-health}                输出 health 基础属性
{base-physical_damage}       输出 physical_damage 基础属性
```

基础属性只支持纯数值后缀，适合物理伤害、魔法伤害、生命、防御等武器和装备固定面板属性。

## 7. 鉴定与发包

鉴定状态、Roll 和 rerolls 写入 26.1 Component 数据，`ItemDataCodec.SCHEMA_VERSION` 固定为 `1`。鉴定器不会修改玩家看到的 Lore；鉴定完成后重新发送库存、光标和装备栏中的客户端投影。发包监听覆盖容器槽位、容器内容、光标、装备栏、村民交易和交易市场物品。

未鉴定模板可以独立设置 `material` 和 `custom-model-data`。鉴定动画使用配置中的分段 easing 和随机不重复材质帧，但这些动画帧只存在于客户端展示，不会污染物品的原始材质或内部数据。

## 8. Crafted 物品

Craft 模块通过动态 `CraftedItemData` 复用 EquipmentItemDefinition 的渲染器。制作结果的稀有度为 `CRAFTED`，属性由材料 properties 合并并按范围随机。`craft.yml/display.templates` 使用与普通物品相同的 `pages` 模板；武器模板可配置 `attack-speed`，Armor 和 Accessory 不显示该字段。制作所得物品仍支持 `{damage%}`、`{overall%}`、`{description}` 和分页。

## 9. 管理员编辑器

`/item manage` 使用箱子 UI 浏览 `items/equipment` 与 `items/material`，可以编辑：

- 公共名称、description、材质、稀有度、CustomModelData、UUID 开关；
- Equipment 的类型、武器攻击速度、是否鉴定、identified/unidentified 模板或 override；
- override 的名称、分页数量、每页 Lore、未鉴定材质和 CustomModelData；
- 基础属性、Stats/Properties 的 fixed/value/min/max；
- 等级、职业和技能点需求；
- Material 的独立 display-template。

`ItemAdminEditorService` 与新建物品共用 `ItemEdit`。读取界面时使用已加载的翻译，修改文字时才打开对应的 `languages/<语言 ID>/item/custom.yml`。保存前先检查物品和各语言的候选内容，检测到并发修改时拒绝覆盖，写入异常时按逆序撤销已完成的写入。只有成功提交后才发布新快照。切回模板时移除各语言中对应的专属展示键，保留其他物品的翻译。旧版单文件模式继续写入配置的文件。

## 10. 性能和一致性

- `ItemPacketProjector` 先从 NMS 物品读取 `CUSTOM_DATA`。空槽、无组件或非 Erdavia 物品沿用原对象。只为成功解析的物品生成独立的 Bukkit 展示副本，容器和装备列表在第一个槽位变化时才复制。原始包可继续供其他查看者使用。
- `ItemModule` 将设置与物品定义作为同一份快照发布。市场按名称过滤和公会日志只调用 `ItemViewRenderer.displayName`，跳过物品克隆与 Lore 分页。
- 游戏内编辑只刷新当前定义，不递归重载全部物品；语言变化只刷新语言快照。
- 物品栏事件使用合并的一 tick 刷新，避免拖拽产生大量重复发包。
- 通过 `ItemPageState` 保存短期翻页状态，不把页码写入物品或玩家存档。
- 原始 ItemStack 永远保留内部 Lore；客户端投影由 packet projector 临时生成，避免创造模式、堆叠和移动物品时把可见 Lore 写回服务端。
