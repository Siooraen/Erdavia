# Erdavia 文档目录

- `使用文档.md`：面向服务器管理员和玩家的最终使用文档，由 Gradle 自动生成。
- `使用文档.template.md`：文档模板。需要修改说明文字时，请编辑此文件。
- `Item模块架构.md`：Item 模块分层、数据流、鉴定与发包设计，由 Gradle 自动生成。
- `Item模块架构.template.md`：Item 架构文档模板。架构变化时应编辑此文件。
- `Level模块架构.md` / `Level模块架构.template.md`：Level 公式、结算和升级效果架构。
- `TradeMarket模块架构.md` / `TradeMarket模块架构.template.md`：货币、订单托管、市场搜索 UI 与事务回滚架构。
- `Player模块架构.md` / `Player模块架构.template.md`：账号与 UUID 存档、登录选择、垃圾桶和背包保存。
- `Vault模块架构.md` / `Vault模块架构.template.md`：双仓库、方块入口、分页购买、UI 与存取事务。
- `Guild模块架构.md` / `Guild模块架构.template.md`：公会 Rank、经验共享、等级容量、仓库、旗帜和聊天。

生成命令：

```powershell
.\gradlew.bat generatePluginDocs
```

执行 `build` 时也会先运行 `generatePluginDocs`。生成任务会自动完成以下更新：

1. 从 `gradle.properties` 读取当前插件版本。
2. 扫描 Kotlin 源码中的 `@CommandHeader`，生成顶级命令、别名、权限和默认授权表。
3. 读取各模块 YAML 及 `src/main/resources/items/**/*.yml`，将当前完整配置和物品示例写入文档。
4. 从 Item、Level、TradeMarket、Player、Vault、Friend 与 Guild 架构模板生成对应文档。

请勿直接编辑 `使用文档.md`，下一次生成时会覆盖该文件。命令的详细参数和功能说明无法仅凭注解可靠推断，新增命令参数或改变行为时，应同步修改模板中的“命令用法”章节；构建会自动刷新注册清单与配置内容。
