package dev.beli.skylyrics.dev;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import com.sun.jna.NativeLibrary;

import dev.beli.skylyrics.gui.ControllerNav;
import dev.beli.skylyrics.gui.LibraryScreen;
import dev.beli.skylyrics.gui.SkyLyricsScreen;

/**
 * A made-up gamepad for the test game, for checking SkyLyrics with Controlify (the {@code pad} commands). SDL, which
 * Controlify reads controllers through, can make a virtual gamepad: Controlify finds it, reads it and acts on its
 * buttons exactly as with one on a USB cable. Only the hardware is made up. Everything of Controlify's is reached by
 * name at run time, so the mod doesn't build against it.
 * <p>
 * Two lines of Controlify are known, with different names: 4.x (Minecraft 26.4) and 3.x (the long-term line, for
 * 1.21.11). Which one is installed is looked up once.
 */
public final class DevPad {
	/** SDL's gamepad buttons in its own order (a button's place here is its number), then Controlify's name for each. */
	private static final String[][] BUTTONS = {
			{"a", "SOUTH_BUTTON"}, {"b", "EAST_BUTTON"}, {"x", "WEST_BUTTON"}, {"y", "NORTH_BUTTON"},
			{"back", "BACK_BUTTON"}, {"guide", "GUIDE_BUTTON"}, {"start", "START_BUTTON"},
			{"ls", "LEFT_STICK_BUTTON"}, {"rs", "RIGHT_STICK_BUTTON"},
			{"lb", "LEFT_SHOULDER_BUTTON"}, {"rb", "RIGHT_SHOULDER_BUTTON"},
			{"up", "DPAD_UP_BUTTON"}, {"down", "DPAD_DOWN_BUTTON"}, {"left", "DPAD_LEFT_BUTTON"}, {"right", "DPAD_RIGHT_BUTTON"}};

	/** A line of Controlify: its main class, where its button names are, and when it reads the controller. */
	enum Line {
		V4("4.x", "dev.isxander.controlify.impl.Controlify",
				"dev.isxander.controlify.impl.input.mapping.GamepadInputs", false),
		/** Reads once a game tick, not once a frame. */
		V3("3.x", "dev.isxander.controlify.Controlify",
				"dev.isxander.controlify.controller.input.GamepadInputs", true);

		final String label;
		final String main;
		final String inputs;
		final boolean readsOnTicks;

		Line(String label, String main, String inputs, boolean readsOnTicks) {
			this.label = label;
			this.main = main;
			this.inputs = inputs;
			this.readsOnTicks = readsOnTicks;
		}

		/** The line whose main class there is, 4.x first. Throws ClassNotFoundException with neither. */
		static Line find(Predicate<String> exists) throws ClassNotFoundException {
			for (Line line : values()) {
				if (exists.test(line.main)) {
					return line;
				}
			}
			throw new ClassNotFoundException("no known Controlify (" + V4.main + " or " + V3.main + ")");
		}
	}

	/** The opened virtual gamepad, through whichever SDL binding Controlify has. */
	private interface Virtual {
		void button(int button, boolean down);

		void axis(int axis, short value);
	}

	/**
	 * After a button or the stick is let go, nothing else is done for this many rendered frames and this long, so the
	 * screen has taken it in before it is logged and the next one starts. A stick push is also held at least that many.
	 */
	private static final int HOLD_FRAMES = 4;
	private static final long HOLD_NANOS = 150_000_000L;

	/**
	 * The log line of a press: the open screen and what has the focus there. SkyLyrics' settings and library keep their
	 * own focus, which Minecraft's focused widget says nothing about, so they are asked themselves.
	 */
	public static String line(String what, @Nullable Screen screen, String state) {
		String on;
		if (screen instanceof SkyLyricsScreen settings) {
			on = settings.testState();
		} else if (screen instanceof LibraryScreen library) {
			on = library.testState();
		} else {
			String focus = "";
			if (screen != null && screen.getFocused() instanceof AbstractWidget widget) {
				//? if >=26.4 {
				/*focus = widget.getMessage().getString(Integer.MAX_VALUE);
				*///?} else {
				focus = widget.getMessage().getString();
				//?}
			}
			on = "focus='" + focus + "'";
		}
		return "pad " + what + "; screen=" + screenName(screen) + " " + on + " " + state;
	}

	/**
	 * The open screen's name for the log. A real install of Minecraft before 26.1 has Minecraft's own classes under
	 * made-up names (the title screen is "class_442"), so the screens a script checks for are named by what they are.
	 */
	static String screenName(@Nullable Screen screen) {
		if (screen == null) {
			return "none";
		}
		if (screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
			return "TitleScreen";
		}
		return screen.getClass().getSimpleName();
	}

