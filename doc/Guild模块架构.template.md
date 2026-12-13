# Guild 模块架构

版本：@VERSION@

Guild 使用玩家 UUID 绑定成员，不绑定 Profile。一个玩家最多加入一个公会。公会拥有六级 Rank：Member、Recruit、Officer、Captain、Chief、Owner；Owner 只有一位，转让后旧 Owner 变为 Chief。

邀请始终需要受邀玩家执行 `/guild accept <公会简称、全名或 UUID>` 确认。公会关闭审批时，邀请发出后即可接受；开启审批时，Owner/Chief 必须先执行 approve，审批不会代替玩家接受。关闭审批会放行现有的待审批邀请。过期邀请不会阻挡新的邀请，加入前会再次检查成员上限和玩家是否已经属于其他公会；离线玩家上线时会重新收到仍有效的邀请提示。

玩家通过 `/g xp <0-100>` 设置经验共享比例，原版经验按比例同时累积到公会经验。公会等级表在 `guild.yml` 中使用连续的区间配置，决定最大成员数、Public Vault 最大行数和 Officer Vault 最大行数。

公会拥有 Public Vault 与 Officer Vault，数据绑定公会 UUID。主菜单只有一个 Vault 入口，进入后默认打开 Public Vault，并可直接切换到 Officer Vault 或返回主菜单。界面始终使用 `vault.maximum-rows` 对应的最大布局；可用行数随公会等级自动扩容，无手动解锁流程。尚未解锁的行显示可配置的占位物品且不显示当前行数。玩家只能左键点击一组物品：点击玩家背包会自动存入整组，点击 Vault 会自动取出整组，不使用光标拖拽。成功和失败音效均可配置。每次存取都会记录玩家 UUID、名称、Vault 类型、逻辑槽位、物品序列化数据和数量，展示时按查看者的语言渲染 Erdavia 物品名。

公会旗帜通过独立 UI 设置：可选择 16 种基础颜色、添加/覆盖/清除最多六层注册表图案并实时预览。图案列表使用白底黑色图案的真实旗帜预览，旗帜的原版颜色/图案 tooltip 被隐藏。只有确认后才写盘，关闭或取消不会保存，也不会向玩家发放旗帜物品。`/chat guild` 切换发送频道，`/chat public` 切回公共频道，`/gc` 为一次性公会消息；公会聊天遵循 Chat 模块 ignore 规则，并按每个接收者的语言渲染格式和 Rank。

所有 Guild 状态更新采用串行化的“复制、校验、临时文件写盘、替换内存状态”提交顺序。Vault 存入会先计算整组容量，取出会先验证玩家背包能否完整容纳；失败时不改变任何一侧。`GuildDataValidator` 集中检查重复名称/简称、跨公会重复成员、Owner、Rank、等级、成员数量、Vault 容量与页长度、邀请、旗帜和审计记录；`GuildStorage` 严格读取 schema 1 数据，损坏的公会文件不会被静默修补或忽略。

Guild UI 的标题、所有按钮槽位、材质、CustomModelData、名称和 Lore 均由 `guild.yml` 控制；动态颜色/图案条目也有独立图标模板。通用占位符使用 `{guild}`、`{tag}`、`{level}`、`{rank}`、`{vault}` 等，所有文本通过中英文语言文件解析。Guild 日志类型包括创建、加入、退出、踢出、Rank 变动、转让、改名、改简称、审批、升级、旗帜修改和 Vault 存取；Public/Officer Vault 的存取图标可分别配置。

旗帜注册表访问集中在 `GuildBannerCatalog`。图案语言键使用 Paper 26.1.2 确实提供的 `PatternType#getKey()`，避免链接到只存在于较新编译存根中的 `getKeyOrThrow()`。构建任务 `validateGuildRuntimeCompatibility` 会扫描 Guild 字节码并拒绝不兼容符号重新进入产物。

中英文语言叶子键及占位符集合在构建时强制一致。服务器已有语言文件在升级后只补入缺失的内置键，不覆盖管理员已经修改的文本；运行时仍保持严格取值，不使用代码内文本兜底。
