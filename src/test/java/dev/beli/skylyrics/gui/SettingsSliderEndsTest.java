package dev.beli.skylyrics.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.Test;

import com.mojang.blaze3d.platform.InputConstants;

import dev.beli.skylyrics.config.SkyLyricsConfig;

/**
 * Every slider of the real settings tabs, moved with the mouse and with the arrows: both ends are reached exactly, each
 * press moves one step, and what the slider holds is what the settings file keeps (loading the file back changes nothing,
 * so the number shown is the number saved).
 */
class SettingsSliderEndsTest {
	private static final KeyEvent LEFT = new KeyEvent(InputConstants.KEY_LEFT, 0, 0);
	private static final KeyEvent RIGHT = new KeyEvent(InputConstants.KEY_RIGHT, 0, 0);

	private static double field(Controls.Slider s, String name) throws Exception {
		Field f = Controls.Slider.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.getDouble(s);
	}

	private static List<Controls.Slider> sliders(SettingsScreenHarness s) throws Exception {
		s.withLyricsService();
		List<Controls.Slider> out = new ArrayList<>();
		for (String tab : new String[] {"lyricsTab", "lookTab", "musicTab", "displayTab", "aboutTab"}) {
			Method m = SkyLyricsScreen.class.getDeclaredMethod(tab);
			m.setAccessible(true);
			@SuppressWarnings("unchecked")
			List<Controls.Card> cards = (List<Controls.Card>) m.invoke(s.screen);
			for (Controls.Card card : cards) {
				for (Controls.Row row : card.rows()) {
					// "This song" has no song to belong to here; Timing is the same slider
					if (row instanceof Controls.Slider slider && !row.label.equals("This song")) {
						row.x = 0;
						row.w = 300;
						out.add(slider);
					}
				}
			}
		}
		return out;
	}

	/** The settings as the file would hold them, after the game read them back: whatever the file would change shows here. */
	private static String reloaded(SkyLyricsConfig cfg) throws Exception {
		Gson gson = new Gson();
		String before = gson.toJson(cfg);
		Method fix = SkyLyricsConfig.class.getDeclaredMethod("fix");
		fix.setAccessible(true);
		fix.invoke(cfg);
		return before + "\n" + gson.toJson(cfg);
	}

	@Test
	void everySliderReachesBothEndsAndKeepsWhatItShows() throws Exception {
		try (SettingsScreenHarness s = new SettingsScreenHarness()) {
			SkyLyricsConfig cfg = s.get("cfg");
			List<Controls.Slider> all = sliders(s);
			assertTrue(all.size() >= 14, "only " + all.size() + " sliders found");
			List<String> wrong = new ArrayList<>();
			for (Controls.Slider slider : all) {
				double min = field(slider, "min"), max = field(slider, "max"), step = field(slider, "step");
				Field g = Controls.Slider.class.getDeclaredField("get");
				g.setAccessible(true);
				DoubleSupplier get = (DoubleSupplier) g.get(slider);
				int steps = (int) Math.round((max - min) / step);
				String name = slider.label + " " + min + ".." + max + " step " + step;
				// the mouse: past either end of the line is the end, and a press-and-drag lands on a step
				slider.dragging = true;
				slider.drag(-500, 0);
				if (Math.abs(get.getAsDouble() - min) > 1e-6 * Math.max(1, Math.abs(min))) {
					wrong.add(name + ": the left end reads " + get.getAsDouble());
				}
				if (!same(cfg)) {
					wrong.add(name + ": the left end is not kept by the file");
				}
				double last = get.getAsDouble();
				for (int x = 194; x <= 194 + Controls.Slider.WIDTH; x++) {
					slider.drag(x, 0);
					double v = get.getAsDouble();
					double at = (v - min) / step;
					if (v < last - 1e-9 || Math.abs(at - Math.rint(at)) > 1e-3 || v > max + 1e-6 || v < min - 1e-6) {
						wrong.add(name + ": the mouse at " + x + " gives " + v + " after " + last);
						break;
					}
					last = v;
				}
				slider.drag(5000, 0);
				if (Math.abs(get.getAsDouble() - max) > 1e-6 * Math.max(1, Math.abs(max))) {
					wrong.add(name + ": the right end reads " + get.getAsDouble());
				}
				if (!same(cfg)) {
					wrong.add(name + ": the right end is not kept by the file");
				}
				slider.release();
				// the arrows: from the right end one step each way, then all the way to the left and back
				int pressed = 0;
				double before = get.getAsDouble();
				while (pressed < steps + 5) {
					slider.key(LEFT);
					double now = get.getAsDouble();
					if (now >= before) {
						break;
					}
					before = now;
					pressed++;
				}
				if (pressed != steps || Math.abs(before - min) > 1e-6 * Math.max(1, Math.abs(min))) {
					wrong.add(name + ": " + pressed + " Left presses from the right end reach " + before + ", wanted " + steps + " to " + min);
				}
				pressed = 0;
				while (pressed < steps + 5) {
					slider.key(RIGHT);
					double now = get.getAsDouble();
					if (now <= before) {
						break;
					}
					before = now;
					pressed++;
				}
				if (pressed != steps || Math.abs(before - max) > 1e-6 * Math.max(1, Math.abs(max))) {
					wrong.add(name + ": " + pressed + " Right presses from the left end reach " + before + ", wanted " + steps + " to " + max);
				}
				if (!same(cfg)) {
					wrong.add(name + ": a value the arrows reached is not kept by the file");
				}
			}
			assertEquals(List.of(), wrong);
		}
	}

	/** Whether reading the settings back (the clamps of a loaded file) leaves them as they are. */
	private static boolean same(SkyLyricsConfig cfg) throws Exception {
		String[] both = reloaded(cfg).split("\n");
		return both[0].equals(both[1]);
	}
}
