package dev.beli.skylyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Builds and unit tests never apply our mixins, so an {@code @Accessor} whose type differs from the game's field (it
 * once returned {@code Object} for a field of another type: "No candidates were found matching nowPlayingToast:Ljava/lang/Object;")
 * only failed when the game started. This reads every mixin class listed in the mixins json and, for each
 * {@code @Accessor}, {@code @Invoker} and {@code @Shadow}, looks the member up in the real game class on the test classpath
 * (class bytes only, nothing is loaded or initialised) with the exact descriptor Mixin searches for, and the same name
 * Mixin infers when the annotation has none (getX / isX / setX, callX / invokeX).
 */
class MixinMemberTypesTest {
	private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
	private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
	private static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
	private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
	private static final Pattern INFLECT = Pattern.compile("^(get|set|is|invoke|call)(([A-Z])(.*?))(_\\$md.{6})?$");

	@Test
	void everyAccessorInvokerAndShadowMatchesTheGamesMember() throws IOException {
		List<String> problems = new ArrayList<>();
		int[] checked = new int[1];
		for (String mixin : mixinClasses()) {
			if (!dev.beli.skylyrics.mixin.SkyLyricsMixinPlugin.existsOnThisVersion(mixin.substring(mixin.lastIndexOf('/') + 1))) {
				continue; // the plugin leaves it out on this version: its target class is not there
			}
			problems.addAll(check(mixin, checked));
		}
		assertTrue(problems.isEmpty(), "These mixin members would fail when the game starts:\n" + String.join("\n", problems));
		// the check must really have looked at members (a broken scan would pass with nothing)
		assertTrue(checked[0] >= 9, "only " + checked[0] + " members were checked");
	}

