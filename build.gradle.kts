import io.izzel.taboolib.gradle.Basic
import io.izzel.taboolib.gradle.Bukkit
import io.izzel.taboolib.gradle.BukkitNMS
import io.izzel.taboolib.gradle.BukkitUI
import io.izzel.taboolib.gradle.CommandHelper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    java
    kotlin("jvm") version "2.4.20"
    id("io.izzel.taboolib") version "2.0.38"
}

taboolib {
    env {
        install(Basic, Bukkit, BukkitNMS, BukkitUI, CommandHelper)
    }
    version {
        taboolib = "6.3.0-9627760"
    }
    description {
        name("Erdavia")
        desc("A modular Bukkit server plugin.")
        bukkitApi("26.1")
        contributors {
            name("Erdavia Team")
        }
    }
}

repositories {
    mavenCentral()
}

dependencies {
    compileOnly("ink.ptms.core:v260100:260100")
    compileOnly(kotlin("stdlib"))
    testImplementation(kotlin("test"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

tasks.jar {
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
}

val validateLanguageYaml by tasks.registering {
    group = "verification"
    description = "Rejects duplicate mapping keys and tab indentation in bundled language YAML files."

    val languageFiles = fileTree("src/main/resources/languages") { include("*.yml", "*.yaml") }
    inputs.files(languageFiles)

    doLast {
        val keyPattern = Regex("""^( *)([A-Za-z0-9_.-]+)\s*:""")
        languageFiles.files.sortedBy(File::getName).forEach { file ->
            val parents = mutableListOf<Pair<Int, String>>()
            val keysByParent = mutableMapOf<String, MutableSet<String>>()
            file.readLines(Charsets.UTF_8).forEachIndexed { index, line ->
                check('\t' !in line.takeWhile(Char::isWhitespace)) {
                    "${file.invariantSeparatorsPath}:${index + 1} uses a tab for YAML indentation."
                }
                val match = keyPattern.find(line) ?: return@forEachIndexed
                val indent = match.groupValues[1].length
                val key = match.groupValues[2]
                while (parents.lastOrNull()?.first?.let { it >= indent } == true) {
                    parents.removeLast()
                }
                val parent = parents.joinToString(".") { it.second }
                check(keysByParent.getOrPut(parent, ::linkedSetOf).add(key)) {
                    "${file.invariantSeparatorsPath}:${index + 1} contains duplicate YAML key '$key' under '$parent'."
                }
                parents += indent to key
            }
        }
    }
}

val validateLanguageReferences by tasks.registering {
    group = "verification"
    description = "Checks every static @lang reference in source and configuration against both language files."

    val sourceFiles = fileTree("src") { include("**/*.kt", "**/*.yml", "**/*.yaml") }
    val languageFiles = fileTree("src/main/resources/languages") { include("*.yml", "*.yaml") }
    inputs.files(sourceFiles, languageFiles)

    doLast {
        fun leafAndSectionKeys(file: File): Set<String> {
            val stack = mutableListOf<Pair<Int, String>>()
            val keys = linkedSetOf<String>()
            val keyPattern = Regex("""^( *)([A-Za-z0-9_.-]+):(?:\s*(.*))?$""")
            file.readLines(Charsets.UTF_8).forEach { line ->
                val match = keyPattern.matchEntire(line) ?: return@forEach
                val indent = match.groupValues[1].length
                val key = match.groupValues[2]
                while (stack.lastOrNull()?.first?.let { it >= indent } == true) stack.removeLast()
                val path = (stack.map { it.second } + key).joinToString(".")
                keys += path
                if (match.groupValues[3].isBlank()) stack += indent to key
            }
            return keys
        }

        fun leafValues(file: File): Map<String, String> {
            val stack = mutableListOf<Pair<Int, String>>()
            val values = linkedMapOf<String, String>()
            val keyPattern = Regex("""^( *)([A-Za-z0-9_.-]+):(?:\s*(.*))?$""")
            file.readLines(Charsets.UTF_8).forEach { line ->
                val match = keyPattern.matchEntire(line) ?: return@forEach
                val indent = match.groupValues[1].length
                val key = match.groupValues[2]
                while (stack.lastOrNull()?.first?.let { it >= indent } == true) stack.removeLast()
                val path = (stack.map { it.second } + key).joinToString(".")
                val rawValue = match.groupValues[3]
                if (rawValue.isBlank()) stack += indent to key else values[path] = rawValue
            }
            return values
        }

        val languageKeySets = languageFiles.files.associate { it.name to leafAndSectionKeys(it) }
        check(languageKeySets.size == 2) {
            "Expected exactly two bundled language files, found ${languageKeySets.keys.sorted()}."
        }
        val languageValues = languageFiles.files.associate { it.name to leafValues(it) }
        val referenceFile = languageValues.keys.sorted().first()
        val referenceValues = languageValues.getValue(referenceFile)
        languageValues.forEach { (fileName, values) ->
            check(values.keys == referenceValues.keys) {
                "$fileName language leaves differ from $referenceFile. Missing=" +
                    "${referenceValues.keys - values.keys}, extra=${values.keys - referenceValues.keys}"
            }
            referenceValues.forEach { (key, referenceValue) ->
                val placeholder = Regex("""\{[A-Za-z0-9_.%-]+}""")
                val expected = placeholder.findAll(referenceValue).map { it.value }.toSet()
                val actual = placeholder.findAll(values.getValue(key)).map { it.value }.toSet()
                check(actual == expected) {
                    "$fileName key '$key' has placeholders $actual but $referenceFile has $expected."
                }
            }
        }
        val references = linkedSetOf<String>()
        sourceFiles.files.forEach { file ->
            Regex("""@lang:([A-Za-z0-9_.-]+)""")
                .findAll(file.readText(Charsets.UTF_8))
                .mapTo(references) { it.groupValues[1] }
            // LanguageModule.text/localized and module-local helpers such as GuildMenu.line
            // use direct keys rather than @lang: configuration strings. Restrict extraction
            // to those calls so ordinary YAML/configuration paths are not mistaken for keys.
            Regex("""(?:localized|text|line)\s*\([^\"\r\n]*?\"([A-Za-z0-9_.-]+)\"""")
                .findAll(file.readText(Charsets.UTF_8))
                .map { it.groupValues[1] }
                .forEach(references::add)
            // Conditional calls can contain a second literal after `else`; Guild uses this
            // pattern for the public/officer vault button, so validate all Guild literals too.
            Regex("""\"(guild\.[A-Za-z0-9_-]+\.[A-Za-z0-9_.-]+)\"""")
                .findAll(file.readText(Charsets.UTF_8))
                .map { it.groupValues[1] }
                .forEach(references::add)
        }
        languageKeySets.forEach { (fileName, keys) ->
            val missing = references.filterNot(keys::contains).sorted()
            check(missing.isEmpty()) {
                "$fileName is missing referenced language keys: ${missing.joinToString(", ")}."
            }
        }
    }
}

tasks.processResources {
    dependsOn(validateLanguageYaml, validateLanguageReferences)
}

val validateGuildRuntimeCompatibility by tasks.registering {
    group = "verification"
    description = "Rejects Guild bytecode references unavailable on the supported Paper 26.1 runtime."
    dependsOn(tasks.named("compileKotlin"))

    val guildClasses = layout.buildDirectory.dir("classes/kotlin/main/com/erdavia/module/guild")
    inputs.dir(guildClasses)

    doLast {
        val forbiddenSymbols = listOf(
            "getKeyOrThrow",
            "HIDE_WEAPON",
            "HIDE_TOOL",
            "HIDE_BASE_COLOR",
            "HIDE_BANNER_PATTERNS",
            "HIDE_DYED_COLOR",
        )
        val compatibilityClasses = fileTree(layout.buildDirectory.dir("classes/kotlin/main")) {
            include("com/erdavia/module/guild/**/*.class", "com/erdavia/module/player/**/*.class", "com/erdavia/util/ItemDisplayUtil*.class")
        }
        compatibilityClasses.files.forEach { classFile ->
            val bytecode = classFile.readBytes().toString(Charsets.ISO_8859_1)
            forbiddenSymbols.forEach { symbol ->
                check(symbol !in bytecode) {
                    "${classFile.name} references '$symbol', which is unavailable on Paper 26.1.2."
                }
            }
        }
    }
}

val generatePluginDocs by tasks.registering {
    group = "documentation"
    description = "Generates the Erdavia usage guide from source metadata and YAML configuration."

    val template = layout.projectDirectory.file("doc/使用文档.template.md")
    val output = layout.projectDirectory.file("doc/使用文档.md")
    val itemArchitectureTemplate = layout.projectDirectory.file("doc/Item模块架构.template.md")
    val itemArchitectureOutput = layout.projectDirectory.file("doc/Item模块架构.md")
    val levelArchitectureTemplate = layout.projectDirectory.file("doc/Level模块架构.template.md")
    val levelArchitectureOutput = layout.projectDirectory.file("doc/Level模块架构.md")
    val tradeMarketArchitectureTemplate = layout.projectDirectory.file("doc/TradeMarket模块架构.template.md")
    val tradeMarketArchitectureOutput = layout.projectDirectory.file("doc/TradeMarket模块架构.md")
    val vaultArchitectureTemplate = layout.projectDirectory.file("doc/Vault模块架构.template.md")
    val vaultArchitectureOutput = layout.projectDirectory.file("doc/Vault模块架构.md")
    val playerArchitectureTemplate = layout.projectDirectory.file("doc/Player模块架构.template.md")
    val playerArchitectureOutput = layout.projectDirectory.file("doc/Player模块架构.md")
    val friendArchitectureTemplate = layout.projectDirectory.file("doc/Friend模块架构.template.md")
    val friendArchitectureOutput = layout.projectDirectory.file("doc/Friend模块架构.md")
    val guildArchitectureTemplate = layout.projectDirectory.file("doc/Guild模块架构.template.md")
    val guildArchitectureOutput = layout.projectDirectory.file("doc/Guild模块架构.md")
    val kotlinSources = fileTree("src/main/kotlin") { include("**/*.kt") }
    val itemDefinitionFiles = fileTree("src/main/resources/items") { include("**/*.yml", "**/*.yaml") }
    val configFiles = linkedMapOf(
        "BASIC_CONFIG" to "basic.yml",
        "MOTD_CONFIG" to "motd.yml",
        "PLAYER_CONFIG" to "player.yml",
        "CURRENCY_CONFIG" to "currency.yml",
        "LEVEL_CONFIG" to "level.yml",
        "CHAT_CONFIG" to "chat.yml",
        "BADGE_CONFIG" to "badge.yml",
        "ITEM_CONFIG" to "item.yml",
        "CRAFT_CONFIG" to "craft.yml",
        "TRADEMARKET_CONFIG" to "trademarket.yml",
        "VAULT_CONFIG" to "vault.yml",
        "FRIEND_CONFIG" to "friend.yml",
        "GUILD_CONFIG" to "guild.yml",
        "TAB_CONFIG" to "tab.yml",
        "LANGUAGE_CONFIG" to "language.yml",
        "ZH_CN_LANGUAGE_CONFIG" to "languages/zh_CN.yml",
        "EN_US_LANGUAGE_CONFIG" to "languages/en_US.yml",
    ).mapValues { (_, path) -> layout.projectDirectory.file("src/main/resources/$path") }

    inputs.file(template)
    inputs.file(itemArchitectureTemplate)
    inputs.file(levelArchitectureTemplate)
    inputs.file(tradeMarketArchitectureTemplate)
    inputs.file(vaultArchitectureTemplate)
    inputs.file(playerArchitectureTemplate)
    inputs.file(friendArchitectureTemplate)
    inputs.file(guildArchitectureTemplate)
    inputs.files(kotlinSources)
    inputs.files(configFiles.values)
    inputs.files(itemDefinitionFiles)
    inputs.property("pluginVersion", project.version.toString())
    outputs.file(output)
    outputs.file(itemArchitectureOutput)
    outputs.file(levelArchitectureOutput)
    outputs.file(tradeMarketArchitectureOutput)
    outputs.file(vaultArchitectureOutput)
    outputs.file(playerArchitectureOutput)
    outputs.file(friendArchitectureOutput)
    outputs.file(guildArchitectureOutput)

    doLast {
        val headerRegex = Regex("@CommandHeader\\s*\\((.*?)\\)", RegexOption.DOT_MATCHES_ALL)
        val nameRegex = Regex("name\\s*=\\s*\"([^\"]+)\"")
        val aliasesRegex = Regex("aliases\\s*=\\s*\\[([^]]*)]")
        val quotedValueRegex = Regex("\"([^\"]+)\"")
        val permissionRegex = Regex("permission\\s*=\\s*\"([^\"]+)\"")
        val permissionDefaultRegex = Regex("permissionDefault\\s*=\\s*PermissionDefault\\.([A-Z]+)")

        val commandRows = sortedMapOf<String, String>()
        kotlinSources.files.forEach { source ->
            headerRegex.findAll(source.readText(Charsets.UTF_8)).forEach commandHeader@ { match ->
                val header = match.groupValues[1]
                val name = nameRegex.find(header)?.groupValues?.get(1) ?: return@commandHeader
                val aliases = aliasesRegex.find(header)?.groupValues?.get(1)
                    ?.let { values -> quotedValueRegex.findAll(values).map { "/${it.groupValues[1]}" }.toList() }
                    .orEmpty()
                    .joinToString(", ")
                    .ifEmpty { "-" }
                val permission = permissionRegex.find(header)?.groupValues?.get(1) ?: "无"
                val defaultValue = permissionDefaultRegex.find(header)?.groupValues?.get(1)
                    ?.let { if (it == "TRUE") "所有人" else it }
                    ?: "未声明"
                commandRows[name.lowercase()] = "| /$name | $aliases | $permission | $defaultValue |"
            }
        }

        val commandTable = buildString {
            appendLine("| 主命令 | 别名 | 权限 | 默认授权 |")
            appendLine("| --- | --- | --- | --- |")
            commandRows.values.forEach(::appendLine)
        }.trimEnd()

        var document = template.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
            .replace("@REGISTERED_COMMANDS@", commandTable)

        configFiles.forEach { (token, config) ->
            document = document.replace("@$token@", config.asFile.readText(Charsets.UTF_8).trimEnd())
        }
        val itemDefinitions = itemDefinitionFiles.files
            .sortedBy { it.relativeTo(layout.projectDirectory.asFile).invariantSeparatorsPath }
            .joinToString(System.lineSeparator() + System.lineSeparator()) { definition ->
                val path = definition.relativeTo(layout.projectDirectory.asFile).invariantSeparatorsPath
                "### `$path`${System.lineSeparator()}${System.lineSeparator()}```yaml${System.lineSeparator()}" +
                    definition.readText(Charsets.UTF_8).trimEnd() +
                    "${System.lineSeparator()}```"
            }
        document = document.replace("@ITEM_DEFINITIONS@", itemDefinitions)

        check(!Regex("""@[A-Z_]+@""").containsMatchIn(document)) {
            "The documentation template contains an unresolved placeholder."
        }
        output.asFile.parentFile.mkdirs()
        output.asFile.writeText(document.trimEnd() + System.lineSeparator(), Charsets.UTF_8)

        val itemArchitecture = itemArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(itemArchitecture)) {
            "The item architecture template contains an unresolved placeholder."
        }
        itemArchitectureOutput.asFile.writeText(
            itemArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val levelArchitecture = levelArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(levelArchitecture)) {
            "The level architecture template contains an unresolved placeholder."
        }
        levelArchitectureOutput.asFile.writeText(
            levelArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val tradeMarketArchitecture = tradeMarketArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(tradeMarketArchitecture)) {
            "The trade market architecture template contains an unresolved placeholder."
        }
        tradeMarketArchitectureOutput.asFile.writeText(
            tradeMarketArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val vaultArchitecture = vaultArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(vaultArchitecture)) {
            "The vault architecture template contains an unresolved placeholder."
        }
        vaultArchitectureOutput.asFile.writeText(
            vaultArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val playerArchitecture = playerArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(playerArchitecture)) {
            "The player architecture template contains an unresolved placeholder."
        }
        playerArchitectureOutput.asFile.writeText(
            playerArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val friendArchitecture = friendArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(friendArchitecture)) {
            "The friend architecture template contains an unresolved placeholder."
        }
        friendArchitectureOutput.asFile.writeText(
            friendArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )

        val guildArchitecture = guildArchitectureTemplate.asFile.readText(Charsets.UTF_8)
            .replace("@VERSION@", project.version.toString())
        check(!Regex("""@[A-Z_]+@""").containsMatchIn(guildArchitecture)) {
            "The guild architecture template contains an unresolved placeholder."
        }
        guildArchitectureOutput.asFile.writeText(
            guildArchitecture.trimEnd() + System.lineSeparator(),
            Charsets.UTF_8,
        )
    }
}

tasks.build {
    dependsOn(generatePluginDocs, validateGuildRuntimeCompatibility)
}
