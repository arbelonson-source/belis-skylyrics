package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * How our mixins hook into the game, read from the sources (which hold every Minecraft version's branch, in comments
 * the build switches on, so all versions are read at once). Sodium, Iris and the HUD mods hook the same classes, so
 * three things are pinned here:
 * <ul>
 * <li>no {@code @Redirect} or {@code @Overwrite}: two mods that redirect the same call, or overwrite the same method,
 * break each other (a wrapped call, {@code @WrapOperation}, always composes);</li>
 * <li>{@code cancellable = true} only where a hook really has to skip the game's own method: a cancel also hides the
 * method from every other mod's hook behind ours;</li>
 * <li>every hook of an optional feature says {@code require = 0}, so a mod that changes the target logs a warning
 * instead of stopping the game from starting, while the font hooks (which only work together) stay required.</li>
 * </ul>
 */
class MixinInjectionsTest {
	private static final Path MIXINS = Path.of("src/client/java/dev/beli/skylyrics/mixin");
	/** Every annotation that places a handler into the game's code. */
	private static final Pattern INJECTOR = Pattern.compile(
			"@(Inject|WrapOperation|WrapMethod|WrapWithCondition|ModifyExpressionValue|ModifyReturnValue|ModifyVariable|ModifyArg|ModifyArgs|ModifyConstant|Redirect)\\(");

	/** Mixins of features that work without them: each hook needs {@code require = 0}. */
	private static final List<String> OPTIONAL = List.of("DebugGroupContentsMixin", "DebugScreenOverlayMixin", "GuiMixin", "LevelRendererMixin", "MinecraftFrameMixin", "NowPlayingToastMixin", "PhotoFrameMixin", "SubmitTextMixin");
	/**
	 * The smooth-font hooks, which only make sense all together (a page of one size with letters placed for another would
	 * come out garbled), so a missed one must stop the start with a clear message instead of half applying.
	 */
	private static final List<String> REQUIRED = List.of("FontPageMixin", "FontTextureMixin", "GlyphStitcherMixin", "TrueTypeGlyphMixin");
	/** Reads fields only: a missing one fails the same way for the whole mod. */
	private static final List<String> ACCESSORS = List.of("BossHealthOverlayAccessor", "ChatComponentAccessor", "GuiOverlayAccessor",
			"SubtitleOverlayAccessor", "SubtitleTextAccessor", "ToastsAccessor", "SkyLyricsMixinPlugin");
	/** The one hook that has to skip the game's method: a page that doesn't take the letter says "no room" (null) at once. */
	// SubmitTextMixin: on 26.4 the lyrics' own text (only theirs, only while they submit) is handed to the phase after water,
	// ice and stained glass instead of vanilla's, so vanilla must not submit it a second time
	private static final Map<String, Integer> CANCELLABLE = Map.of("FontTextureMixin", 1, "SubmitTextMixin", 1);

	private static Map<String, String> sources() throws IOException {
		Map<String, String> out = new TreeMap<>();
		try (Stream<Path> files = Files.list(MIXINS)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
				out.put(file.getFileName().toString().replace(".java", ""), Files.readString(file, StandardCharsets.UTF_8));
			}
		}
		return out;
	}

	/** The text of each injector annotation, from its {@code @} to the handler that follows it (all version branches of it). */
	static List<String> annotations(String source) {
		List<String> out = new ArrayList<>();
		Matcher m = INJECTOR.matcher(source);
		int previousEnd = 0;
		while (m.find()) {
			int handler = source.indexOf("skylyrics$", m.start());
			if (handler < 0) {
				handler = source.length();
			}
			if (m.start() < previousEnd) {
				continue; // another branch of the same handler: already inside the text taken for the first
			}
			out.add(source.substring(m.start(), handler));
			previousEnd = handler;
		}
		return out;
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
			n++;
		}
		return n;
	}

	@Test
	void everyMixinIsClassifiedAsOptionalRequiredOrAnAccessor() throws IOException {
		List<String> known = new ArrayList<>(OPTIONAL);
		known.addAll(REQUIRED);
		known.addAll(ACCESSORS);
		assertEquals(known.stream().sorted().toList(), sources().keySet().stream().sorted().toList(),
				"a mixin was added or removed: decide here whether it is optional (require = 0) or one of the required font hooks");
	}

	@Test
	void noRedirectOrOverwrite() throws IOException {
		List<String> found = new ArrayList<>();
		for (Map.Entry<String, String> file : sources().entrySet()) {
			String text = file.getValue();
			if (Pattern.compile("@(Redirect|Overwrite)\\b").matcher(text).find()) {
				found.add(file.getKey());
			}
		}
		assertEquals(List.of(), found, "@Redirect/@Overwrite conflict with any other mod doing the same: use @WrapOperation or an @Inject");
	}

	@Test
	void cancellingIsLimitedToTheListedHooks() throws IOException {
		Map<String, Integer> found = new TreeMap<>();
		for (Map.Entry<String, String> file : sources().entrySet()) {
			int n = count(file.getValue(), "cancellable = true");
			if (n > 0) {
				found.put(file.getKey(), n);
			}
		}
		assertEquals(new TreeMap<>(CANCELLABLE), found, "a hook that cancels the game's method also hides it from other mods' hooks");
	}

	@Test
	void everyHookOfAnOptionalFeatureMayBeMissed() throws IOException {
		Map<String, String> sources = sources();
		int hooks = 0;
		List<String> strict = new ArrayList<>();
		for (String name : OPTIONAL) {
			for (String annotation : annotations(sources.get(name))) {
				hooks++;
				// one require = 0 for each version branch of the annotation (each branch has its own @Xxx( start or its own target)
				int branches = Math.max(count(annotation, "@At(\"HEAD\")"), Math.max(count(annotation, "target ="), 1));
				if (count(annotation, "require = 0") < branches) {
					strict.add(name + ": " + annotation.strip().replaceAll("\\s+", " ").substring(0, Math.min(80, annotation.strip().length())));
				}
			}
		}
		assertTrue(hooks >= 8, "found only " + hooks + " hooks; the scan is not reading the mixins");
		assertEquals(List.of(), strict, "optional hooks without require = 0 (a changed target would crash the start)");
	}

	@Test
	void theFontHooksStayRequiredSoTheyNeverApplyHalf() throws IOException {
		Map<String, String> sources = sources();
		for (String name : REQUIRED) {
			assertTrue(!sources.get(name).contains("require = 0"),
					name + " is one of the font hooks that only work together: leave it required (see this test's note)");
		}
	}
}
