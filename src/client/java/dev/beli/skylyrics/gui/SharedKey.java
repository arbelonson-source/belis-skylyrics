package dev.beli.skylyrics.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;

import dev.beli.skylyrics.Tr;

/**
 * A key the settings name ("J") with the other controls on the same key, as Minecraft's Controls screen marks them in
 * red: pressing it does both, which nothing else in the settings would tell.
 */
final class SharedKey {
	private SharedKey() {
	}

	/**
	 * The names of the bindings in {@code all}, other than {@code ours}, that {@code same} finds on its key (Minecraft's
	 * KeyMapping.same, which also tells a modifier-free J from a mouse button).
	 */
	static <K> List<String> others(K ours, Iterable<? extends K> all, BiPredicate<K, K> same, Function<K, String> name) {
		List<String> out = new ArrayList<>();
		for (K other : all) {
			if (other != ours && same.test(ours, other)) {
				out.add(name.apply(other));
			}
		}
		return out;
	}

	/** {@code key} alone when nothing else uses it, else "J, also used by Inventory". */
	static String shown(String key, List<String> others) {
		return others.isEmpty() ? key : Tr.t("%s, also used by %s", key, String.join(", ", others));
	}
}
