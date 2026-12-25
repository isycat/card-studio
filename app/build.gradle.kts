import edu.sc.seis.launch4j.tasks.DefaultLaunch4jTask
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

buildscript {
    repositories { mavenCentral() }
    // For MergeJars (below): it copies the libraries' compressed entries into the exe's jar as they are.
    dependencies { classpath("org.apache.commons:commons-compress:1.27.1") }
}

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
    id("edu.sc.seis.launch4j")
    `java-test-fixtures` // what several test suites share, in src/testFixtures (the unit tests get it by default)
}

val coroutinesVersion = "1.10.2"

// Version components from environment (CI) or defaults, mirroring the DotaHALP! and PokéHALP! builds.
val majorVersion = System.getenv("APP_VERSION_MAJOR")?.toIntOrNull() ?: 1
val minorVersion = System.getenv("APP_VERSION_MINOR")?.toIntOrNull() ?: 0
val patchVersion = System.getenv("APP_VERSION_PATCH")?.toIntOrNull() ?: 0
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0

val appVersion = "$majorVersion.$minorVersion.$patchVersion.$buildNumber"
// MSI version combines patch and build number into a single build component (max 65535)
val msiBuildNumber = (patchVersion * 1000) + buildNumber
val msiVersion = "$majorVersion.$minorVersion.$msiBuildNumber"

// The plugins shipped in the plugins folder beside the exe: the eufyMake export.
val shippedPlugins by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

// Plugins only the tests load: the example plugin, a sample for plugin authors that doesn't ship.
val testPlugins by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

// What every test suite builds on, the unit tests' own besides.
val allTestsImplementation by configurations.creating
configurations.testImplementation { extendsFrom(allTestsImplementation) }

// The editor host's version, and compose-lib's, which the host brings (gradle/host.gradle.kts).
val editorHost: String by rootProject.extra
val composeLib: String by rootProject.extra

