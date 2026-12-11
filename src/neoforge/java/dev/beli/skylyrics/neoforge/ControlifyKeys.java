package dev.beli.skylyrics.neoforge;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collection;

/**
 * Lets Controlify's players put SkyLyrics' keys on controller buttons. Controlify offers every key it didn't see as one of
 * the game's own, and on NeoForge 1.21.11 (3.0.1) it takes that list once the options are built, when NeoForge has
 * already added the mods' keys: so it offers no mod's keys at all. Taking ours out of its list, before it makes its
 * buttons at the end of the game's loading, puts them back. Controlify is not built against: its list is a field it adds
 * to the options, found by name. Without Controlify, or with one that has this right, nothing is changed.
 */
public final class ControlifyKeys {
	private ControlifyKeys() {
	}

	/** Takes {@code ours} out of Controlify's list of the game's own keys; true if any was in it. */
	public static boolean handOver(Object options, Collection<?> ours) throws ReflectiveOperationException {
		boolean taken = false;
		for (Field field : options.getClass().getDeclaredFields()) {
			if (!field.getName().startsWith("controlify$") || !field.getType().isArray()) {
				continue;
			}
			field.setAccessible(true);
			Object[] saved = (Object[]) field.get(options);
			if (saved == null) {
				continue;
			}
			Object[] kept = Arrays.stream(saved).filter(key -> !ours.contains(key))
					.toArray(size -> (Object[]) Array.newInstance(field.getType().getComponentType(), size));
			if (kept.length < saved.length) {
				field.set(options, kept);
				taken = true;
			}
		}
		return taken;
	}
}
