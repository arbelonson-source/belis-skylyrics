package dev.beli.skylyrics.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The shader question is asked from the world-render events with no guard around it, so whatever Iris's API does
 * (answers, throws, answers with a type we did not expect after a rename) must come back as "no shaders" plus one log line,
 * never as an exception in the game's frame.
 */
class IrisAnswerFailsSoftTest {
	public static final class Good {
		public static Good getInstance() {
			return new Good();
		}

		public boolean isShaderPackInUse() {
			return true;
		}
	}

	public static final class Throws {
		public static Throws getInstance() {
			return new Throws();
		}

		public boolean isShaderPackInUse() {
			throw new IllegalStateException("Iris is not ready");
		}
	}

	/** A later Iris that answers with something other than a boolean. */
	public static final class Retyped {
		public static Retyped getInstance() {
			return new Retyped();
		}

		public int isShaderPackInUse() {
			return 1;
		}
	}

	/** A later Iris that answers null (a boxed type). */
	public static final class Nulls {
		public static Nulls getInstance() {
			return new Nulls();
		}

		public Boolean isShaderPackInUse() {
			return null;
		}
	}

	private static Method[] methods(Class<?> c) throws Exception {
		return new Method[] {c.getMethod("getInstance"), c.getMethod("isShaderPackInUse")};
	}

	@Test
	void anAnswerComesThrough() throws Exception {
		List<Throwable> failures = new ArrayList<>();
		Method[] m = methods(Good.class);
		assertTrue(ScreenLayer.askShaders(m[0], m[1], failures::add));
		assertTrue(failures.isEmpty());
	}

	@Test
	void aThrowingApiMeansNoShadersAndIsReported() throws Exception {
		List<Throwable> failures = new ArrayList<>();
		Method[] m = methods(Throws.class);
		assertFalse(ScreenLayer.askShaders(m[0], m[1], failures::add));
		assertEquals(1, failures.size(), "reported so it can be logged once");
	}

	@Test
	void anAnswerOfAnotherTypeMeansNoShadersAndIsReportedNotThrown() throws Exception {
		for (Class<?> c : List.of(Retyped.class, Nulls.class)) {
			List<Throwable> failures = new ArrayList<>();
			Method[] m = methods(c);
			assertFalse(ScreenLayer.askShaders(m[0], m[1], failures::add), c.getSimpleName());
			assertEquals(1, failures.size(), c.getSimpleName());
		}
	}
}
