# Friend 模块架构

> 当前版本：`@VERSION@`

Friend 模块把好友关系绑定到账号 UUID，而不是 Player Profile。核心状态由 `FriendPair`、`FriendRequest` 和 `FriendSnapshot` 表示，`FriendPair` 对 UUID 做字典序规范化，因此一条双向关系只能存在一次。

## 状态与持久化

`YamlFriendStorage` 将关系、申请和离线接受通知保存到 `friend-data.yml`。写入使用临时文件加原子替换；schema 固定为 `1`，不提供迁移或代码兜底。`FriendModule.mutate` 在内存中完成状态变换，保存失败时恢复快照，保证好友关系和邀请不会出现半提交。

## 申请状态机

发送申请前检查自我、Ignore 双向关系、已有关系、重复申请和双方数量上限。若检测到反向申请，则删除双方待处理申请并立即建立好友关系。接受、拒绝、撤回和删除好友均是同一事务路径。申请按配置的有效期过期，列表查询会过滤过期数据。

## UI 与交互

`FriendMenu` 使用共享基础布局承载好友、收到申请、发出申请三个页面。好友按在线、离线、已屏蔽再按名称排序；申请按创建时间升序。页面切换直接调用新的 `openMenu`，不显式关闭旧箱子；关闭回调通过 Session 身份和 revision 判断，避免旧菜单清理新菜单会话。

玩家头颅的 name/lore 只从 `friend.yml` 模板和语言文件渲染，提供 `{player}`、`{status}`、`{profile}`、`{class}`、`{class_id}`、`{level}`、`{sent_at}`、`{expires_at}` 和 `{remaining}` 占位符。好友删除需要独立确认界面，左键查看状态预留给未来 Stats 模块。

## Chat 与 Player 联动

Chat 只依赖 Friend 的 `areVisibleFriends` 和 `formatPrivateName` 稳定查询接口，因此 Friend 关闭时自动退回普通私信名称。Ignore 添加成功后由 Chat 调用 `onIgnoreAdded` 清理双方待处理申请，但不会解除已有好友。Player 在玩家完成本次登录 Profile 选择后发布 `PlayerProfileSelectedEvent`，Friend 监听此事件发送好友上线 Toast、离线接受通知和待处理邀请汇总；因此 `{class}` 与 `{level}` 在通知阶段已经具备确定值。

## NMS Toast

好友上线通知使用 26.1 的 `ClientboundUpdateAdvancementsPacket` 临时 advancement。模块先发送带已完成 impossible criterion 的 advancement 触发原版 Toast，再延迟删除该 advancement，避免污染玩家真实成就。图标、CustomModelData、Frame、标题和是否发送聊天消息均来自 friend.yml。

## 查询和缓存

`FriendGraph` 在内存中为每一对好友分别维护两端的邻接集合，保存时仍然只写一次规范化的 UUID 对。添加、移除和写盘失败后的恢复共享同一套索引逻辑。

`AccountDirectory` 在玩家数据校验和保存时更新账号名、档案摘要与最近到期时间。Tab、按名字解析、命令补全及好友头颅文本只查询摘要。此目录不保留离线背包或仓库，实际交易仍读取权威玩家数据。
