import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import groovy.json.JsonOutput
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.representer.Representer
import io.izzel.taboolib.gradle.Basic
import io.izzel.taboolib.gradle.Bukkit
import io.izzel.taboolib.gradle.BukkitNMS
import io.izzel.taboolib.gradle.BukkitUI
import io.izzel.taboolib.gradle.CommandHelper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.yaml:snakeyaml:2.6") }
}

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
    maven("https://repo.papermc.io/repository/maven-public/") { content { includeGroup("io.papermc.paper") } }
    maven("https://libraries.minecraft.net") {
        content { includeGroup("com.mojang") }
    }
}

dependencies {
    val paperLibraries = providers.gradleProperty("paperLibraries").orNull
    if (paperLibraries == null) {
        compileOnly("io.papermc.paper:paper-api:26.1.2.build.74-stable")
    } else {
        compileOnly(fileTree(paperLibraries) {
            include("io/papermc/paper/paper-api/**/*.jar", "net/kyori/**/*.jar", "net/md-5/**/*.jar")
        })
    }
    compileOnly("ink.ptms.core:v260100:260100")
    compileOnly(kotlin("stdlib"))
    // Runtime libraries are provided by Paper 26.1.2 and must not be shaded.
    compileOnly("org.yaml:snakeyaml:2.6")
    compileOnly("com.mojang:authlib:7.0.63") { isTransitive = false }
    compileOnly("com.google.guava:guava:33.5.0-jre") { isTransitive = false }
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
    manifest.attributes("Implementation-Version" to project.version.toString())
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
}

// The client draws a 12 px surround. Keep 9 visible pixels on all sides,
// regardless of the transparent gutters in individual tooltip source sheets.
val tooltipPath = "assets/erdavia/textures/gui/sprites/tooltip"
val tooltipOutput = layout.buildDirectory.dir("generated/tooltip")
val packTooltipFrames by tasks.registering {
    val source = layout.projectDirectory.dir("resourcepack/$tooltipPath")
    val gutter = 3
    inputs.dir(source)
    inputs.property("gutter", gutter)
    outputs.dir(tooltipOutput)
    doLast {
        val out = tooltipOutput.get().asFile
        out.listFiles()?.filter { it.isFile && !source.file(it.name).asFile.exists() }?.forEach { it.delete() }
        out.mkdirs()
        val yaml = Yaml(SafeConstructor(LoaderOptions()))
        val frames = source.asFile.listFiles().orEmpty().filter { it.name.endsWith("_frame.png") }
        check(frames.isNotEmpty())
        for (file in frames) {
            val frame = ImageIO.read(file)
            val w = frame.width
            val h = frame.height
            val left = (0 until w).first { frame.getRGB(it, h / 2) ushr 24 != 0 }
            val top = (0 until h).first { frame.getRGB(w / 2, it) ushr 24 != 0 }
            val dx = gutter - left
            val dy = gutter - top
            val width = w + 2 * dx
            val height = h + 2 * dy
            for (part in listOf(file, file.resolveSibling(file.name.removeSuffix("_frame.png") + "_background.png"))) {
                val original = if (part == file) frame else ImageIO.read(part)
                check(original.width == w && original.height == h)
                val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
                // Repack without scaling and fail if a corner ornament would be clipped.
                for (y in 0 until h) for (x in 0 until w) {
                    val rgba = original.getRGB(x, y)
                    if (rgba ushr 24 != 0) canvas.setRGB(x + dx, y + dy, rgba)
                }
                ImageIO.write(canvas, "png", out.resolve(part.name))
                val meta = part.resolveSibling(part.name + ".mcmeta")
                val root = yaml.load<Map<String, Map<String, MutableMap<String, Any>>>>(meta.readText())
                val scale = root.getValue("gui").getValue("scaling")
                check(scale["type"] == "nine_slice" && scale["width"] == w && scale["height"] == h)
                val border = scale.getValue("border")
                fun edge(key: String) = if (border is Int) border else (border as Map<*, *>)[key] as Int
                scale["width"] = width
                scale["height"] = height
                scale["border"] = mapOf(
                    "left" to edge("left") + dx, "right" to edge("right") + dx,
                    "top" to edge("top") + dy, "bottom" to edge("bottom") + dy,
                )
                out.resolve(meta.name).writeText(JsonOutput.toJson(root))
            }
        }
    }
}

