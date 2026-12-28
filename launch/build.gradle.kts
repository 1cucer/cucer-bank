/*
 * The page a visitor sees first. It runs the same engine as the app and draws the futures itself, so it starts in a
 * moment, and the much larger app is loaded only by those who want it.
 */
plugins { alias(libs.plugins.kotlinMultiplatform) }

kotlin {
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser { commonWebpackConfig { outputFileName = "engine.js" } }
        binaries.executable()
    }
    sourceSets { wasmJsMain.dependencies { implementation(project(":engine")) } }
}

/** The whole website in build/site: the first page, and the app below it in the folder "app". */
tasks.register<Sync>("site") {
    from(tasks.named("wasmJsBrowserDistribution"))
    from(rootProject.file("app/build/dist/wasmJs/productionExecutable")) { into("app") }
    dependsOn(":app:wasmJsBrowserDistribution")
    // Maps for debugging are of no use to a visitor.
    exclude("**/*.map")
    // The page uses the typefaces of the app, so they are taken from there and kept in one place.
    from(rootProject.file("app/src/commonMain/composeResources/font")) { into("font") }
    // The family line has its addresses from the same file as the app.
    from(rootProject.file("app/src/commonMain/composeResources/files/family.json"))
    into(layout.buildDirectory.dir("site"))
}
