# Tab 模块架构

适用于 Erdavia `@VERSION@`，本模块使用 Paper 26.1.2 的玩家信息包。

## 布局和数据

`TabLayout` 根据 `tab.yml` 生成固定 4 列，每列 1 个标题和 19 个内容位置。按列顺序计算 `listOrder`。标题、行模板和空列提示先按查看者的账号语言解析，再插入 `{name}`。超出 19 人时只展示排序后的前 19 项。

| 列 | 数据来源 |
| --- | --- |
| 服务器 | 每轮对在线玩家排序一次，再按查看者的 `canSee` 与 `isListed` 过滤 |
| 好友 | `FriendModule.friendsOf` 读取好友关系，`AccountDirectory` 提供离线名称 |
| 队伍 | `setPartyMembers` 与 `clearParty` 维护成员，不包含本人 |
| 公会 | `GuildModule.guild` 返回成员列表，排除本人 |

## 发包与清理

`TabPackets` 缓存 80 个稳定 UUID、头像资料以及 Paper 的 `EnumSet, List<Entry>` 构造器。灰色头像使用已填入皮肤属性的不可变 `PropertyMap`。插件不会对客户端实际玩家的皮肤或聊天资料做替换。

1. 启用后按 `refresh-ticks` 刷新。第一次发送所有位置，同时将真实玩家的 `listed` 设为 `false`。
2. 客户端仍收到真实玩家的资料、游戏模式、聊天会话和移除事件。只对带 `UPDATE_LISTED` 的出站包制作必要的副本，保留原始对象和虚拟项。
3. 屏幕内容与上次相同就跳过发包。部分内容变化时只发送对应 UUID 的 `UPDATE_DISPLAY_NAME`。
4. 玩家退出时清理上次视图。禁用时移除虚拟项并恢复该查看者可见的真实列表。头像模式发生变化时重新建立虚拟项。

NMS 与 Paper 的方法签名依赖具体服务端版本。升级时需核对 `TabPackets`，包括条目构造器、列表顺序、可见性和聊天会话等字段。
