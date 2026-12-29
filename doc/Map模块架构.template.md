# Erdavia Map 模块（@VERSION@）

## 安装与操作

使用合并版 Erdavia 和配套的 `Erdavia-Pack-26.1.2.zip`。先停服备份，移出旧 ErdaviaHUD JAR 和旧版本主插件。保留旧数据目录。已有探索记录只需在停服时把旧 `plugins/ErdaviaHUD/trails` 内的玩家目录复制到 `plugins/Erdavia/trails`，避免覆盖同名记录。没有自动迁移。

普通玩家权限 `erdavia.map` 默认开放。选择存档后输入 `/atlas small` 启用小地图，`/atlas large` 展开矩形地图，`/atlas off` 关闭。无参数切换显示。地图已打开时可潜行加 F 切换大小。大地图用 WASD 平移、疾跑键加速、空格回中、滚轮缩放。展开时拦截水平移动、跳跃和快捷栏切换。背包内的 F 仍由 Item 处理。

## 数据和线程

- MapModule 管理玩家视图和输入。选档时暂停，跨世界及重生时重置视图，退出时释放视图。等级提示可短暂占用小地图的动作栏。
- 主线程只从已加载区块采样。Atlas 在单独的工作线程上合成地图并存储探索数据，主线程负责发送 ActionBar。移动、转向、平移或到期重新采样时才重绘。
- `trails/<玩家 UUID>/<世界 UUID>` 下的区块图按账号共享。每张图保存 128 × 128 个采样点。每 600 tick、关闭视图、玩家离开及停用模块时安排写盘。
- 地图依赖资源包中的字体和着色器。其他插件覆盖 ActionBar 或其他资源包覆盖同名着色器会影响显示。使用 `map.yml` 的 `enabled` 单独关闭地图，`enabled-on-join` 控制默认显示。