dependencies {
    implementation(project(":core"))
    implementation(project(":plugin-api"))
    implementation(project(":studio-shell"))
    implementation("com.isycat.compose:compose-lib:$composeLib")
    implementation("com.isycat:editor-module-frame:$editorHost")
    // compose-lib's published desktop library asks for the Linux natives it was built with, on every system. The app names
    // its own system's (compose.desktop.currentOs, below).
    components.withModule("com.isycat.compose:compose-lib-jvm") {
        allVariants { withDependencies { removeAll { it.group == "org.jetbrains.compose.desktop" } } }
    }
    testPlugins(project(":example-plugin"))
    shippedPlugins(project(":eufymake-export-plugin"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    // Not used by the app itself: plugins get it from the app rather than each bundling a copy (eufymake-lib needs it).
    runtimeOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutinesVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:$coroutinesVersion")

    // Testing. kotlin-test bound to JUnit 5 by name, as every test suite (below) builds on these and runs on JUnit 5.
    allTestsImplementation(kotlin("test-junit5"))
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    allTestsImplementation(compose.uiTest) // runComposeUiTest: real composition, layout and snapshot notifications
    // Only to check that the card files the web app writes (kit-editor's SheetCardFile) open as the app's own do. The
    // app itself never depends on the kit (see kit-editor/build.gradle.kts), so only the unit tests have it: the other
    // suites load the card makers as the app does, with the kit inside each.
    testImplementation(project(":kit-editor"))
    // What src/testFixtures shows besides the app itself: core's layer images (Art), the plugin API's tools (the installed
    // card makers'), and the held dispatcher's coroutines.
    testFixturesApi(project(":core"))
    testFixturesApi(project(":plugin-api"))
    testFixturesApi("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutinesVersion")
    testFixturesImplementation(compose.runtime) // the Compose compiler, which compiles every source set here, needs it
}

// The system's part of its Compose library's name, such as windows-x64.
val system = compose.dependencies.desktop.currentOs.substringAfter("desktop-jvm-").substringBefore(":")

configurations.configureEach {
    resolutionStrategy.eachDependency {
        // Compose 1.13 brings Skia's natives for every system in one library (45 MB); the app takes its own system's.
        if (target.name == "skiko-awt-runtime-all") {
            useTarget("${target.group}:skiko-awt-runtime-$system:${target.version}")
            because("The app runs on one system")
        }
        if (requested.group == "org.jetbrains.kotlinx" &&
            requested.name.startsWith("kotlinx-coroutines")
        ) {
            useVersion(coroutinesVersion)
            because("Keep coroutines aligned across the app and transitive deps to avoid runtime linkage issues.")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

// JVM memory flags, shared by every launch path: `gradlew run` (JavaExec, below), packaged distributions (the Compose
// `application`) and the Launch4j `.exe` (which caps the heap through maxHeapSize). A full-resolution A4 sheet is
// ~500 MB as ARGB while it renders, so the default heap isn't enough; the cap is lazy, so a slim session stays small.
val heapCap = "-Xmx4g"

// Plugins live in a plugins folder beside the exe; the shipped ones are copied there with it.
val pluginsDir = layout.buildDirectory.dir("launch4j/plugins")
val shipPlugins by tasks.registering(Sync::class) {
    description = "Copies the shipped plugins into the plugins folder beside the exe"
    from(shippedPlugins)
    into(pluginsDir)
    // Plugins installed there by Load plugin… or by a plugin's own build stay, older .chplugin ones too; other
    // leftovers, including shipped plugins' old names, are cleared.
    preserve {
        include("*.csplugin", "*.chplugin")
        exclude("eufymake.chplugin") // the eufyMake export before it was eufymake-export.chplugin
        exclude("example.chplugin", "eufymake-export.chplugin") // the shipped plugins before they were .csplugin
    }
}

// The splash screen the JVM shows the moment it starts, before any of the app's code has run, so launching is never a
// blank wait: drawn by the app's own SplashArt (startup/SplashImage.kt), which writes what it's doing over it later.
val splashFile = layout.buildDirectory.file("splash/splash.png")
val splashImage by tasks.registering(JavaExec::class) {
    description = "Draws the splash screen image"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.isycat.cardstudio.startup.SplashImageKt")
    systemProperty("java.awt.headless", "true")
    val out = splashFile // a local, so the configuration cache keeps the file rather than this script
    argumentProviders.add(CommandLineArgumentProvider { listOf(out.get().asFile.absolutePath) })
    outputs.file(out)
}

// The exe passes the JVM the splash beside it (see the Launch4j task's jvmOptions).
val shipSplash by tasks.registering(Copy::class) {
    description = "Copies the splash screen image beside the exe"
    from(splashImage)
    into(layout.buildDirectory.dir("launch4j"))
}

// The shipped plugins and the test-only ones, for the test suites that load them, by file name: cardstudio.plugin.example
// and so on.
val shippedPluginFiles = files(shippedPlugins, testPlugins)

fun Test.useShippedPlugins() {
    val plugins = shippedPluginFiles // a local, so the configuration cache keeps the files rather than this script
    inputs.files(plugins).withPropertyName("shippedPlugins").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            plugins.files.map { "-Dcardstudio.plugin.${it.nameWithoutExtension}=${it.absolutePath}" }
        },
    )
}

afterEvaluate {
    tasks.withType<JavaExec>().matching { it.name != splashImage.name }.configureEach {
        jvmArgs(heapCap)
        // `gradlew :app:run` has no exe to sit beside, so it's pointed at the exe's plugins folder and splash.
        dependsOn(shipPlugins, splashImage)
        systemProperty("cardstudio.pluginsDir", pluginsDir.get().asFile.absolutePath)
        jvmArgs("-splash:${splashFile.get().asFile.absolutePath}")
    }
}

sourceSets {
    named("main") {
        resources {
            // Include repo-level icons in the JAR/distributions so packaged apps can load them
            // from the classpath (independent of working directory).
            srcDir("icons")
        }
    }
}

// The app's tests come in four suites, each in its own folder under src/ and with its own task:
// - test: the unit tests. `gradlew test`, or `gradlew unitTest` for every module: seconds, the bar while working.
// - integrationTest: the tests that load the shipped plugins, which means building both plugins and eufymake-lib.
//   Part of `check`.
// - screenshots: renders every screen to build/screenshots, to review a change's look. Only when asked for.
// - zoomBenchmark: times the sheet preview zooming a full sheet of full-size cards, offscreen and in a window, into
//   build/benchmark. Only when asked for.
// The other suites build on the unit tests' libraries. Code more than one suite uses (the screenshots' Scene, the held
// dispatcher, the installed card makers) is in src/testFixtures.
testing {
    suites {
        val test by getting(JvmTestSuite::class) {
            useJUnitJupiter()
        }
        val integrationTest by registering(JvmTestSuite::class) {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(testFixtures(project()))
                // TitleBarWindowsTest asks a real window's hit test, as the system does.
                implementation("net.java.dev.jna:jna-platform:5.14.0")
            }
            targets.all {
                testTask.configure {
                    shouldRunAfter(test)
                    useShippedPlugins()
                    // InstalledPluginsTabsTest loads the plugins installed beside the exe, so a change there reruns it.
                    inputs.files(fileTree(pluginsDir) { include("*.csplugin") })
                        .withPropertyName("installedPlugins")
                        .withPathSensitivity(PathSensitivity.NAME_ONLY)
                        .optional()
                    mustRunAfter(shipPlugins)
                }
            }
        }
        register<JvmTestSuite>("screenshots") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(testFixtures(project()))
            }
            targets.all {
                testTask.configure {
                    description = "Renders the app's screens to build/screenshots"
                    useShippedPlugins()
                    maxHeapSize = "3g" // full-size card images, like the real app
                    val out = layout.buildDirectory.dir("screenshots").get().asFile
                    systemProperty("cardstudio.screenshotDir", out.absolutePath)
                    outputs.dir(out)
                    outputs.upToDateWhen { false }
                }
            }
        }
        register<JvmTestSuite>("zoomBenchmark") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation(testFixtures(project()))
            }
            targets.all {
                testTask.configure {
                    description = "Times the sheet preview zooming a full sheet"
                    useShippedPlugins()
                    maxHeapSize = "4g"
                    testLogging.showStandardStreams = true
                    val out = layout.buildDirectory.dir("benchmark").get().asFile
                    systemProperty("cardstudio.benchmarkDir", out.absolutePath)
                    // Its scratch files stay in the build folder.
                    systemProperty("java.io.tmpdir", temporaryDir.absolutePath)
                    // Window frames as fast as they're drawn, so each one's time is its own work rather than the wait for
                    // the display.
                    systemProperty("skiko.vsync.enabled", "false")
                    outputs.dir(out)
                    outputs.upToDateWhen { false }
                }
            }
        }
    }
}

