import com.varabyte.kobweb.gradle.application.util.configAsKobwebApplication
import kotlinx.html.meta
import kotlinx.html.link

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kobweb.application)
}

repositories {
    mavenCentral()
    google()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
}

group = "com.github.nanaki_93"
version = "1.0-SNAPSHOT"

// The site project's Gradle version is the single source for the JS backup metadata.
// Generate a source (not a checked-in literal) so exports identify the build that made them.
val siteVersionText = version.toString()
val siteVersionSource = layout.buildDirectory.dir("generated/sources/siteVersion/jsMain")
val generateSiteVersion by tasks.registering {
    inputs.property("siteVersion", siteVersionText)
    outputs.dir(siteVersionSource)
    doLast {
        val source = siteVersionSource.get().file("com/github/nanaki_93/storage/SiteBuildInfo.kt").asFile
        source.parentFile.mkdirs()
        val quoted = siteVersionText.replace("\\", "\\\\").replace("\"", "\\\"")
        source.writeText("package com.github.nanaki_93.storage\n\ninternal object SiteBuildInfo { const val VERSION = \"$quoted\" }\n")
    }
}

// Generate Silk's required numeric palette values from the accepted CSS token source.
val generateThemeTokens by tasks.registering {
    val tokens = rootProject.file(".mockups/design-system/tokens.css")
    val output = layout.buildDirectory.dir("generated/sources/theme/jsMain")
    inputs.file(tokens)
    outputs.dir(output)
    doLast {
        val css = tokens.readText()
        val light = css.substringBefore("[data-theme=\"dark\"] {")
        val dark = css.substringAfter("[data-theme=\"dark\"] {")
        fun color(block: String, name: String) = Regex("--color-$name: #([0-9a-fA-F]{6});").find(block)!!.groupValues[1]
        val file = output.get().file("com/github/nanaki_93/ThemeTokens.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("""package com.github.nanaki_93
internal object ThemeTokens {
    const val LIGHT_BG = 0x${color(light, "bg-primary")}
    const val LIGHT_TEXT = 0x${color(light, "text-primary")}
    const val DARK_BG = 0x${color(dark, "bg-primary")}
    const val DARK_TEXT = 0x${color(dark, "text-primary")}
}
""")
    }
}

kobweb {
    app {
        index {
            description.set("Local-first Japanese for everyday engineering conversations")
            head.add {
                link(rel = "stylesheet", href = "/hiragame/tokens.css")
                link(rel = "stylesheet", href = "/hiragame/learning.css")
                link(rel = "apple-touch-icon", href = "/hiragame/icons/apple-touch-icon.png") {
                    attributes["sizes"] = "180x180"
                }
                meta(name = "keywords", content = "hiragana, japanese, learning, game, education")
                meta(name = "apple-mobile-web-app-capable", content = "yes")
                meta(name = "mobile-web-app-capable", content = "yes")
                meta(name = "apple-mobile-web-app-status-bar-style", content = "default")
                meta(name = "apple-mobile-web-app-title", content = "Hiragame")
                meta(name = "theme-color", content = "#f7f5ef")
            }
        }

    }
}

kotlin {
    configAsKobwebApplication("hiragame")

    js {
        browser()
        nodejs { testTask { useMocha { timeout = "10s" } } }
    }
    sourceSets {
        val jsTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
            }
        }
        val jsMain by getting {
            kotlin.srcDir(generateSiteVersion)
            kotlin.srcDir(generateThemeTokens)
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.html.core)
                implementation(libs.kobweb.core)
                implementation(libs.kobweb.silk)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
                // Shared models/logic
                implementation(project(":shared"))
            }
        }
    }
}

// Keep generated distribution inputs outside the Sync destination, even on repeated runs.
// Sync prunes stale hosted content and obsolete configuration without touching the source tree.
tasks.register<Sync>("reorganizeOutput") {
    dependsOn("jsBrowserDistribution")

    inputs.file(rootProject.file("tools/build_offline.py"))
    inputs.file(rootProject.file("tools/validate_content.py"))
    inputs.file("src/offline/service-worker.js")
    val productionDir = layout.buildDirectory.dir("dist/js/productionExecutable")
    into(productionDir.map { it.dir("public") })

    from(productionDir) {
        include("**/*.js")
        exclude("public/**")
        into("hiragame")
    }
    // Kobweb generates the shell and processes public assets outside the webpack output.
    val processedPublic = layout.buildDirectory.dir("processedResources/js/main/public")
    from(processedPublic) {
        include("index.html")
    }
    from(processedPublic) {
        exclude("index.html", "**/*.map")
        into("hiragame")
    }
    doLast {
        providers.exec { commandLine("python3", rootProject.file("tools/build_offline.py"), destinationDir) }.result.get()
    }
}

tasks.named("build") {
    finalizedBy("reorganizeOutput")
}
// Copy the canonical selected tokens; never maintain a second authored palette.
tasks.named<ProcessResources>("jsProcessResources") {
    from(rootProject.file(".mockups/design-system/tokens.css")) { into("public") }
}

// Reuse Gradle's pinned Node runtime for isolated worker/cache tests on developer machines and CI.
tasks.register<Exec>("offlinePolicyTest") {
    dependsOn(rootProject.tasks.named("kotlinNodeJsSetup"))
    workingDir(rootProject.projectDir)
    doFirst {
        val node = rootProject.extensions.getByType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>()
        commandLine(node.executable.get(), "tools/test_offline_policy.cjs")
    }
}
