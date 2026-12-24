package dev.beli.skylyrics.dev;

import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;

/**
 * The test pad's virtual gamepad for Controlify 3.x. Its SDL binding has none of SDL's virtual joystick functions, so
 * they are called here straight in the SDL3 library Controlify loaded.
 */
final class Sdl3Pad {
	/** SDL_VirtualJoystickDesc on a 64 bit machine; SDL refuses a smaller one. */
	static final int DESCRIPTION_SIZE = 136;

	private final NativeLibrary sdl;
	private final Pointer joystick;
	final int id;

	private Sdl3Pad(NativeLibrary sdl, int id, Pointer joystick) {
		this.sdl = sdl;
		this.id = id;
		this.joystick = joystick;
	}

	static Sdl3Pad attach(NativeLibrary sdl, int buttons) {
		Memory name = name();
		int id = sdl.getFunction("SDL_AttachVirtualJoystick").invokeInt(new Object[] {description(buttons, Pointer.nativeValue(name))});
		Reference.reachabilityFence(name);
		if (id == 0) {
			throw new IllegalStateException("SDL could not make a virtual gamepad: " + error(sdl));
		}
		Pointer joystick = sdl.getFunction("SDL_OpenJoystick").invokePointer(new Object[] {id});
		if (joystick == null) {
			throw new IllegalStateException("SDL could not open the virtual gamepad: " + error(sdl));
		}
		return new Sdl3Pad(sdl, id, joystick);
	}

	private static String error(NativeLibrary sdl) {
		return sdl.getFunction("SDL_GetError").invokeString(new Object[0], false);
	}

	private static Memory name() {
		byte[] text = "SkyLyrics test pad".getBytes(StandardCharsets.UTF_8);
		Memory name = new Memory(text.length + 1);
		name.clear();
		name.write(0, text, 0, text.length);
		return name;
	}

	/** An Xbox 360 pad with this many buttons and 6 axes. SDL copies it, name included, when the pad is attached. */
	static ByteBuffer description(int buttons, long name) {
		ByteBuffer description = ByteBuffer.allocateDirect(DESCRIPTION_SIZE).order(ByteOrder.nativeOrder());
		description.putInt(0, DESCRIPTION_SIZE); // version
		description.putShort(4, (short) 1); // type: gamepad
		description.putShort(8, (short) 0x045E); // vendor
		description.putShort(10, (short) 0x028E); // product
		description.putShort(12, (short) 6); // axes
		description.putShort(14, (short) buttons);
		description.putInt(28, (1 << buttons) - 1); // which buttons
		description.putInt(32, 0x3F); // which axes
		description.putLong(40, name);
		return description;
	}

	void button(int button, boolean down) {
		sdl.getFunction("SDL_SetJoystickVirtualButton").invokeInt(new Object[] {joystick, button, (byte) (down ? 1 : 0)});
	}

	void axis(int axis, short value) {
		sdl.getFunction("SDL_SetJoystickVirtualAxis").invokeInt(new Object[] {joystick, axis, value});
	}
}