for (suite in listOf("integrationTest", "screenshots", "zoomBenchmark")) {
    configurations.named("${suite}Implementation") { extendsFrom(allTestsImplementation) }
    configurations.named("${suite}RuntimeOnly") { extendsFrom(configurations.testRuntimeOnly.get()) }
    // Like the unit tests, each suite sees the app's internal declarations.
    kotlin.target.compilations.named(suite) { associateWith(kotlin.target.compilations.getByName("main")) }
}

tasks.check {
    dependsOn(testing.suites.named("integrationTest"))
}

// The real window with the card makers, to look at under Xvfb (see HostWindowCheck.kt): `--args=<files to open>`.
val hostWindowCheck by tasks.registering(JavaExec::class) {
    description = "Opens the real window with the card makers for 20 s and reports its icon"
    classpath = sourceSets["integrationTest"].runtimeClasspath
    mainClass.set("com.isycat.cardstudio.plugins.HostWindowCheckKt")
    systemProperty("cardstudio.configDir", layout.buildDirectory.dir("host-window-check/config").get().asFile.absolutePath)
    // `-PrenderApi=SOFTWARE` where there is no GPU (Xvfb), so a screenshot of the screen shows the window.
    providers.gradleProperty("renderApi").orNull?.let { systemProperty("skiko.renderApi", it) }
}

tasks.withType<Test>().configureEach {
    // Tests get an empty config folder of their own (see ConfigUtils), never the user's ~/.cardstudio.
    val testConfigDir = layout.buildDirectory.dir("$name-config").get().asFile
    systemProperty("cardstudio.configDir", testConfigDir.absolutePath)
    doFirst {
        testConfigDir.deleteRecursively()
        testConfigDir.mkdirs()
    }
}

// ✅ Compose config
compose.desktop {
    application {
        mainClass = "com.isycat.cardstudio.MainKt"

        jvmArgs += heapCap

        nativeDistributions {
            targetFormats(TargetFormat.Msi) // Launch4j produces the standalone .exe
            packageName = "cardSTUDIO"
            packageVersion = msiVersion

            modules("java.desktop", "jdk.unsupported")

            windows {
                shortcut = true
                iconFile.set(project.file("icons/app-icon-128.ico"))
                menuGroup = "cardSTUDIO"

                // Constant across all versions so the MSI installer can upgrade prior installs.
                upgradeUuid = "6f1c2d6e-3b8a-4c55-9e0f-2a7d4b1c8e93"

                dirChooser = true
            }
        }
        buildTypes.release.proguard {
            isEnabled.set(false) // ProGuard can interfere with reflective/native (JNA, ImageIO plugin) loading.
        }
    }
}

