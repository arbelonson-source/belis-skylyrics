pluginManagement {
	repositories {
		mavenCentral()
		gradlePluginPortal()
		maven("https://maven.fabricmc.net/") { name = "Fabric" }
		maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
		maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
		// ModDevGradle for the NeoForge node: also on the plugin portal, but this keeps a portal hiccup from failing the build
		maven("https://maven.neoforged.net/releases") { name = "NeoForged" }
	}
}

plugins {
	// One source tree for every Minecraft version: comments like //? if >=26.2 pick the lines for each one
	id("dev.kikugie.stonecutter") version "0.9.8"
	// Picks the right Loom for each version (remapped before 26.1, plain from 26.1 on)
	id("dev.kikugie.loom-back-compat") version "0.4.2"
}

stonecutter {
	create(rootProject) {
		// Each one becomes its own jar. The code in git is written for vcsVersion.
		versions("1.21.1", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11", "26.1.2", "26.2", "26.3", "26.4")
		// The NeoForge feasibility node: same Minecraft 1.21.11, its own build script (ModDevGradle instead of Loom)
		version("1.21.11-neoforge", "1.21.11").buildscript("build.neoforge.gradle.kts")
		vcsVersion = "1.21.11"
	}
}

rootProject.name = "belis-skylyrics"