	/** The button's SDL number. Throws IllegalArgumentException for a name there is none for. */
	static int button(String name) {
		String wanted = name.strip().toLowerCase(Locale.ROOT);
		for (int i = 0; i < BUTTONS.length; i++) {
			if (BUTTONS[i][0].equals(wanted)) {
				return i;
			}
		}
		throw new IllegalArgumentException("unknown pad button " + name);
	}

	/**
	 * One thing the pad does: {@code set} puts it down (true) and lets go (false), at least {@code holdFrames} rendered
	 * frames and {@code holdNanos} apart.
	 */
	record Step(String name, int holdFrames, long holdNanos, Consumer<Boolean> set) {
		/**
		 * A button press: let go at the very next rendered frame, however long that one took. Controlify reads the pad
		 * once in every frame, so it sees the button down exactly once. Held longer, a D-pad direction repeats (after
		 * 500 ms, then every 150 ms), and a test game at 2 frames a second moved two rows for one press.
		 */
		static Step tap(String name, Consumer<Boolean> set) {
			return new Step(name, 1, 0, set);
		}

		/** A push held for a time, like the stick's. */
		static Step push(String name, long nanos, Consumer<Boolean> set) {
			return new Step(name, HOLD_FRAMES, nanos, set);
		}
	}

	/**
	 * When to do the queued steps, one after another, a frame at a time (or a game tick at a time, for a Controlify that
	 * reads the pad in ticks): down, then up once it has been held for its frames and time. {@code done} is told each step once it has then been let go for a few frames and a moment.
	 */
	static final class Presses {
		private final ArrayDeque<Step> waiting = new ArrayDeque<>();
		private Step current;
		private boolean down;
		private int frames;
		private long since;

		void add(Step step) {
			waiting.add(step);
		}

		void frame(long now, Consumer<String> done) {
			if (current == null) {
				if (!waiting.isEmpty()) {
					current = waiting.poll();
					down = true;
					frames = 0;
					since = now;
					current.set().accept(true);
				}
				return;
			}
			frames++;
			if (frames < (down ? current.holdFrames() : HOLD_FRAMES)
					|| now - since < (down ? current.holdNanos() : HOLD_NANOS)) {
				return;
			}
			if (down) {
				down = false;
				frames = 0;
				since = now;
				current.set().accept(false);
			} else {
				String name = current.name();
				current = null;
				done.accept(name);
			}
		}
	}

	/** "<x> <y> <ms>" of {@code pad stick}: how far the left stick is pushed (-1 to 1, right and down are above 0) and how long. */
	record Stick(float x, float y, int ms) {
		static Stick parse(String x, String y, String ms) {
			Stick stick = new Stick(Float.parseFloat(x), Float.parseFloat(y), Integer.parseInt(ms));
			if (!(Math.abs(stick.x) <= 1 && Math.abs(stick.y) <= 1) || stick.ms < 1 || stick.ms > 10_000) {
				throw new IllegalArgumentException("pad stick needs x and y from -1 to 1 and 1 to 10000 ms");
			}
			return stick;
		}
	}

	private final Consumer<String> log;
	private final Presses presses = new Presses();
	/** The opened virtual gamepad; null until {@code pad connect} worked. */
	private Virtual pad;
	/** The installed Controlify's line; null until it was looked up. */
	private Line line;
	/** How often SkyLyrics' screens had been asked to move the focus when the last button went down. */
	private int movesBefore;

	DevPad(Consumer<String> log) {
		this.log = log;
	}

