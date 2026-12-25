package dev.beli.skylyrics.config;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.jspecify.annotations.Nullable;

/**
 * A look as a short text to send a friend: {@code SKY1:}, then the look settings that differ from {@link #USUAL} as flat
 * JSON in base64url. That JSON has no letter that makes a {@code -} or {@code _}, so a code is letters and digits only
 * and a chat app has nothing to turn into bold or italics.
 * <p>
 * A code comes from anyone, so nothing in it is trusted: only the settings in {@link #USUAL} are read, and each goes
 * through the same checks as a settings file's ({@link SkyLyricsConfig#parse}).
 */
public final class LookCode {
	static final String PREFIX = "SKY1:";
	/** The longest code read; one with every setting changed is about 1,500 letters. */
	static final int MAX_CODE = 4096;
	/** The longest text searched for a code: a chat message round it is fine, a whole file is not. */
	static final int MAX_TEXT = 16_384;

	private static final Pattern START = Pattern.compile(PREFIX, Pattern.CASE_INSENSITIVE);

	/**
	 * Every setting a code can hold, with the value a code that leaves it out stands for. A setting that isn't here is never
	 * written to a code and never changed by one, so nothing about the player goes in: no player name, Spotify ID, song
	 * timings, searches or updates choice. What the lyrics do in play (keep the middle clear, keep off players, hide in
	 * caves, the sky distance) stays each player's own too.
	 * <p>
	 * A new look setting can be added, with the value that looks like the codes from before it. A value here never changes,
	 * not even when that setting's default does: the codes people already sent would turn into another look.
	 */
	private static final String USUAL = """
			{
				"layout": "WORLD", "arcSplitLong": false, "placement": "SKY", "size": 1,
				"colorMode": "FIXED", "color": 13095156, "twoTone": false, "toneColor": 16740039,
				"smoothFont": true, "scriptFont": false, "boldFont": true, "roundFont": false,
				"depth": true, "shadow": true, "opacity": 1, "uppercase": false,
				"glow": 0, "glowPick": false, "glowColor": 16748504, "pulse": true,
				"animation": "WORDS", "karaoke": true, "growWord": false, "showPrevious": true, "showNext": true,
				"sky": "AURORA", "skyStrength": 0.7, "skyColors": "CLASSIC", "skySpeed": "NORMAL", "skyPulse": false,
				"constellations": true, "shootingStars": false, "twinkle": false,
				"worldWords": 7, "worldFade": 1.2, "worldDistance": 1, "worldTilt": 1, "worldRise": 1,
				"worldFlow": false, "worldCurve": 1, "worldHold": true, "worldNudge": true,
				"worldArrival": "POP", "worldLeave": "SHRINK", "worldSoft": false, "worldBig": true, "worldTint": true
			}
			""";

	private static final List<Field> FIELDS = new ArrayList<>();

	static {
		try {
			for (String name : SkyLyricsConfig.readObject(USUAL).keySet()) {
				FIELDS.add(SkyLyricsConfig.class.getField(name));
			}
		} catch (NoSuchFieldException e) {
			throw new IllegalStateException(e);
		}
	}

	private LookCode() {
	}

	/** The names of the settings a code can hold. */
	static List<String> names() {
		return FIELDS.stream().map(Field::getName).toList();
	}

	/** The look a code that holds nothing stands for. */
	static SkyLyricsConfig usual() {
		return SkyLyricsConfig.parse(USUAL).config();
	}

	/** The code for {@code cfg}'s look. */
	public static String encode(SkyLyricsConfig cfg) {
		SkyLyricsConfig usual = usual();
		JsonObject json = new JsonObject();
		for (Field f : FIELDS) {
			Object value = get(f, cfg);
			if (!value.equals(get(f, usual))) {
				json.add(f.getName(), value instanceof Boolean b ? new JsonPrimitive(b)
						: value instanceof Number n ? new JsonPrimitive(n) : new JsonPrimitive(((Enum<?>) value).name()));
			}
		}
		return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(json.toString().getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * The look of the first code in {@code text}, or null when there is none. Words round the code, line breaks a chat app
	 * put in it and direction marks do no harm. Only the settings a code can hold mean anything in the answer; take them
	 * over with {@link #copy}. A setting this version doesn't know is left out, and a value that isn't one is the default.
	 */
	public static @Nullable SkyLyricsConfig decode(@Nullable String text) {
		if (text == null || text.length() > MAX_TEXT) {
			return null;
		}
		for (Matcher m = START.matcher(text); m.find(); ) {
			JsonObject read = json(text, m.end());
			if (read != null) {
				JsonObject look = SkyLyricsConfig.readObject(USUAL);
				for (Field f : FIELDS) {
					if (read.get(f.getName()) instanceof JsonPrimitive value) {
						look.add(f.getName(), value);
					}
				}
				return SkyLyricsConfig.parse(look.toString()).config();
			}
		}
		return null;
	}

	/**
	 * The JSON of the code whose letters start at {@code from}, or null when they make none (half a code, a typo). It is flat,
	 * so it ends at its first closing brace: words after the code, read along as if they were more of it, come after that.
	 */
	private static @Nullable JsonObject json(String text, int from) {
		StringBuilder code = new StringBuilder();
		for (int i = from; i < text.length() && code.length() <= MAX_CODE; i++) {
			char c = text.charAt(i);
			if (c < 128 && (Character.isLetterOrDigit(c) || c == '-' || c == '_')) {
				code.append(c);
			} else if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && Character.getType(c) != Character.FORMAT) {
				break;
			}
		}
		if (code.length() % 4 == 1) {
			code.setLength(code.length() - 1); // one letter of a group holds no whole byte
		}
		String json = new String(Base64.getUrlDecoder().decode(code.toString()), StandardCharsets.UTF_8);
		int end = json.indexOf('}');
		return end < 0 ? null : SkyLyricsConfig.readObject(json.substring(0, end + 1));
	}

	/** Gives {@code to} the look of {@code from}: every setting a code can hold, and no other. */
	public static void copy(SkyLyricsConfig from, SkyLyricsConfig to) {
		try {
			for (Field f : FIELDS) {
				f.set(to, f.get(from));
			}
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether the two have the same look, down to the settings that change nothing with the rest of it. */
	public static boolean same(SkyLyricsConfig a, SkyLyricsConfig b) {
		for (Field f : FIELDS) {
			if (!get(f, a).equals(get(f, b))) {
				return false;
			}
		}
		return true;
	}

	private static Object get(Field f, SkyLyricsConfig cfg) {
		try {
			return f.get(cfg);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
