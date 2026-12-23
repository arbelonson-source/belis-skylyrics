package dev.beli.skylyrics.render;

import java.util.function.Function;

/**
 * A few remembered results, found by value equality of the whole key, so it never grows. A new result replaces the
 * one asked for longest ago, so texts drawn every frame stay while one-off ones go first. Put every input the result
 * depends on into the key: a hit is only ever the answer for exactly that key. Render thread only.
 */
final class SmallCache<K, V> {
	private final Object[] keys;
	private final Object[] values;
	/** When each slot was last asked for or filled (0: never), from {@link #clock}. */
	private final long[] used;
	private long clock;

	SmallCache(int slots) {
		keys = new Object[slots];
		values = new Object[slots];
		used = new long[slots];
	}

	/** The remembered result for a key equal to {@code probe}, or null. Allocates nothing, so a reused probe is fine. */
	@SuppressWarnings("unchecked")
	V find(Object probe) {
		for (int i = 0; i < keys.length; i++) {
			if (probe.equals(keys[i])) {
				used[i] = ++clock;
				return (V) values[i];
			}
		}
		return null;
	}

	/** Remembers a result; {@code key} must be an object of its own, never a probe that is reused. */
	void put(K key, V value) {
		int slot = 0;
		for (int i = 1; i < used.length; i++) {
			if (used[i] < used[slot]) {
				slot = i;
			}
		}
		keys[slot] = key;
		values[slot] = value;
		used[slot] = ++clock;
	}

	V get(K key, Function<K, V> make) {
		V known = find(key);
		if (known != null) {
			return known;
		}
		V made = make.apply(key);
		put(key, made);
		return made;
	}
}
