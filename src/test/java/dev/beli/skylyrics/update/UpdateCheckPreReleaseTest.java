package dev.beli.skylyrics.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Versions with a part after a dash (1.0.0-rc.10). The release workflow publishes any v* tag as a full release, so the update
 * check compares such versions too: their parts are ordered as semver orders them, numbers as numbers.
 */
class UpdateCheckPreReleaseTest {
	@Test
	void aNumberAfterTheDashCountsAsANumber() {
		assertTrue(UpdateCheck.compare("1.0.0-rc.10", "1.0.0-rc.9+1.21.11") > 0, "rc.10 is newer than rc.9: a player on rc.9 is told about it");
		assertTrue(UpdateCheck.compare("1.0.0-rc.9", "1.0.0-rc.10+1.21.11") < 0, "and rc.9 is never offered to a player on rc.10");
		assertTrue(UpdateCheck.compare("0.9.0-beta.11", "0.9.0-beta.2") > 0);
		assertTrue(UpdateCheck.compare("0.9.0-beta.02", "0.9.0-beta.2") == 0, "leading zeros don't make a number bigger");
		assertTrue(UpdateCheck.compare("1.0.0-rc.99999999999999999999", "1.0.0-rc.9") > 0, "longer than a long");
	}

	@Test
	void theRestIsOrderedAsSemverOrdersIt() {
		assertTrue(UpdateCheck.compare("1.0.0-alpha", "1.0.0-alpha.1") < 0, "fewer parts first");
		assertTrue(UpdateCheck.compare("1.0.0-alpha.1", "1.0.0-alpha.beta") < 0, "a number before a word");
		assertTrue(UpdateCheck.compare("1.0.0-alpha.beta", "1.0.0-beta") < 0);
		assertTrue(UpdateCheck.compare("1.0.0-beta.11", "1.0.0-rc.1") < 0);
		assertTrue(UpdateCheck.compare("1.0.0-rc.1", "1.0.0") < 0, "any dash version is older than the release itself");
		assertEquals(0, UpdateCheck.compare("v1.0.0-rc.1", "1.0.0-rc.1+26.1"));
	}

	/** The tag against the running version, which carries the Minecraft key after a +. */
	@Test
	void tagsAndRunningVersionsCompareAsTheyRead() {
		assertTrue(UpdateCheck.compare("v0.9.0", "0.8.0+1.21.11") > 0);
		assertEquals(0, UpdateCheck.compare("V0.9.0", "0.9.0+1.21.11"));
		assertEquals(0, UpdateCheck.compare("0.9", "0.9.0+1.21.11"), "a missing part is a zero");
		assertTrue(UpdateCheck.compare("0.8.0", "0.8.0-rc.1+1.21.11") > 0, "the release is offered to a player on its rc");
		assertTrue(UpdateCheck.compare("0.8.0-rc.1", "0.8.0+1.21.11") < 0, "an rc is never offered over its release");
		assertEquals(0, UpdateCheck.compare("1.0.0-rc.1+1.21.11", "1.0.0-rc.1"), "what comes after the + doesn't count");
		assertTrue(UpdateCheck.compare("1.0.0-rc.10", "1.0.0-rc.9+26.1-rc-1") > 0, "a dash in the Minecraft key is not part of the version");
		assertTrue(UpdateCheck.compare("0.10.0", "0.9.9+1.21.11") > 0);
		assertTrue(UpdateCheck.compare("v0.9.1", "0.9.0+1.21.11") > 0, "0.9.1 is offered to a player on 0.9.0");
		assertTrue(UpdateCheck.compare("v0.9.0", "0.9.1+1.21.11") < 0, "0.9.0 is never offered to a player on 0.9.1");
	}

	/** Every pair of a sorted list compares the way round the list has them: no two versions each count as newer than the other. */
	@Test
	void aSortedListOfVersionsComparesInItsOwnOrder() {
		List<String> sorted = List.of("0.8.0-alpha", "0.8.0-alpha.1", "0.8.0-alpha.beta", "0.8.0-beta", "0.8.0-beta.2",
				"0.8.0-beta.11", "0.8.0-rc.1", "0.8.0-rc.9", "0.8.0-rc.10", "0.8.0", "0.8.1-rc.1", "0.8.1", "0.10.0");
		for (int i = 0; i < sorted.size(); i++) {
			for (int j = 0; j < sorted.size(); j++) {
				assertEquals(Integer.signum(Integer.compare(i, j)), Integer.signum(UpdateCheck.compare(sorted.get(i), sorted.get(j))),
						sorted.get(i) + " against " + sorted.get(j));
			}
		}
	}
}
