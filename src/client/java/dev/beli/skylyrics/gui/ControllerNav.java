package dev.beli.skylyrics.gui;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractWidget;
//? if >=26.2 {
/*import net.minecraft.client.gui.components.tabs.MenuTabBar;
*///?}
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * How a controller mod (like Controlify) reaches the settings and the song library, which draw their own rows, tabs and
 * covers. Such a mod works Minecraft's own screens, so these answer the same things: its D-pad asks the screen where the
 * focus goes next ({@code nextFocusPath}), A presses Enter, B closes the screen ({@code onClose}), and LB and RB turn the
 * tabs of a tab bar among the screen's widgets. The screens have none of those widgets, so the bar here is one that is
 * never drawn and never takes the focus; it only passes the tab on.
 */
public final class ControllerNav {
	private static int moves;

	private ControllerNav() {
	}

	/** How many arrow moves the screens have been asked for, for the test game's log: one press must cause one. */
	public static int moves() {
		return moves;
	}

	/** The arrow key a navigation event stands for, as the screens read it from the keyboard; null for any other event. */
	static @Nullable KeyEvent arrow(FocusNavigationEvent event) {
		if (!(event instanceof FocusNavigationEvent.ArrowNavigation arrow)) {
			return null;
		}
		moves++;
		ScreenDirection direction = arrow.direction();
		int key = direction == ScreenDirection.UP ? InputConstants.KEY_UP
				: direction == ScreenDirection.DOWN ? InputConstants.KEY_DOWN
				: direction == ScreenDirection.LEFT ? InputConstants.KEY_LEFT : InputConstants.KEY_RIGHT;
		return new KeyEvent(key, 0, 0);
	}

	/**
	 * What a screen hands back for a D-pad press it took: a path to the screen itself, which moves no focus when the
	 * controller mod applies it (a screen told it has the focus does nothing). The screens keep their own focus, so they
	 * used to hand back nothing, but Controlify (3.x, for 1.21.x) counts a press as a move only when it gets a path: with
	 * none it never waited its repeat delay, so a held D-pad ran over the rows, covers and slider steps once every game
	 * tick, three times as fast as on Minecraft's own screens.
	 */
	static ComponentPath moved(Screen screen) {
		return ComponentPath.leaf(screen);
	}

	/**
	 * A tab bar of {@code count} tabs that stands for a screen's own tabs: it says the {@code current} one is on, and hands
	 * {@code select} any other it is told to turn to.
	 */
	static TabNavigationBar tabBar(int count, IntSupplier current, IntConsumer select) {
		Page[] pages = new Page[count];
		for (int i = 0; i < count; i++) {
			pages[i] = new Page();
		}
		List<Tab> all = List.of(pages);
		TabManager manager = new TabManager(widget -> { }, widget -> { }) {
			@Override
			public Tab getCurrentTab() {
				return pages[Math.floorMod(current.getAsInt(), count)];
			}

			@Override
			public void setCurrentTab(Tab tab, boolean playSound) {
				int at = all.indexOf(tab);
				if (at >= 0 && at != current.getAsInt()) {
					select.accept(at);
				}
			}
		};
		//? if >=26.2 {
		/*TabNavigationBar.Builder builder = TabNavigationBar.builder(manager, 0, 0, 0, 0);
		for (Page page : pages) {
			//? if >=26.4 {
			builder.addTab(new MenuTabBar.MenuTabButton(manager, page, 0, 0, Component.empty()), page);
			//?} else {
			builder.addTab(new MenuTabBar.MenuTabButton(manager, page, 0, 0), page);
			//?}
		}
		return builder.build();
		*///?} else {
		return TabNavigationBar.builder(manager, 0).addTabs(pages).build();
		//?}
	}

	/** A tab with nothing in it. */
	private static final class Page implements Tab {
		// Not every version asks for the next three, so they aren't marked as overrides
		public Component getTabTitle() {
			return Component.empty();
		}

		public Component getTabExtraNarration() {
			return Component.empty();
		}

		public Layout getLayout() {
			return new FrameLayout();
		}

		@Override
		public void visitChildren(java.util.function.Consumer<AbstractWidget> consumer) {
		}

		@Override
		public void doLayout(ScreenRectangle area) {
		}
	}
}
