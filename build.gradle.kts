plugins {
    // hygradle comes onto the classpath via gg.ginco.hygradle.settings (0.7.1) in
    // settings.gradle.kts, so no version is declared here.
    id("gg.ginco.hygradle")
    kotlin("jvm") version "2.3.21"
}

group = "gg.ginco"
version = "0.2.2"

dependencies {
    // Minigame framework (thin artifact from Maven Central; pulls
    // hytale-codec and kotlin-stdlib transitively). Compile-time only —
    // at RUNTIME the classes resolve through the plugin bridge from the
    // framework plugin installed in mods/ (hard dependency declared below).
    // Never bundle it: one server, one framework. 0.7.0 targets Hytale
    // 0.8.0 and carries the framework-owned Minigame/MinigameMap asset
    // types, the queue flows and the member events.
    implementation("gg.ginco:hytale-minigame-framework:0.7.0")
}


// Dependency plugin jars deployed into the dev server's mods/ at boot. hygradle
// rebuilds mods/ from scratch on every runServer (stale jars from renamed or
// re-versioned plugins would otherwise load twice), so jars dropped into
// run/mods/ by hand are wiped — the framework fat jar and the Kotlin carrier
// must be declared here. Both resolve from the sibling checkouts, the layout
// this workspace and CI keep.
val siblingJar: (String, String) -> java.nio.file.Path? = { dir, prefix ->
    rootProject.file("../$dir/build/libs")
        .listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".jar") }
        ?.maxByOrNull { it.name }?.toPath()
}

val frameworkJar = siblingJar("hytale-minigame-framework", "hytale-minigame-framework-")
val carrierJar = siblingJar("kotlin-for-hytale", "kotlin-for-hytale-")
if (frameworkJar == null || carrierJar == null) {
    println(
        "WARN: framework/carrier jar not found in the sibling checkouts — the dev " +
            "server will refuse this plugin (its manifest hard-depends on both). " +
            "Build hytale-minigame-framework and kotlin-for-hytale first."
    )
}

hytale {
    group = "gg.ginco"
    name = "save-the-kweebecs"
    description = "Save the Kweebecs minigame for Hytale"
    serverVersion = "0.8.0"
    mainClass = "gg.ginco.savethekweebecs.Plugin"
    // No bundling: the framework must exist exactly ONCE per server (its own
    // jar in mods/), because each plugin jar gets its own PluginClassLoader —
    // two bundled copies would mean two frameworks with split static state
    // (registries, instances, commands). Framework + codec + kotlin-stdlib
    // classes resolve at runtime through the plugin bridge, which searches
    // declared hard dependencies FIRST (PluginBridgeClassLoader.loadClass0,
    // dependency order before the last-resort all-plugins pass).
    bundleDependencies = false

    // Hard dependency: the server refuses to load this plugin when the
    // framework plugin (installed from its GitHub Release fat jar) is absent.
    // >=0.7 — tracks the framework release we compile against; the
    // framework-owned Minigame/MinigameMap asset types that our bundled
    // pack feeds live here (docs/ASSETS.md).
    depends("gg.ginco:MinigameFramework", ">=0.7")
    // The Kotlin runtime contract: our classes bind stdlib through the
    // carrier's loader; without this hard dep the resolution would be
    // best-effort across whatever else happens to carry stdlib.
    depends("gg.ginco:KotlinForHytale", ">=0.1.2")
    // Round music is forced through the builtin Audio plugin's ForcedMusicTracker.
    depends("Hytale:Audio", "*")

    // Bundle an asset pack INSIDE this plugin jar: the jar itself is registered
    // as an AssetPack (zip filesystem, PackSource.RUNTIME — see server source
    // PluginManager.registerAssetPackIfNeeded) right after setup() and before
    // start(), so assets under src/main/resources' pack layout are live by the
    // time our start() reads them; see docs/ASSETS.md.
    includesAssetPack = true

    // The dev server's mods/ is rebuilt from scratch on every runServer, so the
    // framework fat jar and the Kotlin carrier must be declared here (resolved
    // above) — dropping them into run/mods/ by hand does not survive a run.
    server {
        extraMods.from(listOfNotNull(frameworkJar, carrierJar))
    }
}

// bundleDependencies unpacks several jars into one (kotlin-stdlib is
// multi-release): duplicate module-info/class entries are expected and must
// be excluded rather than failing the jar task.
tasks.named<org.gradle.api.tasks.bundling.Jar>("jar") {
    duplicatesStrategy = org.gradle.api.file.DuplicatesStrategy.EXCLUDE
}
