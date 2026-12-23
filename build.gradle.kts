plugins {
	// Applies the right Loom for this Minecraft version (see settings.gradle.kts)
	id("dev.kikugie.loom-back-compat")
}

// Built once per Minecraft version (stonecutter.properties.toml). The version goes in the jar name so the jars are
// told apart.
val mc = sc.current.version
// mod.jar_mc names a jar that covers several patch releases, like 26.1 for 26.1 to 26.1.2
version = "${property("mod.version")}+${findProperty("mod.jar_mc") ?: mc}"
base.archivesName = property("mod.archives") as String

val requiredJava: JavaVersion = if (sc.current.parsed >= "26.1") JavaVersion.VERSION_25 else JavaVersion.VERSION_21

repositories {
	// Mod Menu (com.terraformersmc) comes only from TerraformersMC's Maven and Modrinth's packages only from Modrinth:
	// otherwise Gradle may ask Maven Central first (Loom adds it ahead of these), and a "too many requests" answer from
	// there fails the build though the right repository has the file
	exclusiveContent {
		forRepository { maven("https://maven.terraformersmc.com/releases/") { name = "Terraformers" } }
		filter { includeGroup("com.terraformersmc") }
	}
	maven("https://maven.terraformersmc.com/releases/") { name = "Terraformers (anything else)" }
	exclusiveContent {
		forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
		filter { includeGroup("maven.modrinth") }
	}
	mavenCentral()
}

loom {
	splitEnvironmentSourceSets()

	mods {
		create("skylyrics") {
			sourceSet(sourceSets["main"])
			sourceSet(sourceSets["client"])
		}
	}
}

