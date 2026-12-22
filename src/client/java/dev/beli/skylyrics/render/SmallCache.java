package dev.beli.skylyrics.render;

import java.util.function.Function;

/**
 * A few remembered results, found by value equality of the whole key, so it never grows. A new result replaces the
 * oldest one not asked for since the last replacement went past it (a second chance), so texts drawn every frame stay
 * while one-off ones go first. Put every input the result depends on into the key: a hit is only ever the answer for
 * exactly that key. Render thread only.
 */
final class SmallCache<K, V> {
	private final Object[] keys;
	private final Object[] values;
	private final boolean[] used;
	private int next;

	SmallCache(int slots) {
		keys = new Object[slots];
		values = new Object[slots];
		used = new boolean[slots];
	}

	/** The remembered result for a key equal to {@code probe}, or null. Allocates nothing, so a reused probe is fine. */
	@SuppressWarnings("unchecked")
	V find(Object probe) {
		for (int i = 0; i < keys.length; i++) {
			if (probe.equals(keys[i])) {
				used[i] = true;
				return (V) values[i];
			}
		}
		return null;
	}

	/** Remembers a result; {@code key} must be an object of its own, never a probe that is reused. */
	void put(K key, V value) {
		int slot = freeSlot();
		keys[slot] = key;
		values[slot] = value;
	}

	/** The slot to fill next: the oldest one not asked for lately (at most one lap, so a full cache still takes one). */
	private int freeSlot() {
		while (used[next]) {
			used[next] = false;
			next = (next + 1) % keys.length;
		}
		int slot = next;
		next = (next + 1) % keys.length;
		return slot;
	}

	@SuppressWarnings("unchecked")
	V get(K key, Function<K, V> make) {
		for (int i = 0; i < keys.length; i++) {
			if (key.equals(keys[i])) {
				used[i] = true;
				return (V) values[i];
			}
		}
		V made = make.apply(key);
		put(key, made);
		return made;
	}
}