tasks.jar {
    manifest.attributes["Main-Class"] = "com.isycat.cardstudio.MainKt"
}

/**
 * Merges jars into one without unpacking them: each entry's compressed bytes are copied as they are, and where two jars
 * have the same path the first one's wins (what DuplicatesStrategy.EXCLUDE did). About a second for the exe's ~100 MB,
 * where a Jar task over zipTree() unpacks and recompresses every file of every library on each build.
 */
abstract class MergeJars : DefaultTask() {
    /** The jars, in classpath order: the app's own first. */
    @get:Classpath
    abstract val jars: ConfigurableFileCollection

    @get:Input
    abstract val mainClass: Property<String>

    @get:OutputFile
    abstract val archiveFile: RegularFileProperty

    @TaskAction
    fun merge() {
        val seen = HashSet<String>()
        ZipArchiveOutputStream(archiveFile.get().asFile).use { out ->
            val manifest = ZipArchiveEntry("META-INF/MANIFEST.MF")
            out.putArchiveEntry(manifest)
            out.write("Manifest-Version: 1.0\r\nMain-Class: ${mainClass.get()}\r\n\r\n".toByteArray())
            out.closeArchiveEntry()
            seen += manifest.name
            for (jar in jars.files.filter { it.isFile }) {
                @Suppress("DEPRECATION") // ZipFile.builder() is newer than some commons-compress another plugin may bring
                ZipFile(jar).use { zip ->
                    for (entry in zip.entriesInPhysicalOrder) {
                        if (seen.add(entry.name)) out.addRawArchiveEntry(entry, zip.getRawInputStream(entry))
                    }
                }
            }
        }
    }
}

// The jar Launch4j wraps into the standalone .exe: the app and every runtime library in one.
val fatJar by tasks.registering(MergeJars::class) {
    description = "Merges the app and its runtime libraries into the jar the exe wraps"
    jars.from(tasks.jar, configurations.runtimeClasspath)
    mainClass.set("com.isycat.cardstudio.MainKt")
    archiveFile.set(layout.buildDirectory.file("libs/app-all.jar"))
}

// The option that tells the app which exe started it. Without it the file types offer is never made.
val exeFileOption = "-Dlaunch4j.exefile=\"%EXEFILE%\""

// ✅ Launch4j wraps the uber JAR into a .exe
tasks.withType<DefaultLaunch4jTask> {
    dependsOn(fatJar)
    setJarTask(fatJar.get())
    outfile = "${rootProject.name}.exe"
    mainClassName = "com.isycat.cardstudio.MainKt"
    icon = "$projectDir/icons/app-icon-128.ico"
    productName = "cardSTUDIO"
    fileDescription = "cardSTUDIO"
    textVersion = appVersion
    version = appVersion
    maxHeapSize.set(4096) // MB — the same 4 GB cap as heapCap
    // Everything is inside the wrapped fat jar, so the exe's classpath is just itself: no library copies beside it.
    @Suppress("UNCHECKED_CAST")
    (copyConfigurable as Property<Any>).set(files())
    // The splash beside the exe (shipSplash), quoted in case the folder's path has spaces.
    jvmOptions.add("-splash:\"%EXEDIR%\\splash.png\"")
    // Launch4j names the exe only in its EXEFILE variable; the app reads it as launch4j.exefile to know its exe, for
    // the file types offer (Windows opens the files with it) and the taskbar pin.
    jvmOptions.add(exeFileOption)
}

tasks.named("createExe") {
    finalizedBy(shipPlugins, shipSplash)
    // The exe must pass exeFileOption: checked in the exe itself, as Launch4j wrote its options there.
    val exeFile = layout.buildDirectory.file("launch4j/${rootProject.name}.exe")
    val option = exeFileOption
    doLast {
        val exe = exeFile.get().asFile
        check(String(exe.readBytes(), Charsets.ISO_8859_1).contains(option)) {
            "${exe.name} doesn't pass $option, so the app can't tell which exe it is"
        }
    }
}
