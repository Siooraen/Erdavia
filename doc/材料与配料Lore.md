# 材料与配料 Lore

本次只改发包展示。原始物品、工作台输入、属性结算和配方不变。展示等级不检查玩家副职业，展示品质不改变内部稀有度，也不改变市场过滤逻辑。旧工作台仍可能将材料上的需求和词条传给成品。

## 使用

同时更新 dist 中的插件和资源包，重启服务端并启用匹配的资源包。客户端重新加载资源包可按 F3 + T。在背包中悬停时按交换副手键（默认 F）翻页。右下角按键复用装备的周期按压着色器，实际翻页音效读取 item-hud.yml 的 page-turn-sound。

管理员示例（将 Steve 换为在线玩家名）：

- /item give Steve titan_ore  查看材料采集需求和来源
- /item give Steve celestial_core  查看配料耐久、技能需求、词条和相邻效果
- /item give Steve sage_ink  查看配料持续时间

## 配置

在 plugins/Erdavia/professions.yml 的 items 下使用已有 items/material 中的物品 ID。这里只定义显示角色，INGREDIENT 不会创建新的存储类型。没有匹配的 ID 时保留原模板。关闭 item-hud.yml 或 item-visuals.yml 中的 enabled 也会保留原展示。中英文文本在 languages/{语言}/item/supply.yml。

- display.crafting.order 必须恰好包含七项工艺各一次。columns 取 1 至 4，spacing 为图标组间距，name-color 为六位 RGB。名称超宽时提前换行。工艺图标与装备的攻速、基础属性图标统一按 7 个 GUI 像素显示，首列向左微调 1 像素，图标与文字相隔 2 像素。正文使用独立的 lore_body 和 craft 字体，其他界面的图标大小不变。
- kind 选 MATERIAL 或 INGREDIENT。quality 选 COMMON、FINE、SUPERIOR。icon 选 ore、plant、wood、fish、core、silk。trades 是适用工艺列表，显示顺序由全局配置决定。
- 材料用 gathering 指定 MINING、WOODCUTTING、HARVESTING 或 FISHING。level 是对应采集等级。第二页只展示 source。
- 配料的 level 是制造等级。durability 和 seconds 是带符号的耐久和持续时间修正。技能点默认取物品 requirements.skills，可用 skill-deltas 按键覆盖，例如 { STRENGTH: -5 }。词条读取原物品 properties。空组自动省略。第二页为 source 和 description 列表。
- 可选 area 为 above、below、left、right、adjacent、not_adjacent、diagonal、all、same_row、same_column。efficiency 以整数百分点填写，例如 25 表示 +25%。金色为示意中的配料，绿色为受影响槽位。
- 渲染链路为 ItemViewRenderer → SupplyHud，复用 ItemPageState、HudText 和装备按键图标。CraftDisplay 在配置加载时整理工艺顺序，发包时不读磁盘。

## 共用排版

装备、材料和配料共用 HudText 的标题、副标题、分隔线与翻页控件。内置配色下，标题上移 1 个 GUI 像素，品质与类型上移 2 个，只有武器标题加粗。正文维持原版行高。装备主图标按可见轮廓对齐材料的 20 像素方框，名称起点距正文左边 24 像素。材料和配料的星级与首行名称对齐，换行和翻页时仍停留在标题右侧。

构建时执行 packTooltipFrames，统一四边透明区为 3 个 GUI 像素，同时调整九宫格拉伸边界。修改贴图后用 gradlew.bat equipmentPack 生成 dist 下的资源包，直接压缩 resourcepack 源目录会跳过留白处理。修改标题色标时请同时更新 HudText 与 rendertype_text.vsh。
