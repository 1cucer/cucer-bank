/*
 * The shared app. One code base becomes an Android library, a desktop app, a framework for iPhone and iPad, and
 * a web page.
 */
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.compose)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.cucer.bank.shared"
        compileSdk { version = release(libs.versions.android.sdk.get().toInt()) { minorApiLevel = 1 } }
        minSdk = libs.versions.android.min.get().toInt()
        androidResources.enable = true
    }
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            // The Swift shell imports the shared code under this name. Static means that it becomes part of the
            // app itself.
            baseName = "CucerBank"
            isStatic = true
        }
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser { commonWebpackConfig { outputFileName = "cucerbank.js" } }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":engine"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.resources)
        }
        jvmMain.dependencies { implementation(compose.desktop.currentOs) }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.ui.test)
        }
    }
}

compose.resources { packageOfResClass = "com.cucer.bank.resources" }

compose.desktop.application {
    mainClass = "com.cucer.bank.MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
        packageName = "Cucer Bank"
        packageVersion = "1.0.0"
        // The other products of the house open the app through this scheme.
        macOS {
            infoPlist {
                extraKeysRawXml = """
                    <key>CFBundleURLTypes</key>
                    <array>
                        <dict>
                            <key>CFBundleURLName</key>
                            <string>com.cucer.bank</string>
                            <key>CFBundleURLSchemes</key>
                            <array><string>cucerbank</string></array>
                        </dict>
                    </array>
                """.trimIndent()
            }
        }
        // For the language model on this computer: the web client, and how much memory there is.
        modules("java.net.http", "java.management", "jdk.management")
    }
}

// Started from the source code, the app may show links that work only on this computer. The packaged app never does.
tasks.withType<JavaExec>().configureEach { systemProperty("cucer.development", "true") }