// Use mod{type} even on 26.1+: loom-back-compat turns them into the plain ones there
dependencies {
	minecraft("com.mojang:minecraft:$mc")
	loomx.applyMojangMappings()
	modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
	modImplementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")

	// Newer Minecraft ships these null annotations itself; older ones need them to compile
	compileOnly("org.jspecify:jspecify:1.0.0")

	// Optional: adds a config button in Mod Menu when it is installed
	modCompileOnly("com.terraformersmc:modmenu:${property("deps.modmenu")}")

	// Optional: the top bar steps aside for Jade's block-info panel. Compiled against only (Jade loads the plugin class itself)
	modCompileOnly("maven.modrinth:jade:${property("deps.jade")}")

	// Optional: the same for WTHIT's panel. Compiled against only (WTHIT loads the plugin class itself)
	modCompileOnly("maven.modrinth:wthit:${property("deps.wthit")}")

	// Only in the test game (runClient), to check the lyrics with Sodium + Iris shaders. Not shipped.
	modLocalRuntime("maven.modrinth:sodium:${property("deps.sodium")}")
	modLocalRuntime("maven.modrinth:iris:${property("deps.iris")}")
	// Iris bundles these, but the test game needs them on the classpath directly
	localRuntime("org.anarres:jcpp:1.4.14")
	localRuntime("io.github.douira:glsl-transformer:3.0.0-pre3")
	localRuntime("org.antlr:antlr4-runtime:4.13.1")

	// Talks to music players over D-Bus (MPRIS) on Linux. Bundled inside the mod jar.
	val dbus = property("deps.dbus_java")
	"clientImplementation"("com.github.hypfvieh:dbus-java-core:$dbus")
	"clientImplementation"("com.github.hypfvieh:dbus-java-transport-native-unixsocket:$dbus")
	include("com.github.hypfvieh:dbus-java-core:$dbus")
	include("com.github.hypfvieh:dbus-java-transport-native-unixsocket:$dbus")

	testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// A test game that runs like a real install: the built jar with the published Fabric API, Sodium, Iris and Mod Menu,
// the way a player installs it. Catches problems that only show up outside the dev game.
val productionMods: Configuration by configurations.creating { isTransitive = false }

dependencies {
	productionMods("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
	productionMods("maven.modrinth:sodium:${property("deps.sodium")}")
	productionMods("maven.modrinth:iris:${property("deps.iris")}")
	productionMods("com.terraformersmc:modmenu:${property("deps.modmenu")}")
}

tasks.register<net.fabricmc.loom.task.prod.ClientProductionRunTask>("runProductionClient") {
	mods.from(loomx.modJar)
	// -PmodsDir=/path/to/mods tries the jar next to a player's own mod list instead
	if (project.hasProperty("modsDir")) {
		mods.from(fileTree(project.property("modsDir").toString()) { include("*.jar") })
	} else {
		mods.from(productionMods)
		// -Pextra_mods_dir=/path adds the jars in that folder (the screenshots workflow's extra_mods input)
		if (project.hasProperty("extra_mods_dir")) {
			mods.from(fileTree(project.property("extra_mods_dir").toString()) { include("*.jar") })
		}
	}
	// -Pjar_from_mods=true (the screenshots workflow's release_jar input) leaves this build's own jar out of the mods (the
	// task adds it by itself too): a released jar sits in the game's own mods folder, where Fabric finds it and the
	// in-game updater can replace it
	if (project.hasProperty("jar_from_mods")) {
		val all = project.files(*mods.from.toTypedArray())
		mods.setFrom(all.filter { !it.name.startsWith("belis-skylyrics") })
	}
	jvmArgs.add("-Dskylyrics.testHook=true")
	// -PwindowSize=1600x900 sets the game window's size
	if (project.hasProperty("windowSize")) {
		val (w, h) = project.property("windowSize").toString().split("x")
		programArgs.addAll("--width", w, "--height", h)
	}
	// -PquickPlay=WorldName opens that world straight away
	if (project.hasProperty("quickPlay")) {
		programArgs.addAll("--quickPlaySingleplayer", project.property("quickPlay").toString())
	}
	// Each version gets its own game folder, since worlds don't load in older versions. Named after the node (26.4 for
	// the node that plays 26.4.1): .github/scripts/game-check.sh looks for run-prod-<node>
	val node = sc.current.project
	runDir = rootProject.file(if (node == "1.21.11") "run-prod" else "run-prod-$node")
}

// -Ploader=quilt (the screenshots workflow's loader input) plays the same test game on Quilt Loader instead of Fabric
// Loader: the game starts through Quilt's launcher class, Quilt's jar replaces Fabric Loader's on the class path and
// Quilt is told where the mods are (it reads loader.addMods, not fabric.addMods). Fabric API etc. stay the same.
if (findProperty("loader") == "quilt") {
	val quiltLoader: Configuration by configurations.creating { isTransitive = false }
	// Exclusive, so Gradle asks only the Quilt repo for org.quiltmc: Maven Central came first and answered 429 (too many
	// requests), which stops the resolution instead of falling through to the next repository
	repositories {
		exclusiveContent {
			forRepository { maven("https://maven.quiltmc.org/repository/release/") { name = "Quilt" } }
			filter { includeGroup("org.quiltmc") }
		}
	}
	dependencies {
		quiltLoader("org.quiltmc:quilt-loader:0.30.2")
		quiltLoader("org.quiltmc:quilt-json5:1.0.4+final")
		quiltLoader("org.quiltmc:quilt-config:1.3.3")
	}
	tasks.named<net.fabricmc.loom.task.prod.ClientProductionRunTask>("runProductionClient") {
		val task = this
		jvmArgs.add(provider { "-Dloader.addMods=" + task.mods.files.joinToString(File.pathSeparator) })
		// Done while the task is configured: Gradle freezes the class path before doFirst runs
		val base = net.fabricmc.loom.task.prod.AbstractProductionRunTask::class.java
		val classpath = base.getDeclaredMethod("getClasspath").also { it.isAccessible = true }
			.invoke(task) as ConfigurableFileCollection
		@Suppress("UNCHECKED_CAST")
		val mainClass = base.getDeclaredMethod("getMainClass").also { it.isAccessible = true }
			.invoke(task) as Property<String>
		val original = project.files(*classpath.from.toTypedArray())
		classpath.setFrom(quiltLoader, original.filter { !it.name.startsWith("fabric-loader-") })
		mainClass.set("org.quiltmc.loader.impl.launch.knot.KnotClient")
	}
}

sourceSets {
	test {
		compileClasspath += sourceSets["client"].output + sourceSets["client"].compileClasspath
		runtimeClasspath += sourceSets["client"].output + sourceSets["client"].runtimeClasspath
	}
}

tasks.test {
	useJUnitPlatform()
	// Some tests read the lang files and sources from src/
	workingDir = rootProject.projectDir
	// Each version's test JVM unpacks LWJGL's native libraries into its own folder: all 9 run at once, and on Windows
	// two of them writing the same shared lwjgl.dll left a half-written file ("not a valid Win32 application")
	systemProperty("org.lwjgl.system.SharedLibraryExtractPath", layout.buildDirectory.dir("lwjgl-natives").get().asFile.absolutePath)
	// No unit test may load a native library (LWJGL's memory and image code): one that did crashed a Windows test JVM with an
	// access violation (2026-11-22). A test that tries fails with IllegalCallerException; give it a pure-Java stand-in instead
	jvmArgs("--illegal-native-access=deny")
	// A class marked @SameOnEveryVersion runs only on the versions fullTestNodes names (stonecutter.gradle.kts), or on any
	// version when --tests (either spelling: "--tests Name" or "--tests=Name") picks tests by hand.
	// SameOnEveryVersionTest compares this version's Stonecutter output with src/.
	val fullTests = sc.current.project in rootProject.extra["fullTestNodes"] as List<*>
	val byHand = gradle.startParameter.taskRequests.any { r -> r.args.any { it == "--tests" || it.startsWith("--tests=") } }
	systemProperty("skylyrics.sameOnEveryVersion", if (fullTests || byHand) "run" else "skip")
	systemProperty("skylyrics.activeVersion", sc.current.isActive)
	systemProperty("skylyrics.generatedSources", layout.buildDirectory.dir("generated").get().asFile.absolutePath)
	// Name every test in the log, so CI shows that the Windows ones really ran there
	testLogging {
		events("passed", "skipped", "failed")
		exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
	}
}

val resourceProps = mapOf(
	"version" to project.version.toString(),
	"minecraft" to property("mod.mc_compat").toString(),
	"fabric_api" to property("mod.fabric_api_min").toString(),
	"java" to requiredJava.majorVersion,
)

// The painted skies' shader files, one set for each generation of Minecraft's shader code (PaintedSkyType names them).
// From 1.21.2 on Minecraft reads every shader file of every mod as it loads its resources, and one that imports a file
// the game doesn't have stops it loading any: the world never opens (1.21.4 and 1.21.5 have no dynamictransforms.glsl,
// which the 1.21.6 and newer ones import). So each jar ships only its own version's. ShaderFilesLoadTest checks that
// these are the ones PaintedSkyType draws with, and that the version's own shader loader reads them.
val paintedSkyShaders: List<String> = when {
	sc.current.parsed >= "26.3" -> listOf()
	sc.current.parsed >= "1.21.9" -> listOf("painted_sky_1_21_9.fsh")
	sc.current.parsed >= "1.21.6" -> listOf("painted_sky_1_21_6.fsh")
	sc.current.parsed >= "1.21.5" -> listOf("painted_sky_1_21_2.fsh")
	sc.current.parsed >= "1.21.2" -> listOf("painted_sky_1_21_2.fsh", "painted_sky_1_21_2.json")
	else -> listOf("painted_sky_1_21_1.fsh", "painted_sky_1_21_1.json")
}

tasks.withType<ProcessResources>().configureEach {
	val props = resourceProps
	inputs.properties(props)
	filesMatching("fabric.mod.json") { expand(props) }
	filesMatching("*.mixins.json") { expand(props) }
	val shaders = paintedSkyShaders
	inputs.property("paintedSkyShaders", shaders)
	filesMatching("assets/skylyrics/shaders/**") { if (name !in shaders) exclude() }
}

tasks.withType<JavaCompile>().configureEach {
	options.release = requiredJava.majorVersion.toInt()
}

java {
	withSourcesJar()
	sourceCompatibility = requiredJava
	targetCompatibility = requiredJava
}

tasks.withType<Jar>().configureEach {
	val projectName = rootProject.name
	inputs.property("projectName", projectName)
	from(rootProject.file("LICENSE")) { rename { "${it}_$projectName" } }
}

// Puts every version's jar in the top build/libs, for the release
val collectJars by tasks.registering(Copy::class) {
	from(loomx.modJar.flatMap { it.archiveFile })
	into(rootProject.layout.buildDirectory.dir("libs"))
}
tasks.named("build") { finalizedBy(collectJars) }