val equipmentPack by tasks.registering(Zip::class) {
    group = "build"
    description = "Bundle the matching map, fonts, tooltip sprites and shaders."
    from("resourcepack") { exclude("$tooltipPath/*_frame.png*", "$tooltipPath/*_background.png*") }
    from(packTooltipFrames) { into(tooltipPath) }
    archiveFileName.set("Erdavia-Pack-26.1.2.zip")
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

val languageRoot = file("src/main/resources/languages")
val languageFiles = fileTree(languageRoot) { include("**/*.yml", "**/*.yaml") }
val languageIndex = layout.buildDirectory.file("generated/languages/erdavia-languages.index")
val languageKeys = layout.buildDirectory.file("generated/languages/translation-keys.txt")

// Use a YAML parser so quoted keys, block strings and duplicate keys are checked as they are on Paper.
fun readLanguage(file: File): Map<String, String> {
    val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
    val dump = DumperOptions()
    val yaml = Yaml(SafeConstructor(options), Representer(dump), dump, options)
    val root = try {
        file.reader(Charsets.UTF_8).use { yaml.load<Any>(it) }
    } catch (ex: Exception) {
        throw GradleException("Invalid language file $file: ${ex.message}", ex)
    }
    check(root is Map<*, *>) { "Expected a YAML object in $file." }
    val values = linkedMapOf<String, String>()
    fun visit(node: Map<*, *>, prefix: String, depth: Int) {
        check(depth < 32) { "Excessive nesting in $file." }
        for ((key, value) in node) {
            check(key is String && key.isNotBlank() || key is Int) { "Invalid key '$key' in $file. Quote boolean keys." }
            val path = "$prefix$key"
            when (value) {
                is Map<*, *> -> visit(value, "$path.", depth + 1)
                is String -> check(values.put(path, value) == null) { "Duplicate '$path' in $file." }
                else -> error("$file: '$path' must be a string.")
            }
        }
    }
    visit(root, "", 0)
    return values
}

val validateLanguageYaml by tasks.registering {
    group = "verification"
    description = "Checks language documents, key ownership and placeholders, and indexes bundled modules."
    inputs.files(languageFiles)
    outputs.files(languageIndex, languageKeys)
    doLast {
        val files = languageFiles.files.sorted()
        check(files.isNotEmpty()) { "No language resources found." }
        val languages = files.groupBy { it.relativeTo(languageRoot).invariantSeparatorsPath.substringBefore('/') }
        check("zh_CN" in languages && "en_US" in languages) { "Both bundled languages are required." }
        val catalogs = languages.mapValues { (_, sources) ->
            val messages = linkedMapOf<String, String>()
            sources.forEach { file ->
                readLanguage(file).forEach { (key, text) ->
                    check(messages.put(key, text) == null) { "Duplicate translation '$key' in $file." }
                }
            }
            messages
        }
        val reference = catalogs.values.first()
        val token = Regex("""\{[A-Za-z0-9_.%-]+}""")
        fun placeholders(value: String) = token.findAll(value).map { it.value }.toSet()
        catalogs.forEach { (locale, messages) ->
            check(messages.keys == reference.keys) {
                "$locale differs from ${catalogs.keys.first()}: missing=${reference.keys - messages.keys}, extra=${messages.keys - reference.keys}"
            }
            messages.forEach { (key, value) ->
                check(placeholders(value) == placeholders(reference.getValue(key))) {
                    "$locale: inconsistent placeholders for '$key'."
                }
            }
        }
        languageIndex.get().asFile.apply {
            parentFile.mkdirs()
            writeText(files.joinToString("\n") { it.relativeTo(languageRoot).invariantSeparatorsPath })
        }
        languageKeys.get().asFile.writeText(reference.keys.sorted().joinToString("\n"))
        logger.lifecycle("Validated ${catalogs.size} locales, ${reference.size} messages per locale, ${files.size} files.")
    }
}

val validateLanguageReferences by tasks.registering {
    group = "verification"
    description = "Checks static language references in source and configuration."
    dependsOn(validateLanguageYaml)
    val sourceFiles = fileTree("src/main") { include("**/*.kt", "**/*.yml", "**/*.yaml") }
    inputs.files(sourceFiles)
    inputs.file(languageKeys)
    doLast {
        val keys = languageKeys.get().asFile.readLines().toHashSet()
        val references = linkedSetOf<String>()
        sourceFiles.files.forEach { file ->
            val content = file.readText(Charsets.UTF_8)
            Regex("""@lang:([A-Za-z0-9_.-]+)""")
                .findAll(content)
                .mapTo(references) { it.groupValues[1] }
            // LanguageModule.text/localized and module-local helpers such as GuildMenu.line
            // use direct keys rather than @lang: configuration strings. Restrict extraction
            // to those calls so ordinary YAML/configuration paths are not mistaken for keys.
            Regex("""(?:localized|text|line|defaultText)\s*\([^\"\r\n]*?\"([A-Za-z0-9_.-]+)\"""")
                .findAll(content)
                .map { it.groupValues[1] }
                .forEach(references::add)
            // Conditional calls can contain a second literal after `else`; Guild uses this
            // pattern for the public/officer vault button, so validate all Guild literals too.
            Regex("""\"(guild\.[A-Za-z0-9_-]+\.[A-Za-z0-9_.-]+)\"""")
                .findAll(content)
                .map { it.groupValues[1] }
                .forEach(references::add)
        }
        val missing = references.filterNot(keys::contains).sorted()
        check(missing.isEmpty()) { "Missing language keys: ${missing.joinToString()}" }
    }
}

tasks.processResources {
    dependsOn(validateLanguageReferences)
    from(languageIndex) { into("META-INF") }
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

    val pluginVersion = project.version.toString()
    val templates = fileTree("doc") { include("*.template.md") }
    val documents = templates.files.associateWith { it.resolveSibling(it.name.replace(".template.md", ".md")) }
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
        "ITEM_VISUALS_CONFIG" to "item-visuals.yml",
        "CRAFT_CONFIG" to "craft.yml",
        "TRADEMARKET_CONFIG" to "trademarket.yml",
        "VAULT_CONFIG" to "vault.yml",
        "FRIEND_CONFIG" to "friend.yml",
        "GUILD_CONFIG" to "guild.yml",
        "TAB_CONFIG" to "tab.yml",
        "MAP_CONFIG" to "map.yml",
        "ITEM_HUD_CONFIG" to "item-hud.yml",
        "LANGUAGE_CONFIG" to "language.yml",
    ).mapValues { (_, path) -> layout.projectDirectory.file("src/main/resources/$path") }

    inputs.files(templates, kotlinSources, configFiles.values, itemDefinitionFiles, languageFiles)
    inputs.property("pluginVersion", pluginVersion)
    outputs.files(documents.values)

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

        val itemDefinitions = itemDefinitionFiles.files
            .sortedBy { it.relativeTo(layout.projectDirectory.asFile).invariantSeparatorsPath }
            .joinToString(System.lineSeparator() + System.lineSeparator()) { definition ->
                val path = definition.relativeTo(layout.projectDirectory.asFile).invariantSeparatorsPath
                "#### `$path`${System.lineSeparator()}${System.lineSeparator()}```yaml${System.lineSeparator()}" +
                    definition.readText(Charsets.UTF_8).trimEnd() +
                    "${System.lineSeparator()}```"
            }
        val tokens = configFiles.mapValues { it.value.asFile.readText(Charsets.UTF_8).trimEnd() } + mapOf(
            "VERSION" to pluginVersion,
            "REGISTERED_COMMANDS" to commandTable,
            "ITEM_DEFINITIONS" to itemDefinitions,
            "LANGUAGE_INDEX" to languageFiles.files.map {
                it.relativeTo(languageRoot).invariantSeparatorsPath.substringAfter('/')
            }.distinct().sorted().joinToString("\n") { "- `$it`" },
        )
        val token = Regex("""@([A-Z_]+)@""")
        documents.forEach { (template, output) ->
            val document = token.replace(template.readText(Charsets.UTF_8)) { match ->
                tokens[match.groupValues[1]] ?: error("Unknown token ${match.value} in $template.")
            }
            output.writeText(document.replace("\r\n", "\n").trimEnd() + "\n", Charsets.UTF_8)
        }
    }
}

tasks.build {
    dependsOn(generatePluginDocs, validateGuildRuntimeCompatibility, equipmentPack)
}