	/** Plugs the virtual gamepad in. Controlify must be installed and have started. */
	void connect() {
		if (pad != null) {
			log.accept("pad connect ignored, it is connected");
			return;
		}
		try {
			Object controlify = controlify();
			log.accept("pad uses Controlify " + line.label);
			// The test game's window may not count as focused, and Controlify then drops what a controller does
			Object settings = call(call(call(controlify, "config"), "getSettings"), "globalSettings");
			field(settings, "outOfFocusInput").setBoolean(settings, true);
			Virtual opened;
			String id;
			if (line == Line.V3) {
				Object manager = ((Optional<?>) call(controlify, "getControllerManager")).orElseThrow();
				if (!manager.getClass().getSimpleName().equals("SDLControllerManager")) {
					throw new IllegalStateException("Controlify runs without SDL (" + manager.getClass().getSimpleName() + ")");
				}
				// The name Controlify loaded it by, so this is the same library with the same pads
				Sdl3Pad sdl3 = Sdl3Pad.attach(NativeLibrary.getInstance("SDL3"), BUTTONS.length);
				id = Integer.toString(sdl3.id);
				opened = new Virtual() {
					@Override
					public void button(int button, boolean down) {
						sdl3.button(button, down);
					}

					@Override
					public void axis(int axis, short value) {
						sdl3.axis(axis, value);
					}
				};
			} else {
				Object coordinator = ((Optional<?>) call(controlify, "getControllerCoordinator")).orElseThrow();
				Object backend = call(coordinator, "backend");
				Object sdl = field(backend, "sdl").get(backend);
				Class<?> sdlType = Class.forName("dev.isxander.sdl.Sdl");
				Object joysticks = sdlType.getMethod("joystick").invoke(sdl);
				Object attached = method("SDL_AttachVirtualJoystick").invoke(joysticks, description());
				id = String.valueOf(attached);
				Object handle = method("SDL_OpenJoystick").invoke(joysticks, attached);
				Method setButton = method("SDL_SetJoystickVirtualButton");
				Method setAxis = method("SDL_SetJoystickVirtualAxis");
				opened = new Virtual() {
					@Override
					public void button(int button, boolean down) {
						invoke(setButton, joysticks, handle, button, down);
					}

					@Override
					public void axis(int axis, short value) {
						invoke(setAxis, joysticks, handle, axis, value);
					}
				};
			}
			// SDL reads a trigger's whole axis range, so a trigger nobody touches sits at the bottom of it, not in the middle
			opened.axis(4, Short.MIN_VALUE);
			opened.axis(5, Short.MIN_VALUE);
			pad = opened;
			log.accept("pad connected (SDL virtual gamepad " + id + ")");
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			log.accept("pad connect could not run: " + e + (e.getCause() == null ? "" : " / " + e.getCause()));
		}
	}

	private static Object description() throws ReflectiveOperationException {
		Class<?> type = Class.forName("dev.isxander.sdl.SdlVirtualJoystickDesc");
		Constructor<?> constructor = type.getConstructors()[0];
		Class<?>[] wanted = constructor.getParameterTypes();
		Object[] values = new Object[wanted.length];
		// type (gamepad), vendor and product (an Xbox 360 pad's), axes, buttons, balls, hats, button mask, axis mask, name
		Object[] first = {1, 0x045E, 0x028E, 6, BUTTONS.length, 0, 0, (1 << BUTTONS.length) - 1, 0x3F, "SkyLyrics test pad"};
		System.arraycopy(first, 0, values, 0, first.length);
		for (int i = first.length; i < wanted.length; i++) {
			values[i] = wanted[i].isArray() ? Array.newInstance(wanted[i].getComponentType(), 0) : null;
		}
		return constructor.newInstance(values);
	}

	/** Queues one press of the button: down for one frame, then up. */
	void press(String name) {
		int button = button(name);
		if (pad == null) {
			log.accept("pad press ignored, no pad is connected");
			return;
		}
		presses.add(Step.tap("pressed " + BUTTONS[button][0], down -> {
			if (down) {
				movesBefore = ControllerNav.moves();
			}
			pad.button(button, down);
		}));
	}

	/** Queues a push of the left stick, which moves Controlify's pointer when that is on. */
	void stick(String x, String y, String ms) {
		Stick stick = Stick.parse(x, y, ms);
		if (pad == null) {
			log.accept("pad stick ignored, no pad is connected");
			return;
		}
		presses.add(Step.push("stick " + x + " " + y + " for " + ms + " ms", stick.ms() * 1_000_000L, down -> {
			pad.axis(0, (short) (down ? stick.x() * Short.MAX_VALUE : 0));
			pad.axis(1, (short) (down ? stick.y() * Short.MAX_VALUE : 0));
		}));
	}

	private void invoke(Method method, Object joysticks, Object handle, int index, Object value) {
		try {
			method.invoke(joysticks, handle, index, value);
		} catch (ReflectiveOperationException e) {
			log.accept("pad could not be set: " + e);
		}
	}

	/** Called once a rendered frame: moves the presses on for a Controlify that reads the pad every frame. */
	void frame(Consumer<String> done) {
		if (pad != null && !line.readsOnTicks) {
			presses.frame(System.nanoTime(), done);
		}
	}

	/**
	 * Called at the end of every game tick: moves the presses on for a Controlify that reads the pad at the start of
	 * each tick, so a button is down for exactly one reading however many ticks a slow frame catches up on.
	 */
	void tick(Consumer<String> done) {
		if (pad != null && line.readsOnTicks) {
			presses.frame(System.nanoTime(), done);
		}
	}

