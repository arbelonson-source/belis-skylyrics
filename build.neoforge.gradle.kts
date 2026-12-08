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
val client: SourceSet by sourceSets.creating

neoForge {
	version = property("deps.neoforge") as String

	mods {
		create("skylyrics") {
			sourceSet(sourceSets["main"])
			sourceSet(client)
		}
	}

	addModdingDependenciesTo(client)
}

dependencies {
	"clientCompileOnly"("org.jspecify:jspecify:1.0.0")

	val dbus = property("deps.dbus_java")
	for (lib in listOf("com.github.hypfvieh:dbus-java-core:$dbus", "com.github.hypfvieh:dbus-java-transport-native-unixsocket:$dbus")) {
		"clientImplementation"(lib)
		// Bundled inside the mod jar, NeoForge's way (Fabric's include)
		jarJar(lib)
		"additionalRuntimeClasspath"(lib)
	}
}

sourceSets {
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
	exclude("dev/beli/skylyrics/compat/**", "dev/beli/skylyrics/gui/ModMenuIntegration.java")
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
