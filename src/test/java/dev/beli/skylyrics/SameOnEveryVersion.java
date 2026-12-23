package dev.beli.skylyrics;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * A test class whose code is the same on every Minecraft version: it and everything it reaches use no Minecraft, Fabric
 * or LWJGL class, no library the game brings in a version of its own (ICU, Gson, Guava...), and Stonecutter changes
 * none of their source files. Running it ten times per system proves nothing new, so it runs only on the oldest
 * version, the version the code in src/ is written for (or one halfway, when that is the oldest or newest) and the
 * newest (one of each in every CI shard; the build sets skylyrics.sameOnEveryVersion). SameOnEveryVersionTest checks on
 * every version that the marked classes really are the same there, so a class that starts to use Minecraft fails that
 * test until the mark goes.
 * A run with --tests (or --tests=) runs a marked class on any version.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@EnabledIfSystemProperty(named = "skylyrics.sameOnEveryVersion", matches = "run",
	disabledReason = "same code on every version: runs on the oldest, the source's and the newest version only")
public @interface SameOnEveryVersion {
}
