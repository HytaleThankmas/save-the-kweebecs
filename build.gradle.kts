plugins {
    // hygradle comes onto the classpath via gg.ginco.hygradle.settings (0.7.1) in
    // settings.gradle.kts, so no version is declared here.
    id("gg.ginco.hygradle")
    kotlin("jvm") version "2.3.21"
}

group = "gg.ginco"
version = "0.4.0"

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

// Instance cleanup tests exercise the same Hytale conditions used by the server.
configurations.testRuntimeOnly { extendsFrom(configurations.compileOnly.get()) }
tasks.test {
    useJUnitPlatform()
    systemProperty("java.util.logging.manager", "com.hypixel.hytale.logger.backend.HytaleLogManager")
}

// Dependency plugin jars deployed into the dev server's mods/ at boot. hygradle
// rebuilds mods/ from scratch on every runServer (stale jars from renamed or
// re-versioned plugins would otherwise load twice), so jars dropped into
// run/mods/ by hand are wiped. The Kotlin carrier is therefore declared here,
// resolved from the sibling checkout, the layout this workspace and CI keep.
val carrierJar = rootProject.file("../kotlin-for-hytale/build/libs")
    .listFiles { f -> f.name.startsWith("kotlin-for-hytale-") && f.name.endsWith(".jar") }
    ?.maxByOrNull { it.name }?.toPath()
if (carrierJar == null) {
    println(
        "WARN: kotlin-for-hytale jar not found in the sibling checkout. The dev " +
            "server will refuse this plugin (its manifest hard-depends on it). " +
            "Build kotlin-for-hytale first."
    )
}

hytale {
    group = "gg.ginco"
    name = "save-the-kweebecs"
    description = "Save the Kweebecs minigame for Hytale"
    serverVersion = "0.8.0"
    mainClass = "gg.ginco.savethekweebecs.Plugin"
    // No bundling: kotlin-stdlib comes from the KotlinForHytale carrier at
    // runtime, resolved through the plugin bridge, which searches declared
    // dependencies FIRST (PluginBridgeClassLoader.loadClass0).
    bundleDependencies = false

    // The Kotlin runtime contract: our classes bind stdlib through the
    // carrier's loader; without this hard dep the resolution would be
    // best-effort across whatever else happens to carry stdlib.
    depends("gg.ginco:KotlinForHytale", ">=0.1.2")
    // Round music is forced through the builtin Audio plugin's ForcedMusicTracker.
    depends("Hytale:Audio", "*")
    // Rounds run in instance worlds and read their markers from trigger volumes and points.
    depends("Hytale:Instances", "*")
    depends("Hytale:TriggerVolumes", "*")
    depends("Hytale:Points", "*")
    // Round worlds switch off world events such as goblin breaches.
    optDepends("Hytale:WorldEvents", "*")
    // GamesUI starts rounds through its GameStartEvent. Optional: the event is
    // resolved by name at start(), so the build never links against GamesUI.
    optDepends("Melodic:ThankmasGames", "*")

    // Bundle an asset pack INSIDE this plugin jar: the jar itself is registered
    // as an AssetPack (zip filesystem, PackSource.RUNTIME — see server source
    // PluginManager.registerAssetPackIfNeeded) right after setup() and before
    // start(), so assets under src/main/resources' pack layout are live by the
    // time our start() reads them; see docs/ASSETS.md.
    includesAssetPack = true

    server {
        extraMods.from(listOfNotNull(carrierJar))
    }
}

// bundleDependencies unpacks several jars into one (kotlin-stdlib is
// multi-release): duplicate module-info/class entries are expected and must
// be excluded rather than failing the jar task.
tasks.named<org.gradle.api.tasks.bundling.Jar>("jar") {
    duplicatesStrategy = org.gradle.api.file.DuplicatesStrategy.EXCLUDE
}

// Keep the SDK coordinate concrete; the runtime manifest accepts newer game versions.
tasks.named<gg.ginco.hygradle.tasks.GenerateManifestTask>("generatePluginManifest") {
    serverVersion.set(">0.8.1")
}
