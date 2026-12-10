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

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.gui.ControllerNav;
import dev.beli.skylyrics.gui.LibraryScreen;
import dev.beli.skylyrics.gui.SkyLyricsScreen;

/**
 * A made-up gamepad for the test game, for checking SkyLyrics with Controlify (the {@code pad} commands). SDL, which
 * Controlify reads controllers through, can make a virtual gamepad: Controlify finds it, reads it and acts on its
 * buttons exactly as with one on a USB cable. Only the hardware is made up. Everything of Controlify's is reached by
 * name at run time, so the mod doesn't build against it.
 */
public final class DevPad {
	/** SDL's gamepad buttons in its own order (a button's place here is its number), then Controlify's name for each. */
	private static final String[][] BUTTONS = {
			{"a", "SOUTH_BUTTON"}, {"b", "EAST_BUTTON"}, {"x", "WEST_BUTTON"}, {"y", "NORTH_BUTTON"},
			{"back", "BACK_BUTTON"}, {"guide", "GUIDE_BUTTON"}, {"start", "START_BUTTON"},
			{"ls", "LEFT_STICK_BUTTON"}, {"rs", "RIGHT_STICK_BUTTON"},
			{"lb", "LEFT_SHOULDER_BUTTON"}, {"rb", "RIGHT_SHOULDER_BUTTON"},
			{"up", "DPAD_UP_BUTTON"}, {"down", "DPAD_DOWN_BUTTON"}, {"left", "DPAD_LEFT_BUTTON"}, {"right", "DPAD_RIGHT_BUTTON"}};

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
		return "pad " + what + "; screen=" + (screen == null ? "none" : screen.getClass().getSimpleName()) + " " + on + " " + state;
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
	 * When to do the queued steps, one after another, a frame at a time: down, then up once it has been held for its
	 * frames and time. {@code done} is told each step once it has then been let go for a few frames and a moment.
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
	/** SDL's joystick functions and the opened virtual gamepad; null until {@code pad connect} worked. */
	private Object joysticks;
	private Object handle;
	private Method setButton;
	private Method setAxis;
	/** How often SkyLyrics' screens had been asked to move the focus when the last button went down. */
	private int movesBefore;

	DevPad(Consumer<String> log) {
		this.log = log;
	}

	/** Plugs the virtual gamepad in. Controlify must be installed and have started. */
	void connect() {
		if (handle != null) {
			log.accept("pad connect ignored, it is connected");
			return;
		}
		try {
			Object controlify = controlify();
			// The test game's window may not count as focused, and Controlify then drops what a controller does
			Object settings = call(call(call(controlify, "config"), "getSettings"), "globalSettings");
			field(settings, "outOfFocusInput").setBoolean(settings, true);
			Object coordinator = ((Optional<?>) call(controlify, "getControllerCoordinator")).orElseThrow();
			Object backend = call(coordinator, "backend");
			Object sdl = field(backend, "sdl").get(backend);
			Class<?> sdlType = Class.forName("dev.isxander.sdl.Sdl");
			joysticks = sdlType.getMethod("joystick").invoke(sdl);
			Object id = method("SDL_AttachVirtualJoystick").invoke(joysticks, description());
			handle = method("SDL_OpenJoystick").invoke(joysticks, id);
			setButton = method("SDL_SetJoystickVirtualButton");
			// SDL reads a trigger's whole axis range, so a trigger nobody touches sits at the bottom of it, not in the middle
			setAxis = method("SDL_SetJoystickVirtualAxis");
			setAxis.invoke(joysticks, handle, 4, Short.MIN_VALUE);
			setAxis.invoke(joysticks, handle, 5, Short.MIN_VALUE);
			log.accept("pad connected (SDL virtual gamepad " + id + ")");
		} catch (ReflectiveOperationException | RuntimeException e) {
			handle = null;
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
		if (handle == null) {
			log.accept("pad press ignored, no pad is connected");
			return;
		}
		presses.add(Step.tap("pressed " + BUTTONS[button][0], down -> {
			if (down) {
				movesBefore = ControllerNav.moves();
			}
			invoke(setButton, button, down);
		}));
	}

	/** Queues a push of the left stick, which moves Controlify's pointer when that is on. */
	void stick(String x, String y, String ms) {
		Stick stick = Stick.parse(x, y, ms);
		if (handle == null) {
			log.accept("pad stick ignored, no pad is connected");
			return;
		}
		presses.add(Step.push("stick " + x + " " + y + " for " + ms + " ms", stick.ms() * 1_000_000L, down -> {
			invoke(setAxis, 0, (short) (down ? stick.x() * Short.MAX_VALUE : 0));
			invoke(setAxis, 1, (short) (down ? stick.y() * Short.MAX_VALUE : 0));
		}));
	}

	private void invoke(Method method, int index, Object value) {
		try {
			method.invoke(joysticks, handle, index, value);
		} catch (ReflectiveOperationException e) {
			log.accept("pad could not be set: " + e);
		}
	}

	void frame(Consumer<String> done) {
		if (handle != null) {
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
			Collection<?> actions = (Collection<?>) call(call(controller, "input"), "getAllActions");
			List<String> ids = new ArrayList<>();
			for (Object found : actions) {
				String id = String.valueOf(call(call(found, "spec"), "id"));
				ids.add(id);
				if (!id.contains(action)) {
					continue;
				}
				Class<?> identifier = Class.forName("dev.isxander.controlify.impl.input.mapping.GamepadInputs")
						.getField(BUTTONS[button][1]).getType();
				Object input = Class.forName("dev.isxander.controlify.impl.input.mapping.GamepadInputs")
						.getField(BUTTONS[button][1]).get(null);
				Object single = Class.forName("dev.isxander.controlify.api.input.LogicalInput$Single")
						.getConstructor(identifier).newInstance(input);
				Class<?> logical = Class.forName("dev.isxander.controlify.api.input.LogicalInput");
				Object binding = Class.forName("dev.isxander.controlify.api.action.ActionBinding")
						.getMethod("of", logical).invoke(null, single);
				found.getClass().getMethod("setBindings", List.class).invoke(found, List.of(binding));
				log.accept("pad bound " + id + " to " + name);
				return;
			}
			ids.removeIf(id -> !id.contains("skylyrics"));
			log.accept("pad bind could not find an action with " + action + "; SkyLyrics' actions are " + ids);
		} catch (ReflectiveOperationException | RuntimeException e) {
			log.accept("pad bind could not run: " + e);
		}
	}

	/**
	 * Controlify's input mode, whether its pointer (the "virtual mouse") is on, and how many times SkyLyrics' screens
	 * were told to move their focus since the last button went down, for the log.
	 */
	String state() {
		try {
			Object mode = call(controlify(), "currentInputMode");
			Optional<?> mouse = (Optional<?>) Class.forName("dev.isxander.controlify.impl.screenop.ScreenRuntime")
					.getMethod("virtualMouse").invoke(null);
			boolean on = mouse.isPresent() && (Boolean) call(mouse.get(), "isEnabled");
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

	private static Object controlify() throws ReflectiveOperationException {
		return Class.forName("dev.isxander.controlify.impl.Controlify").getMethod("instance").invoke(null);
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