	/** The checker itself: a getter typed differently from the field (the crash of 2026-12-02) must be reported. */
	@Test
	void aWronglyTypedAccessorIsReported() throws IOException {
		List<String> problems = check("dev/beli/skylyrics/MixinMemberTypesTest$BadAccessors", new int[1]);
		assertEquals(5, problems.size(), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("getWords") && p.contains("[J")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("setWordsInUse")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("noSuchField")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("callExpandTo")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("isEmpty")), problems.toString());
	}

	@Test
	void aRightlyTypedAccessorIsAccepted() throws IOException {
		List<String> problems = check("dev/beli/skylyrics/MixinMemberTypesTest$GoodAccessors", new int[1]);
		assertTrue(problems.isEmpty(), problems.toString());
	}

	@org.spongepowered.asm.mixin.Mixin(java.util.BitSet.class)
	interface BadAccessors {
		@org.spongepowered.asm.mixin.gen.Accessor("words")
		Object getWords(); // the field is long[]

		@org.spongepowered.asm.mixin.gen.Accessor
		void setWordsInUse(long value); // the field is int

		@org.spongepowered.asm.mixin.gen.Accessor("noSuchField")
		int getNoSuchField();

		@org.spongepowered.asm.mixin.gen.Invoker
		long callExpandTo(int wordIndex); // returns void

		@org.spongepowered.asm.mixin.gen.Invoker("isEmpty")
		int isEmpty(); // returns boolean
	}

	@org.spongepowered.asm.mixin.Mixin(java.util.BitSet.class)
	interface GoodAccessors {
		@org.spongepowered.asm.mixin.gen.Accessor("words")
		long[] getWords();

		@org.spongepowered.asm.mixin.gen.Accessor
		int getWordsInUse();

		@org.spongepowered.asm.mixin.gen.Accessor("wordsInUse")
		void setWordsInUse(int value);

		@org.spongepowered.asm.mixin.gen.Invoker("expandTo")
		void callExpandTo(int wordIndex);

		@org.spongepowered.asm.mixin.gen.Invoker("isEmpty")
		boolean callIsEmpty();
	}

	/** Internal names of the mixin classes in the mixins json (every side), read from the built resources. */
	private static List<String> mixinClasses() throws IOException {
		try (InputStream in = MixinMemberTypesTest.class.getClassLoader().getResourceAsStream("skylyrics.client.mixins.json")) {
			assertTrue(in != null, "skylyrics.client.mixins.json is not on the test classpath");
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
			JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
			String pkg = json.get("package").getAsString().replace('.', '/');
			Set<String> out = new LinkedHashSet<>();
			for (String side : List.of("mixins", "client", "server")) {
				JsonArray names = json.has(side) ? json.getAsJsonArray(side) : new JsonArray();
				for (JsonElement name : names) {
					out.add(pkg + "/" + name.getAsString().replace('.', '/'));
				}
			}
			assertFalse(out.isEmpty());
			return new ArrayList<>(out);
		}
	}

	private static ClassNode read(String internalName) throws IOException {
		try (InputStream in = ClassLoader.getSystemClassLoader().getResourceAsStream(internalName + ".class")) {
			if (in == null) {
				return null;
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node;
		}
	}

	private static AnnotationNode find(List<AnnotationNode> visible, List<AnnotationNode> invisible, String desc) {
		for (List<AnnotationNode> list : List.of(visible == null ? List.<AnnotationNode>of() : visible, invisible == null ? List.<AnnotationNode>of() : invisible)) {
			for (AnnotationNode a : list) {
				if (desc.equals(a.desc)) {
					return a;
				}
			}
		}
		return null;
	}

	private static Object value(AnnotationNode a, String key) {
		if (a.values != null) {
			for (int i = 0; i + 1 < a.values.size(); i += 2) {
				if (key.equals(a.values.get(i))) {
					return a.values.get(i + 1);
				}
			}
		}
		return null;
	}

	/** The targets of a mixin ({@code value} classes and {@code targets} names), as internal names. */
	private static List<String> targets(AnnotationNode mixin) {
		List<String> out = new ArrayList<>();
		if (value(mixin, "value") instanceof List<?> classes) {
			for (Object c : classes) {
				out.add(((Type) c).getInternalName());
			}
		}
		if (value(mixin, "targets") instanceof List<?> names) {
			for (Object n : names) {
				out.add(((String) n).replace('.', '/'));
			}
		}
		return out;
	}

	private static List<String> check(String mixinName, int[] checked) throws IOException {
		List<String> problems = new ArrayList<>();
		ClassNode mixin = read(mixinName);
		if (mixin == null) {
			problems.add(mixinName + ": the mixin class is not on the test classpath");
			return problems;
		}
		AnnotationNode mixinAnn = find(mixin.visibleAnnotations, mixin.invisibleAnnotations, MIXIN);
		if (mixinAnn == null) {
			problems.add(mixinName + ": no @Mixin");
			return problems;
		}
		for (String target : targets(mixinAnn)) {
			ClassNode game = read(target);
			if (game == null) {
				problems.add(mixinName + ": target class " + target + " does not exist");
				continue;
			}
			for (MethodNode m : mixin.methods) {
				AnnotationNode accessor = find(m.visibleAnnotations, m.invisibleAnnotations, ACCESSOR);
				AnnotationNode invoker = find(m.visibleAnnotations, m.invisibleAnnotations, INVOKER);
				AnnotationNode shadow = find(m.visibleAnnotations, m.invisibleAnnotations, SHADOW);
				if (accessor != null) {
					checked[0]++;
					checkAccessor(mixinName, target, game, m, accessor, problems);
				} else if (invoker != null) {
					checked[0]++;
					checkInvoker(mixinName, target, game, m, invoker, problems);
				} else if (shadow != null && value(shadow, "prefix") == null && value(shadow, "aliases") == null) {
					checked[0]++;
					boolean found = game.methods.stream().anyMatch(g -> g.name.equals(m.name) && g.desc.equals(m.desc)
							&& isStatic(g.access) == isStatic(m.access));
					if (!found) {
						problems.add(mixinName + ": @Shadow method " + m.name + m.desc + " is not in " + target);
					}
				}
			}
			for (FieldNode f : mixin.fields) {
				AnnotationNode shadow = find(f.visibleAnnotations, f.invisibleAnnotations, SHADOW);
				if (shadow != null && value(shadow, "prefix") == null && value(shadow, "aliases") == null) {
					checked[0]++;
					boolean found = game.fields.stream().anyMatch(g -> g.name.equals(f.name) && g.desc.equals(f.desc)
							&& isStatic(g.access) == isStatic(f.access));
					if (!found) {
						problems.add(mixinName + ": @Shadow field " + f.name + " " + f.desc + " is not in " + target + describeFields(game, f.name));
					}
				}
			}
		}
		return problems;
	}

	private static boolean isStatic(int access) {
		return (access & Opcodes.ACC_STATIC) != 0;
	}

	private static String describeFields(ClassNode game, String name) {
		StringBuilder sb = new StringBuilder();
		for (FieldNode g : game.fields) {
			if (g.name.equals(name)) {
				sb.append(" (the game's ").append(g.name).append(" is ").append(g.desc).append(isStatic(g.access) ? ", static" : "").append(")");
			}
		}
		return sb.toString();
	}

	private static void checkAccessor(String mixinName, String target, ClassNode game, MethodNode m, AnnotationNode ann,
			List<String> problems) {
		Type[] args = Type.getArgumentTypes(m.desc);
		Type ret = Type.getReturnType(m.desc);
		boolean getter = args.length == 0 && ret.getSort() != Type.VOID;
		boolean setter = args.length == 1 && ret.getSort() == Type.VOID;
		String where = mixinName + "." + m.name + m.desc;
		if (!getter && !setter) {
			problems.add(where + ": not a getter (no arguments, a result) or a setter (one argument, void)");
			return;
		}
		String wanted = getter ? ret.getDescriptor() : args[0].getDescriptor();
		String name = explicitName(ann);
		if (name == null) {
			name = inflect(m.name, getter ? List.of("get", "is") : List.of("set"));
			if (name == null) {
				problems.add(where + ": no field name in the annotation and none in the method name");
				return;
			}
		}
		FieldNode field = null;
		for (FieldNode g : game.fields) {
			if (g.name.equals(name)) {
				field = g;
			}
		}
		if (field == null) {
			problems.add(where + ": " + target + " has no field " + name);
		} else if (!field.desc.equals(wanted)) {
			problems.add(where + ": field " + name + " of " + target + " is " + field.desc + " but the accessor says " + wanted
					+ " (Mixin would find no candidate matching " + name + ":" + wanted + ")");
		} else if (isStatic(field.access) != isStatic(m.access)) {
			problems.add(where + ": field " + name + " of " + target + (isStatic(field.access) ? " is static" : " is not static")
					+ " but the accessor " + (isStatic(m.access) ? "is" : "is not"));
		}
	}

	private static void checkInvoker(String mixinName, String target, ClassNode game, MethodNode m, AnnotationNode ann,
			List<String> problems) {
		String where = mixinName + "." + m.name + m.desc;
		String name = explicitName(ann);
		if (name == null) {
			name = inflect(m.name, List.of("call", "invoke"));
			if (name == null) {
				problems.add(where + ": no method name in the annotation and none in the method name");
				return;
			}
		}
		MethodNode found = null;
		StringBuilder others = new StringBuilder();
		for (MethodNode g : game.methods) {
			if (g.name.equals(name)) {
				if (g.desc.equals(m.desc)) {
					found = g;
				} else {
					others.append(' ').append(g.name).append(g.desc);
				}
			}
		}
		if (found == null) {
			problems.add(where + ": " + target + " has no method " + name + m.desc + (others.length() > 0 ? " (it has" + others + ")" : ""));
		} else if (isStatic(found.access) != isStatic(m.access)) {
			problems.add(where + ": method " + name + " of " + target + (isStatic(found.access) ? " is static" : " is not static")
					+ " but the invoker " + (isStatic(m.access) ? "is" : "is not"));
		}
	}

	private static String explicitName(AnnotationNode ann) {
		Object v = value(ann, "value");
		return v instanceof String s && !s.isEmpty() ? s : null;
	}

	/** Mixin's own inference: drop our {@code skylyrics$} prefix, then the verb, then lower the first letter. */
	private static String inflect(String methodName, List<String> verbs) {
		String name = methodName.substring(methodName.lastIndexOf('$') + 1);
		Matcher m = INFLECT.matcher(name);
		if (!m.matches() || !verbs.contains(m.group(1))) {
			return null;
		}
		return Character.toLowerCase(m.group(3).charAt(0)) + m.group(4);
	}
}