	/**
	 * Puts a button on one of Controlify's actions, as its controls screen does (not saved): how a controller player gives
	 * "Open SkyLyrics settings" a button. {@code action} is part of the action's id.
	 */
	void bind(String action, String name) {
		int button = button(name);
		try {
			Object controller = ((Optional<?>) call(controlify(), "getCurrentController")).orElse(null);
			if (controller == null) {
				log.accept("pad bind ignored, Controlify has no current controller (press a button first)");
				return;
			}
			boolean old = line == Line.V3;
			Collection<?> actions = old
					? (Collection<?>) call(((Optional<?>) call(controller, "input")).orElseThrow(), "getAllBindings")
					: (Collection<?>) call(call(controller, "input"), "getAllActions");
			List<String> ids = new ArrayList<>();
			for (Object found : actions) {
				String id = String.valueOf(call(old ? found : call(found, "spec"), "id"));
				ids.add(id);
				if (!id.contains(action)) {
					continue;
				}
				Field named = Class.forName(line.inputs).getField(BUTTONS[button][1]);
				if (old) {
					bindOld(found, named.getType(), named.get(null));
				} else {
					bindNew(found, named.getType(), named.get(null));
				}
				log.accept("pad bound " + id + " to " + name);
				return;
			}
			ids.removeIf(id -> !id.contains("skylyrics"));
			log.accept("pad bind could not find an action with " + action + "; SkyLyrics' actions are " + ids);
		} catch (ReflectiveOperationException | RuntimeException e) {
			log.accept("pad bind could not run: " + e);
		}
	}

	/** Controlify 4: an action takes a list of bindings, each a logical input. */
	private static void bindNew(Object action, Class<?> identifier, Object input) throws ReflectiveOperationException {
		Object single = Class.forName("dev.isxander.controlify.api.input.LogicalInput$Single")
				.getConstructor(identifier).newInstance(input);
		Class<?> logical = Class.forName("dev.isxander.controlify.api.input.LogicalInput");
		Object binding = Class.forName("dev.isxander.controlify.api.action.ActionBinding")
				.getMethod("of", logical).invoke(null, single);
		action.getClass().getMethod("setBindings", List.class).invoke(action, List.of(binding));
	}

	/** Controlify 3: a binding takes one input. */
	private static void bindOld(Object binding, Class<?> identifier, Object input) throws ReflectiveOperationException {
		Object button = Class.forName("dev.isxander.controlify.bindings.input.ButtonInput")
				.getConstructor(identifier).newInstance(input);
		Class.forName("dev.isxander.controlify.api.bind.InputBinding")
				.getMethod("setBoundInput", Class.forName("dev.isxander.controlify.bindings.input.Input"))
				.invoke(binding, button);
	}

	/**
	 * Controlify's input mode, whether its pointer (the "virtual mouse") is on, and how many times SkyLyrics' screens
	 * were told to move their focus since the last button went down, for the log.
	 */
	String state() {
		try {
			Object controlify = controlify();
			Object mode = call(controlify, "currentInputMode");
			boolean on;
			if (line == Line.V3) {
				on = (Boolean) call(call(controlify, "virtualMouseHandler"), "isVirtualMouseEnabled");
			} else {
				Optional<?> mouse = (Optional<?>) Class.forName("dev.isxander.controlify.impl.screenop.ScreenRuntime")
						.getMethod("virtualMouse").invoke(null);
				on = mouse.isPresent() && (Boolean) call(mouse.get(), "isEnabled");
			}
			return "mode=" + mode + " pointer=" + (on ? "on" : "off") + " moves=" + (ControllerNav.moves() - movesBefore);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return "mode=? (" + e.getClass().getSimpleName() + ")";
		}
	}

	private Method method(String name) throws ReflectiveOperationException {
		for (Method method : Class.forName("dev.isxander.sdl.SdlJoystick").getMethods()) {
			if (method.getName().equals(name)) {
				return method;
			}
		}
		throw new NoSuchMethodException(name);
	}

	/** Controlify's main object; the first call also settles which line it is. */
	private Object controlify() throws ReflectiveOperationException {
		if (line == null) {
			line = Line.find(DevPad::exists);
		}
		return Class.forName(line.main).getMethod("instance").invoke(null);
	}

	private static boolean exists(String type) {
		try {
			Class.forName(type, false, DevPad.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	/** Calls a public method with no parameters, the first of that name. */
	private static Object call(Object target, String name) throws ReflectiveOperationException {
		for (Method method : target.getClass().getMethods()) {
			if (method.getName().equals(name) && method.getParameterCount() == 0 && !method.isBridge()) {
				method.setAccessible(true);
				return method.invoke(target);
			}
		}
		throw new NoSuchMethodException(target.getClass().getName() + "." + name);
	}

	private static Field field(Object target, String name) throws ReflectiveOperationException {
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
