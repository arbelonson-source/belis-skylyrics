package dev.beli.skylyrics.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Every hook into the game, checked against this version's own game classes: the method each one goes into, the call or
 * the number it waits for there, the fields it reads, and that its handler takes what that method passes. Mixin only
 * finds out as the game starts. A hook marked {@code require = 0} (the crosshair, the F3 text, 1.21.1's HUD layers) is
 * then left out without a word when it doesn't match, and the feature quietly stops working; a required one ends the game.
 * Each version's test run checks the hooks as that version's build compiled them, so every {@code //? if} branch is checked
 * against the game it is for.
 */
class MixinTargetsTest {
	private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
	private static final String MODIFY_ARG = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
	private static final String MODIFY_CONSTANT = "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;";
	private static final String WRAP_OPERATION = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
	private static final String WRAP_METHOD = "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;";
	private static final String MODIFY_EXPRESSION = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";
	private static final String MODIFY_RETURN = "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;";
	private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
	private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
	private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
	/** Kinds of hook this check knows; a mixin using another kind fails the test until the check learns it. */
	private static final Set<String> HOOKS = Set.of(INJECT, MODIFY_ARG, MODIFY_CONSTANT, WRAP_OPERATION, WRAP_METHOD, MODIFY_EXPRESSION, MODIFY_RETURN);
	private static final Set<String> AT_ONLY_NEEDS_THE_METHOD = Set.of("HEAD", "TAIL", "RETURN", "CTOR_HEAD");

	// ---- Reading classes ----------------------------------------------------------------------------------------

	private static ClassNode read(String internalName) throws IOException {
		try (InputStream in = MixinTargetsTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
			if (in == null) {
				return null;
			}
			ClassNode node = new ClassNode();
			new ClassReader(in.readAllBytes()).accept(node, 0);
			return node;
		}
	}

	/** The mixin config as the build wrote it, from the test classpath. */
	private static JsonObject config() throws IOException {
		try (InputStream in = MixinTargetsTest.class.getResourceAsStream("/skylyrics.client.mixins.json")) {
			assertTrue(in != null, "skylyrics.client.mixins.json is not on the test classpath");
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static List<AnnotationNode> annotations(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
		List<AnnotationNode> all = new ArrayList<>();
		if (visible != null) {
			all.addAll(visible);
		}
		if (invisible != null) {
			all.addAll(invisible);
		}
		return all;
	}

	private static AnnotationNode find(List<AnnotationNode> all, String desc) {
		return all.stream().filter(a -> a.desc.equals(desc)).findFirst().orElse(null);
	}

	private static Object value(AnnotationNode a, String name) {
		if (a.values != null) {
			for (int i = 0; i < a.values.size(); i += 2) {
				if (a.values.get(i).equals(name)) {
					return a.values.get(i + 1);
				}
			}
		}
		return null;
	}

	/** An annotation value that may be written as one value or as an array of them. */
	@SuppressWarnings("unchecked")
	private static <T> List<T> list(AnnotationNode a, String name) {
		Object v = value(a, name);
		return v == null ? List.of() : v instanceof List<?> l ? (List<T>) l : List.of((T) v);
	}

	/** The game classes a mixin goes into, by internal name ("net/minecraft/client/gui/Gui"). */
	private static List<String> targets(ClassNode mixin) {
		AnnotationNode m = find(annotations(mixin.visibleAnnotations, mixin.invisibleAnnotations), MIXIN);
		assertTrue(m != null, mixin.name + " has no @Mixin");
		List<String> out = new ArrayList<>();
		for (Object t : list(m, "value")) {
			out.add(((Type) t).getInternalName());
		}
		for (Object t : list(m, "targets")) {
			out.add(((String) t).replace('.', '/'));
		}
		return out;
	}

	// ---- Matching -----------------------------------------------------------------------------------------------

	/** The target's methods a selector names: "render", "render(Lnet/...;)V", "<init>" or "*". */
	private static List<MethodNode> methods(ClassNode target, String selector) {
		int paren = selector.indexOf('(');
		String name = paren < 0 ? selector : selector.substring(0, paren);
		String desc = paren < 0 ? null : selector.substring(paren);
		return target.methods.stream()
				.filter(m -> name.equals("*") ? !m.name.equals("<clinit>") : m.name.equals(name))
				.filter(m -> desc == null || m.desc.equals(desc))
				.toList();
	}

	/** A call target as Mixin writes it, "Lowner;name(args)ret", split into owner, name and descriptor. */
	private record Call(String owner, String name, String desc) {
		static Call of(String target) {
			int semi = target.indexOf(';');
			int paren = target.indexOf('(', semi);
			return new Call(target.substring(1, semi), target.substring(semi + 1, paren), target.substring(paren));
		}

		boolean matches(AbstractInsnNode insn) {
			return insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc);
		}
	}

	private static long calls(MethodNode m, Call call) {
		return m.instructions == null ? 0 : Arrays.stream(m.instructions.toArray()).filter(call::matches).count();
	}

	private static long constants(MethodNode m, AnnotationNode constant) {
		Object intValue = value(constant, "intValue");
		Object floatValue = value(constant, "floatValue");
		if (m.instructions == null) {
			return 0;
		}
		return Arrays.stream(m.instructions.toArray()).filter(insn -> {
			if (insn instanceof LdcInsnNode ldc) {
				return ldc.cst.equals(intValue) || ldc.cst.equals(floatValue);
			}
			return intValue != null && insn instanceof IntInsnNode push && push.getOpcode() != org.objectweb.asm.Opcodes.NEWARRAY
					&& push.operand == (Integer) intValue;
		}).count();
	}

	/** Whether {@code have} starts with every type in {@code want}, in order. */
	private static boolean startsWith(Type[] have, List<Type> want) {
		if (have.length < want.size()) {
			return false;
		}
		for (int i = 0; i < want.size(); i++) {
			if (!have[i].equals(want.get(i))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * What is wrong with one hook ({@code hook} on handler {@code handler}) in {@code target}, or null when it matches. Every
	 * hook must match, also an optional one: it is optional for another mod changing the same code, not for the game.
	 */
	private static String problem(ClassNode target, MethodNode handler, AnnotationNode hook) {
		List<String> selectors = list(hook, "method");
		if (selectors.isEmpty()) {
			return "names no method";
		}
		List<MethodNode> methods = new ArrayList<>();
		for (String selector : selectors) {
			List<MethodNode> found = methods(target, selector);
			if (found.isEmpty()) {
				return "no method " + selector + " in " + target.name;
			}
			methods.addAll(found);
		}
		Type[] handlerArgs = Type.getArgumentTypes(handler.desc);
		switch (hook.desc) {
			case INJECT -> {
				for (AnnotationNode at : list(hook, "at").stream().map(AnnotationNode.class::cast).toList()) {
					String where = at(methods, at);
					if (where != null) {
						return where;
					}
				}
				// The handler takes the method's arguments then its CallbackInfo, or the CallbackInfo alone
				for (MethodNode m : methods) {
					Type[] args = Type.getArgumentTypes(m.desc);
					boolean whole = startsWith(handlerArgs, List.of(args)) && handlerArgs.length > args.length && isCallbackInfo(handlerArgs[args.length]);
					boolean bare = handlerArgs.length >= 1 && isCallbackInfo(handlerArgs[0]);
					if (!whole && !bare) {
						return "handler " + handler.desc + " does not take " + m.name + m.desc + "'s arguments and a CallbackInfo";
					}
				}
				return null;
			}
			case WRAP_METHOD -> {
				for (MethodNode m : methods) {
					List<Type> want = new ArrayList<>(List.of(Type.getArgumentTypes(m.desc)));
					want.add(Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation"));
					if (!startsWith(handlerArgs, want) || !Type.getReturnType(handler.desc).equals(Type.getReturnType(m.desc))) {
						return "handler " + handler.desc + " does not wrap " + m.name + m.desc;
					}
				}
				return null;
			}
			case MODIFY_RETURN -> {
				for (AnnotationNode at : list(hook, "at").stream().map(AnnotationNode.class::cast).toList()) {
					String where = at(methods, at);
					if (where != null) {
						return where;
					}
				}
				// The handler takes the method's answer first and gives one of the same type back
				for (MethodNode m : methods) {
					Type returned = Type.getReturnType(m.desc);
					if (handlerArgs.length < 1 || !handlerArgs[0].equals(returned) || !Type.getReturnType(handler.desc).equals(returned)) {
						return "handler " + handler.desc + " does not take and give back what " + m.name + m.desc + " returns";
					}
				}
				return null;
			}
			case MODIFY_CONSTANT -> {
				List<AnnotationNode> wanted = list(hook, "constant");
				for (AnnotationNode constant : wanted) {
					if (methods.stream().mapToLong(m -> constants(m, constant)).sum() == 0) {
						return "no constant " + constant.values + " in " + selectors;
					}
				}
				return wanted.isEmpty() ? "names no constant" : null;
			}
			case MODIFY_ARG, WRAP_OPERATION, MODIFY_EXPRESSION -> {
				for (AnnotationNode at : list(hook, "at").stream().map(AnnotationNode.class::cast).toList()) {
					String where = at(methods, at);
					if (where != null) {
						return where;
					}
					Object target0 = value(at, "target");
					if (target0 == null) {
						continue;
					}
					Call call = Call.of((String) target0);
					Type[] callArgs = Type.getArgumentTypes(call.desc());
					Type returned = Type.getReturnType(call.desc());
					if (hook.desc.equals(MODIFY_ARG)) {
						Object index = value(hook, "index");
						Type arg = callArgs[index == null ? 0 : (Integer) index];
						if (!arg.equals(Type.getReturnType(handler.desc)) || handlerArgs.length < 1 || !handlerArgs[0].equals(arg)) {
							return "handler " + handler.desc + " does not change argument " + index + " of " + call;
						}
					} else if (hook.desc.equals(MODIFY_EXPRESSION)) {
						if (handlerArgs.length < 1 || !handlerArgs[0].equals(returned) || !Type.getReturnType(handler.desc).equals(returned)) {
							return "handler " + handler.desc + " does not take and give back what " + call + " returns";
						}
					} else {
						// The call's object (unless it is static), its arguments, then the Operation that makes the call
						List<Type> want = new ArrayList<>();
						boolean isStatic = methods.stream().flatMap(m -> Arrays.stream(m.instructions.toArray()))
								.filter(call::matches).anyMatch(insn -> insn.getOpcode() == org.objectweb.asm.Opcodes.INVOKESTATIC);
						if (!isStatic) {
							want.add(Type.getObjectType(call.owner()));
						}
						want.addAll(List.of(callArgs));
						want.add(Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation"));
						if (!startsWith(handlerArgs, want) || !Type.getReturnType(handler.desc).equals(returned)) {
							return "handler " + handler.desc + " does not wrap " + call;
						}
					}
				}
				return null;
			}
			default -> {
				return "a kind of hook this test doesn't check yet: " + hook.desc;
			}
		}
	}

	/** Any annotation that places a handler into the game's code, whether or not this test knows how to check it. */
	private static boolean isInjector(String desc) {
		return desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") && !desc.equals("Lorg/spongepowered/asm/mixin/injection/At;")
				&& !desc.equals("Lorg/spongepowered/asm/mixin/injection/Constant;")
				|| desc.startsWith("Lcom/llamalad7/mixinextras/injector/");
	}

	private static boolean isCallbackInfo(Type t) {
		return t.getInternalName().startsWith("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
	}

	/** What is wrong with one injection point in the methods it goes into, or null when it is there. */
	private static String at(List<MethodNode> methods, AnnotationNode at) {
		String kind = (String) value(at, "value");
		if (AT_ONLY_NEEDS_THE_METHOD.contains(kind)) {
			return null;
		}
		if (!"INVOKE".equals(kind)) {
			return "an injection point this test doesn't check yet: " + kind;
		}
		Call call = Call.of((String) value(at, "target"));
		Object ordinal = value(at, "ordinal");
		for (MethodNode m : methods) {
			long found = calls(m, call);
			if (found == 0) {
				return m.name + " never calls " + call.owner() + "." + call.name() + call.desc();
			}
			if (ordinal != null && (Integer) ordinal >= found) {
				return m.name + " calls " + call.name() + " " + found + " times, the hook wants call number " + ordinal;
			}
		}
		return null;
	}

	// ---- The tests ----------------------------------------------------------------------------------------------

	private static List<String> listed() throws IOException {
		JsonObject config = config();
		String pkg = config.get("package").getAsString().replace('.', '/');
		List<String> out = new ArrayList<>();
		for (String side : List.of("mixins", "client")) {
			if (config.has(side)) {
				for (JsonElement e : config.getAsJsonArray(side)) {
					out.add(pkg + "/" + e.getAsString().replace('.', '/'));
				}
			}
		}
		return out;
	}

	@Test
	void everyHookFindsItsPlaceInThisVersionsGame() throws IOException {
		List<String> problems = new ArrayList<>();
		int hooks = 0, fields = 0;
		for (String name : listed()) {
			ClassNode mixin = read(name);
			if (mixin == null) {
				problems.add(name + " is in the mixin config but wasn't built");
				continue;
			}
			String simple = name.substring(name.lastIndexOf('/') + 1);
			if (!SkyLyricsMixinPlugin.existsOnThisVersion(simple)) {
				// the plugin leaves it out on this version because its target class is not there: when it comes back, the
				// plugin must stop leaving the mixin out (or the feature is lost without a word)
				for (String targetName : targets(mixin)) {
					if (read(targetName) != null) {
						problems.add(simple + ": the plugin skips it on this version but " + targetName + " exists here");
					}
				}
				continue;
			}
			for (String targetName : targets(mixin)) {
				ClassNode target = read(targetName);
				if (target == null) {
					problems.add(simple + ": no class " + targetName + " in this version's game");
					continue;
				}
				for (MethodNode handler : mixin.methods) {
					List<AnnotationNode> all = annotations(handler.visibleAnnotations, handler.invisibleAnnotations);
					for (AnnotationNode a : all) {
						if (HOOKS.contains(a.desc)) {
							hooks++;
							String problem = problem(target, handler, a);
							if (problem != null) {
								problems.add(simple + "." + handler.name + ": " + problem);
							}
						} else if (isInjector(a.desc)) {
							problems.add(simple + "." + handler.name + ": " + a.desc + " is a kind of hook this test doesn't check, so a miss would go unseen");
						} else if (a.desc.equals(ACCESSOR)) {
							fields++;
							String field = (String) value(a, "value");
							Type type = Type.getReturnType(handler.desc);
							if (target.fields.stream().noneMatch(f -> f.name.equals(field))) {
								problems.add(simple + "." + handler.name + ": no field " + field + " in " + targetName);
							} else if (type.getSort() != Type.OBJECT && target.fields.stream().noneMatch(f -> f.name.equals(field) && f.desc.equals(type.getDescriptor()))) {
								problems.add(simple + "." + handler.name + ": " + field + " is not a " + type.getClassName());
							}
						}
					}
				}
				for (FieldNode shadow : mixin.fields) {
					if (find(annotations(shadow.visibleAnnotations, shadow.invisibleAnnotations), SHADOW) != null) {
						fields++;
						if (target.fields.stream().noneMatch(f -> f.name.equals(shadow.name) && f.desc.equals(shadow.desc))) {
							problems.add(simple + "." + shadow.name + ": no field " + shadow.name + " " + shadow.desc + " in " + targetName);
						}
					}
				}
			}
		}
		assertEquals(List.of(), problems, "hooks that don't match this version's game (an optional one is then left out quietly, a required one ends the game)");
		assertTrue(hooks >= 10, "only " + hooks + " hooks checked");
		assertTrue(fields >= 5, "only " + fields + " fields checked");
	}

	@Test
	void everyMixinClassIsInTheConfig() throws IOException, URISyntaxException {
		URL here = MixinTargetsTest.class.getResource("/dev/beli/skylyrics/mixin/SkyLyricsMixinPlugin.class");
		assertTrue(here != null && here.getProtocol().equals("file"), "the mod's mixin classes are not a folder on the test classpath: " + here);
		Set<String> built = new TreeSet<>();
		try (Stream<Path> files = Files.list(Path.of(here.toURI()).getParent())) {
			for (Path f : (Iterable<Path>) files::iterator) {
				String file = f.getFileName().toString();
				if (!file.endsWith(".class") || file.contains("$")) {
					continue;
				}
				ClassNode node = read("dev/beli/skylyrics/mixin/" + file.substring(0, file.length() - ".class".length()));
				if (find(annotations(node.visibleAnnotations, node.invisibleAnnotations), MIXIN) != null) {
					built.add(node.name);
				}
			}
		}
		assertTrue(built.size() >= 10, "only " + built + " found");
		// A mixin left out of the config never runs, and nothing says so
		assertEquals(built, new TreeSet<>(listed()));
	}

	/** The check itself: a hook pointed at a method or call that isn't there is reported, not passed. */
	@Test
	void aHookThatMissesIsReported() throws IOException {
		ClassNode screen = read("net/minecraft/client/gui/screens/Screen");
		MethodNode handler = new MethodNode(0, "skylyrics$x", "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V", null, null);
		assertTrue(problem(screen, handler, inject("noSuchMethod", "HEAD", null)).startsWith("no method noSuchMethod"));
		assertEquals(null, problem(screen, handler, inject("removed", "HEAD", null)));
		assertTrue(problem(screen, handler, inject("removed", "INVOKE", "Lnet/minecraft/client/Minecraft;noSuchCall()V"))
				.contains("never calls"));
		MethodNode wrongArgs = new MethodNode(0, "skylyrics$y", "(ILorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V", null, null);
		assertTrue(problem(screen, wrongArgs, inject("removed", "HEAD", null)).contains("does not take"));
	}

	private static AnnotationNode inject(String method, String kind, String target) {
		AnnotationNode at = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
		at.visit("value", kind);
		if (target != null) {
			at.visit("target", target);
		}
		AnnotationNode inject = new AnnotationNode(INJECT);
		inject.values = new ArrayList<>(List.of("method", List.of(method), "at", List.of(at)));
		return inject;
	}
}
