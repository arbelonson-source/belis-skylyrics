// The 1.21.11-neoforge node (feasibility branch). Same sources as the Fabric 1.21.11 node, run through Stonecutter with
// the "neoforge" constant, plus src/neoforge. The Fabric nodes use build.gradle.kts and don't see any of this.
plugins {
	id("net.neoforged.moddev") version "2.0.149"
}

val mc = sc.current.version
version = "${property("mod.version")}+$mc-neoforge"
base.archivesName = property("mod.archives") as String

repositories {
	mavenCentral()
}

// The same split as Loom's on the Fabric side, so Stonecutter generates the same source sets. The loader's own code and
// metadata are in src/neoforge, added to this node only (that folder is not run through Stonecutter: one version).
val client: SourceSet = sourceSets.create("client")

neoForge {
	version = property("deps.neoforge") as String

	mods {
		create("skylyrics") {
			sourceSet(sourceSets["main"])
			sourceSet(client)
		}
	}

	addModdingDependenciesTo(client)

	// Starts NeoForge's loader inside the `test` task (only for the tests picked below)
	unitTest {
		enable()
		testedMod = mods["skylyrics"]
	}

	// The test game, under the name and options of the Fabric side's, so the screenshots workflow can play it. It is a
	// development run (our classes, not the jar in a mods folder).
	runs {
		create("productionClient") {
			client()
			sourceSet = client
			systemProperty("skylyrics.testHook", "true")
			gameDirectory = rootProject.file("run-prod-$mc-neoforge")
			if (project.hasProperty("windowSize")) {
				val (w, h) = project.property("windowSize").toString().split("x")
				programArguments.addAll("--width", w, "--height", h)
			}
			if (project.hasProperty("quickPlay")) {
				programArguments.addAll("--quickPlaySingleplayer", project.property("quickPlay").toString())
			}
		}
	}
}

dependencies {
	"clientCompileOnly"("org.jspecify:jspecify:1.0.0")

	testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	val dbus = property("deps.dbus_java")
	for (lib in listOf("com.github.hypfvieh:dbus-java-core:$dbus", "com.github.hypfvieh:dbus-java-transport-native-unixsocket:$dbus")) {
		"clientImplementation"(lib)
		// Bundled inside the mod jar, NeoForge's way (Fabric's include)
		jarJar(lib)
	}
}

sourceSets {
	named("test") {
		compileClasspath += sourceSets["client"].output + sourceSets["client"].compileClasspath
		runtimeClasspath += sourceSets["client"].output + sourceSets["client"].runtimeClasspath
	}
	named("client") {
		java.srcDir(rootProject.file("src/neoforge/java"))
		compileClasspath += sourceSets["main"].output
		runtimeClasspath += sourceSets["main"].output
	}
	named("main") {
		resources.srcDir(rootProject.file("src/neoforge/resources"))
	}
}

// Jade, WTHIT and Mod Menu are Fabric builds here; their NeoForge hookups are not written yet
tasks.withType<JavaCompile>().configureEach {
	options.release = 21
	exclude("dev/beli/skylyrics/compat/JadeCompat.java", "dev/beli/skylyrics/compat/WthitCompat.java",
		"dev/beli/skylyrics/gui/ModMenuIntegration.java")
}

// The shared tests, for the common code on NeoForge. Left out: tests of Fabric's own pieces (the manifest, the Jade and
// WTHIT entries) and of the updater, which is off on NeoForge
tasks.named<JavaCompile>("compileTestJava") {
	exclude("dev/beli/skylyrics/update/**", "dev/beli/skylyrics/ModManifestTest.java", "dev/beli/skylyrics/compat/**")
}

// NeoForge's Minecraft asks the loader questions while its own classes load, so a test that starts up the game's
// registries needs the loader running: those run in `test`. Inside the loader every class and resource comes through the
// game's class loader, which most tests are not written for, so all the others run in `plainTest`, a plain JVM like
// Fabric's. `test` always runs `plainTest` after it, and both are part of `check`.
val testSources = rootProject.file("src/test/java")
val gameTests = fileTree(testSources) { include("**/*Test.java") }.files
	.filter { "Bootstrap.bootStrap()" in it.readText() }
	.map { it.relativeTo(testSources).invariantSeparatorsPath.removeSuffix(".java") }
	.flatMap { listOf("$it.class", "$it\$*.class") }

val plainTest = tasks.register<Test>("plainTest") {
	group = "verification"
	description = "The tests that need no NeoForge loader."
	testClassesDirs = sourceSets["test"].output.classesDirs
	// junit-fml starts the loader just by being on the classpath
	classpath = sourceSets["test"].runtimeClasspath.filter { !it.name.startsWith("junit-fml") }
	workingDir = rootProject.projectDir
	exclude(gameTests)
}

tasks.test {
	include(gameTests)
	finalizedBy(plainTest)
}

tasks.check {
	dependsOn(plainTest)
}

tasks.withType<Test>().configureEach {
	useJUnitPlatform()
	systemProperty("org.lwjgl.system.SharedLibraryExtractPath", layout.buildDirectory.dir("lwjgl-natives").get().asFile.absolutePath)
}

java {
	toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<ProcessResources>().configureEach {
	val props = mapOf("version" to project.version.toString(), "java" to "21", "neoforge" to project.property("deps.neoforge").toString())
	inputs.properties(props)
	filesMatching("META-INF/neoforge.mods.toml") { expand(props) }
	filesMatching("*.mixins.json") { expand(props) }
	exclude("fabric.mod.json", "waila_plugins.json")
	filesMatching("assets/skylyrics/shaders/**") { if (name != "painted_sky_1_21_9.fsh") exclude() }
}

tasks.jar {
	from(client.output)
	from(rootProject.file("LICENSE")) { rename { "${it}_belis-skylyrics" } }
}
