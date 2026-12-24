pluginManagement {
	repositories {
		// ModDevGradle, the NeoForge node's build plugin, comes only from NeoForge's own Maven, and the one library it needs only
		// from the plugin portal. Every Gradle run asks for them, a Fabric version's too, and otherwise Gradle asks Maven Central
		// first: a "too many requests" answer from there fails the build though the right repository has the file
		exclusiveContent {
			forRepository { maven("https://maven.neoforged.net/releases") { name = "NeoForged" } }
			filter { includeGroupAndSubgroups("net.neoforged") }
		}
		exclusiveContent {
			forRepository { gradlePluginPortal { name = "Plugin portal's own" } }
			filter { includeGroupAndSubgroups("gradle.plugin") }
		}
		mavenCentral()
		gradlePluginPortal()
		maven("https://maven.fabricmc.net/") { name = "Fabric" }
		maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
		maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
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
		versions("1.21.1", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11", "26.1.2", "26.2", "26.3")
		// The node keeps the name 26.4 (so :26.4:test, run-prod-26.4 and the CI shards stay) but builds, tests and plays
		// Minecraft 26.4.1, the version players get; its jar is still +26.4 and claims ~26.4 (stonecutter.properties.toml)
		version("26.4", "26.4.1")
		// The NeoForge beta node: same Minecraft 1.21.11, its own build script (ModDevGradle instead of Loom)
		version("1.21.11-neoforge", "1.21.11").buildscript("build.neoforge.gradle.kts")
		vcsVersion = "1.21.11"
	}
}

rootProject.name = "belis-skylyrics"
