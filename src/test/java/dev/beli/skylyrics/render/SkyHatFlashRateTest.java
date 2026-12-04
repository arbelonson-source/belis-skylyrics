package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.beli.skylyrics.config.SkyLyricsConfig.SkySpeed;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Seizure safety for what the sky and the hats do on their own: the brightness they lift with each line, however fast the
 * lines come, and the speed of every wave the painted skies and star twinkles run on. (The line clock alone is in CalmTest.)
 */
class SkyHatFlashRateTest {
	private static final long SETTLE = 450_000_000L, MS = 1_000_000L;
	private static final Path RENDER = Path.of("src/client/java/dev/beli/skylyrics/render");

	/** The seconds at which the value starts to rise after not rising: one lift of brightness. */
	private static List<Double> liftStarts(long gapMs, boolean sky) {
		LineClock clock = new LineClock();
		clock.frame(true, false, 0, 0, SETTLE);
		List<Double> starts = new ArrayList<>();
		float previous = Float.NaN;
		boolean rising = false;
		for (long t = 0; t <= 30_000; t += 5) {
			long now = t * MS;
			clock.frame(true, false, (int) (t / gapMs), now, SETTLE);
			float since = clock.flashSince(now);
			float value = sky ? SkyEffects.beatAt(since, SkyEffects.BEAT_REST) : HatLayer.brightness(since);
			boolean up = !Float.isNaN(previous) && value > previous + 1e-6f;
			if (up && !rising) {
				starts.add(t / 1000.0);
			}
			rising = up;
			previous = value;
		}
		return starts;
	}

	@Test
	void theSkyAndTheHatLiftNoMoreThanThreeTimesASecondWhateverTheLineSpeed() {
		// Catches the sky or hat reading an ungated line start: lines 100 to 330 ms apart then lifted them every line
		for (boolean sky : new boolean[] {true, false}) {
			for (long gap : new long[] {100, 130, 200, 250, 300, 330}) {
				List<Double> starts = liftStarts(gap, sky);
				assertTrue(starts.size() > 20, (sky ? "sky " : "hat ") + gap + " ms: only " + starts.size() + " lifts, the test went blind");
				for (int i = 3; i < starts.size(); i++) {
					assertTrue(starts.get(i) - starts.get(i - 3) >= 1.0 - 1e-9,
							(sky ? "sky " : "hat ") + gap + " ms: 4 lifts in " + (starts.get(i) - starts.get(i - 3)) + " s at " + starts.get(i - 3));
				}
			}
		}
	}

	/** The fastest a wave in a sky source runs, in radians a second (its rate literal, a modulo term at its largest). */
	private static double rate(String expression) {
		String text = expression.replaceAll("\\(\\s*i\\s*%\\s*(\\d+)\\s*\\)", "#$1");
		double sum = 0;
		for (String term : text.split("\\+")) {
			double product = 1;
			boolean numeric = false;
			Matcher number = Pattern.compile("#(\\d+)|(\\d+\\.?\\d*)").matcher(term);
			while (number.find()) {
				numeric = true;
				product *= number.group(1) != null ? Integer.parseInt(number.group(1)) - 1 : Double.parseDouble(number.group(2));
			}
			sum += numeric ? product : 0;
		}
		return sum;
	}

	@Test
	void everySkyWaveStaysUnderThreeCyclesASecondAtTheFastestSkySpeed() throws IOException {
		// Catches a twinkle or shimmer whose rate was typed in too big: it would flash faster than three times a second
		Pattern wave = Pattern.compile("SkyClock\\.phase\\(\\s*\\w+\\s*,\\s*([^,]+?)\\s*,");
		double limit = 3 * 2 * Math.PI / SkySpeed.FAST.factor;
		int seen = 0;
		try (Stream<Path> files = Files.list(RENDER)) {
			for (Path file : files.filter(f -> f.getFileName().toString().matches(".*Sky.*\\.java|Constellations\\.java")).toList()) {
				Matcher m = wave.matcher(Files.readString(file, StandardCharsets.UTF_8));
				while (m.find()) {
					seen++;
					double rate = rate(m.group(1));
					assertTrue(rate <= limit, file.getFileName() + ": wave rate '" + m.group(1) + "' = " + rate + " rad/s, over " + limit);
				}
			}
		}
		assertTrue(seen >= 12, "only " + seen + " waves found, the scan went blind");
	}
}
