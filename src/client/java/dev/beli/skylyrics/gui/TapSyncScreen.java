package dev.beli.skylyrics.gui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import dev.beli.skylyrics.SkyLyricsClient;
import dev.beli.skylyrics.Tr;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.gui.TapSession.Page;
import dev.beli.skylyrics.lyrics.LyricsService;
import dev.beli.skylyrics.lyrics.TapSync;
import dev.beli.skylyrics.media.MediaTracker;
import dev.beli.skylyrics.media.Snapshot;
import dev.beli.skylyrics.media.Track;

/**
 * Tap to sync, opened from the Music tab: the coming line is shown, and the player taps when they hear it: any key that
 * types, Enter, a click, or a controller's A. After three taps that agree the song is in time. What it all means is
 * {@link TapSession}'s; this draws it and passes the presses on.
 */
public final class TapSyncScreen extends Screen {
	private static final int PANEL_W = 300, PANEL_H = 190;
	/** The buttons' usual widths: the left one (Skip this line, Undo, Try again) and the right one (Cancel, Done). */
	static final int LEFT_W = 166, RIGHT_W = 100;
	/** From the panel's top: the words of the page, the card with the line, the dots and the hints, down to above the buttons. */
	static final int WORDS_Y = 42, CARD_Y = 56, CARD_H = 32, DOTS_Y = 95, HINTS_Y = 110, HINTS_END = 158;
	private static final long PULSE_NS = 350_000_000L;

	private final @Nullable Screen parent;
	private final TapSession session;
	private final TapKeys keys = new TapKeys(System.nanoTime());
	private final MessageNarration message = new MessageNarration();
	/** An error here closes it back to the settings instead of ending the game (see {@link ScreenFault}). */
	private final ScreenFault fault = new ScreenFault("tap to sync", this::leaveAfterError);
	private final Map<String, Button> buttons = new LinkedHashMap<>();
	/** The page the buttons are for. */
	private @Nullable Page built;
	/** The button to put the keyboard back on when the page is built again (a resize). */
	private @Nullable String keepFocus;
	/** Whether the last press was a key or a controller's, so the buttons of the next page get the keyboard. */
	private boolean byKeyboard = true;
	/** What the Narrator was last told of. */
	private String said = "";
	private int saidNotes;
	private int px, py, pw = PANEL_W, ph = PANEL_H;

	public TapSyncScreen(@Nullable Screen parent) {
		super(Component.literal(Tr.t("Tap to sync")));
		this.parent = parent;
		SkyLyricsConfig cfg = SkyLyricsConfig.get();
		SkyLyricsClient mod = SkyLyricsClient.get();
		session = new TapSession(() -> playing(mod, cfg), cfg, cfg::save, System::nanoTime);
	}

	private static TapSession.Song playing(SkyLyricsClient mod, SkyLyricsConfig cfg) {
		MediaTracker tracker = mod.tracker();
		Snapshot now = tracker.snapshot(); // one reading, so that the song and its position belong together
		Track track = now.track();
		LyricsService.Snapshot found = mod.lyrics().snapshot().forSong(track);
		return new TapSession.Song(track, found.lyrics(), SkyLyricsScreen.lyricsStatus(track, found, cfg.enabled), tracker.positionMs(now),
				now.playing(), tracker.knowsPosition());
	}

	private void leaveAfterError() {
		ScreenFault.leave(this, parent);
	}

	// ---- The buttons ------------------------------------------------------------------------------

	@Override
	protected void rebuildWidgets() {
		try {
			for (Map.Entry<String, Button> e : buttons.entrySet()) {
				if (e.getValue() == getFocused()) {
					keepFocus = e.getKey();
				}
			}
			super.rebuildWidgets();
		} catch (RuntimeException | LinkageError e) {
			fault.failed("rebuilding the page", e);
		}
	}

	@Override
	protected void init() {
		try {
			build();
		} catch (RuntimeException | LinkageError e) {
			fault.failed("building the page", e);
		}
	}

	private void build() {
		session.frame();
		pw = IntroScreen.fit(width, PANEL_W);
		ph = IntroScreen.fit(height, PANEL_H);
		px = (width - pw) / 2;
		py = Math.max(4, (height - ph) / 2);
		buttons.clear();
		Page page = session.page();
		boolean same = built == page;
		built = page;
		switch (page) {
			case ASK -> {
				add("left", Tr.t("Skip this line"), session::skip);
				add("right", Tr.t("Cancel"), this::onClose);
			}
			case CANT -> add("right", Tr.t("Done"), this::onClose);
			case DONE -> {
				add("left", Tr.t("Undo"), session::undo);
				add("right", Tr.t("Done"), this::onClose);
			}
			case ALREADY, MIXED, TOO_FAR, UNDONE -> {
				add("left", Tr.t("Try again"), session::again);
				add("right", Tr.t("Done"), this::onClose);
			}
		}
		// While tapping, no button has the keyboard: every press is a tap, or an arrow for the next line
		Button on = page == Page.ASK ? null : buttons.get(same && keepFocus != null ? keepFocus : page == Page.MIXED ? "left" : "right");
		keepFocus = null;
		if (on != null && byKeyboard) {
			setFocused(on);
		}
	}

	private void add(String tag, String label, Runnable action) {
		int w = IntroScreen.bw(tag.equals("left") ? LEFT_W : RIGHT_W, pw);
		// Run by the game's own click and key handling, so it catches its own errors too
		Button button = Button.builder(Component.literal(label), b -> {
			try {
				action.run();
				follow();
			} catch (RuntimeException | LinkageError e) {
				fault.failed("a button", e);
			}
		}).bounds(tag.equals("left") ? px + 12 : px + pw - 12 - w, py + ph - 28, w, 20).build();
		buttons.put(tag, button);
		addRenderableWidget(button);
	}

	/** Minecraft would put the keyboard on the first button here; {@link #build} has put it where it belongs. */
	@Override
	protected void setInitialFocus() {
		try {
			follow();
		} catch (RuntimeException | LinkageError e) {
			fault.failed("the first focus", e);
		}
	}

	/** Builds the buttons again when the page has changed, and has the Narrator say what is new. */
	private void follow() {
		if (built != session.page()) {
			setFocused(null);
			rebuildWidgets(); // comes back here
			return;
		}
		if (saidNotes != session.notes()) {
			saidNotes = session.notes();
			message.shown();
			said = "";
		}
		String now = session.page() + "|" + session.agreed() + "|" + session.line() + "|" + session.words();
		if (!now.equals(said)) {
			said = now;
			afterKeyboardAction();
		}
	}

	@Override
	public void tick() {
		try {
			session.frame();
			follow();
		} catch (RuntimeException | LinkageError e) {
			fault.failed("a tick", e);
		}
	}

	// ---- Presses ----------------------------------------------------------------------------------

	//? if >=1.21.9 {
	@Override
	//?}
	public boolean keyPressed(KeyEvent event) {
		try {
			return onKey(event);
		} catch (RuntimeException | LinkageError e) {
			return fault.failed("a key", e);
		}
	}

	private boolean onKey(KeyEvent event) {
		byKeyboard = true;
		boolean repeat = keys.repeat(event.key(), System.nanoTime());
		if (event.isEscape()) {
			return super.keyPressed(event);
		}
		boolean arrow = event.isLeft() || event.isRight() || event.isUp() || event.isDown() || event.isCycleFocus();
		if (session.page() == Page.ASK) {
			if (!arrow && !event.isSelection() && !ScreenKeys.typesCharacter(event.key())) {
				return false; // F2, the volume keys, Shift alone
			}
			if (!repeat) {
				if (arrow) {
					session.skip();
				} else {
					session.tap();
				}
				follow();
			}
			return true;
		}
		if (event.isSelection() && (repeat || session.settling())) {
			return true;
		}
		return super.keyPressed(event);
	}

	//? if >=1.21.9 {
	@Override
	//?}
	public boolean keyReleased(KeyEvent event) {
		try {
			keys.released(event.key());
			return false;
		} catch (RuntimeException | LinkageError e) {
			return fault.failed("a key release", e);
		}
	}

	//? if >=1.21.9 {
	@Override
	//?}
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		try {
			return onClick(event, doubleClick);
		} catch (RuntimeException | LinkageError e) {
			return fault.failed("a click", e);
		}
	}

	private boolean onClick(MouseButtonEvent event, boolean doubleClick) {
		byKeyboard = false;
		if (event.button() != ClickRescue.left()) {
			return false;
		}
		if (session.settling()) {
			return true;
		}
		boolean asking = session.page() == Page.ASK;
		if (!super.mouseClicked(event, doubleClick) && asking) {
			session.tap();
			follow();
		}
		if (session.page() == Page.ASK) {
			setFocused(null); // the button that was clicked would look as if Enter pressed it
		}
		return true;
	}

	//? if <1.21.9 {
	/*@Override
	public boolean mouseClicked(double x, double y, int button) {
		return mouseClicked(new MouseButtonEvent(x, y, button), false);
	}

	@Override
	public boolean keyPressed(int key, int scancode, int modifiers) {
		return keyPressed(new KeyEvent(key, scancode, modifiers));
	}

	@Override
	public boolean keyReleased(int key, int scancode, int modifiers) {
		return keyReleased(new KeyEvent(key, scancode, modifiers));
	}

	*///?}
	/**
	 * A controller's D-pad, by a controller mod like Controlify (see {@link ControllerNav}): while tapping it shows the next
	 * line, as the arrow keys do; else it moves over the buttons. Its A presses Enter, which is a tap, and its B closes.
	 */
	@Override
	public @Nullable ComponentPath nextFocusPath(FocusNavigationEvent event) {
		try {
			byKeyboard = true;
			if (session.page() != Page.ASK) {
				return super.nextFocusPath(event);
			}
			if (ControllerNav.arrow(event) != null) {
				session.skip();
				follow();
			}
			return ControllerNav.moved(this);
		} catch (RuntimeException | LinkageError e) {
			fault.failed("a controller", e);
			return null;
		}
	}

	// ---- The Narrator -----------------------------------------------------------------------------

	@Override
	protected void updateNarrationState(NarrationElementOutput output) {
		try {
			if (!fault.hasFailed()) { // the game may still finish the frame (or the narration) it was on
				narrateScreen(output);
			}
		} catch (RuntimeException | LinkageError e) {
			fault.failed("its narration", e);
		}
	}

	/**
	 * While tapping: what to do and with which keys once, then each new line as it comes up, with how many taps agree. On the
	 * other pages: how it went, and the button the keyboard is on.
	 */
	private void narrateScreen(NarrationElementOutput output) {
		if (session.page() != Page.ASK) {
			super.updateNarrationState(output);
			output.add(NarratedElementType.HINT, Component.literal(Narration.join(session.words(), session.spokenUnder())));
			return;
		}
		output.add(NarratedElementType.TITLE, Component.literal(Narration.join(getTitle().getString(), session.song())));
		output.add(NarratedElementType.HINT, Component.literal(session.words()));
		output.add(NarratedElementType.USAGE, Component.literal(String.join(". ", hints())));
		String line = session.line();
		if (line != null) {
			output.nest().add(NarratedElementType.HINT, Component.literal(Narration.join(progress(), line)));
		}
		message.add(output, session.note());
	}

	/** "1 of 3" once a tap has counted. */
	private String progress() {
		return session.agreed() == 0 ? "" : Tr.t("%s of %s", session.agreed(), TapSync.NEEDED);
	}

	static List<String> hints() {
		return List.of(Tr.t("Press Space, click, or press A on a controller"), Tr.t("Heard it already? An arrow key shows the next line"));
	}

	// ---- Drawing ----------------------------------------------------------------------------------

	@Override
	//? if >=26.4 {
	/*public void extractBackground(GuiGraphics g) {
	*///?} else if >=26.1 {
	/*public void extractBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	*///?} else {
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	//?}
		try {
			if (!fault.hasFailed()) { // the game may still finish the frame (or the narration) it was on
				drawBackdrop(g, mouseX, mouseY, partialTick);
			}
		} catch (RuntimeException | LinkageError e) {
			ScreenFault.unclip();
			fault.failed("drawing", e);
		}
	}

	private void drawBackdrop(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		//? if >=26.4 {
		/*super.extractBackground(g);
		*///?} else if >=26.1 {
		/*super.extractBackground(g, mouseX, mouseY, partialTick);
		*///?} else {
		super.renderBackground(g, mouseX, mouseY, partialTick);
		//?}
		Ui.rect(g, px, py, pw, ph, 8, Ui.PANEL);
		Ui.outline(g, px, py, pw, ph, 8, Ui.DIVIDER);
	}

	@Override
	//? if >=26.4 {
	/*public void extractRenderState(GuiGraphics g) {
	*///?} else if >=26.1 {
	/*public void extractRenderState(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	*///?} else {
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	//?}
		try {
			if (!fault.hasFailed()) { // the game may still finish the frame (or the narration) it was on
				drawScreen(g, mouseX, mouseY, partialTick);
			}
		} catch (RuntimeException | LinkageError e) {
			ScreenFault.unclip();
			fault.failed("drawing", e);
		}
	}

	private void drawScreen(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		session.frame();
		//? if >=26.4 {
		/*super.extractRenderState(g);
		*///?} else if >=26.1 {
		/*super.extractRenderState(g, mouseX, mouseY, partialTick);
		*///?} else {
		super.render(g, mouseX, mouseY, partialTick);
		//?}
		int cx = px + pw / 2;
		g.drawCenteredString(font, Ui.visual(getTitle().getString()), cx, py + 12, Ui.ACCENT);
		String song = Ui.clip(font, session.song(), pw - 40);
		g.drawCenteredString(font, Ui.visual(song), cx, py + 25, Ui.MUTED);
		if (session.page() == Page.ASK) {
			String line = session.line();
			if (line == null) {
				text(g, session.words(), py + WORDS_Y, py + DOTS_Y, Ui.TEXT);
			} else {
				g.drawCenteredString(font, Ui.visual(Ui.clip(font, session.words(), pw - 24)), cx, py + WORDS_Y, Ui.TEXT);
				float pulse = Math.max(0, 1 - session.sinceTap() / (float) PULSE_NS);
				card(g, line, Ui.lerp(pulse, Ui.CARD, Ui.CONTROL_HOVER), Ui.ACCENT);
			}
			for (int i = 0; i < TapSync.NEEDED; i++) {
				Ui.rect(g, cx - (TapSync.NEEDED * 14 - 6) / 2 + i * 14, py + DOTS_Y, 8, 8, 4, i < session.agreed() ? Ui.ACCENT : Ui.TRACK);
			}
			String note = session.note();
			int y = py + HINTS_Y;
			if (!note.isEmpty()) {
				text(g, note, y, py + HINTS_END, Ui.TEXT);
				return;
			}
			for (String hint : hints()) {
				y = text(g, hint, y, py + HINTS_END, Ui.MUTED) + 2;
			}
			return;
		}
		int y = text(g, session.words(), py + WORDS_Y + 4, py + HINTS_END, Ui.TEXT);
		if (!session.under().isEmpty()) {
			text(g, session.under(), y + 3, py + HINTS_END, Ui.MUTED);
		}
		String sung = session.sungNow();
		if (!sung.isEmpty()) {
			card(g, sung, Ui.CARD, Ui.DIVIDER);
		}
	}

	/** The card with a line of the song, in up to two rows: under the words on the first page, lower on the others. */
	private void card(GuiGraphics g, String line, int fill, int edge) {
		int y = py + (session.page() == Page.ASK ? CARD_Y : HINTS_Y);
		Ui.rect(g, px + 14, y, pw - 28, CARD_H, 6, fill);
		Ui.outline(g, px + 14, y, pw - 28, CARD_H, 6, edge);
		List<IntroScreen.Row> rows = IntroScreen.rows(List.of(line), pw - 44, 0, 20, font::width);
		int top = y + (CARD_H - (rows.size() * 11 - 3)) / 2;
		for (IntroScreen.Row row : rows) {
			g.drawCenteredString(font, Ui.visual(row.text(), row.rtl()), px + pw / 2, top + row.y(), Ui.TEXT);
		}
	}

	/** Centred words, wrapped to the panel and never past {@code limit}; returns the y under them. */
	private int text(GuiGraphics g, String words, int y, int limit, int color) {
		List<IntroScreen.Row> rows = IntroScreen.rows(List.of(words), pw - 32, y, limit, font::width);
		for (IntroScreen.Row row : rows) {
			g.drawCenteredString(font, Ui.visual(row.text(), row.rtl()), px + pw / 2, row.y(), color);
		}
		return rows.isEmpty() ? y : rows.get(rows.size() - 1).y() + 11;
	}

	// ---- Coming and going -------------------------------------------------------------------------

	/** The music goes on while tapping, so the game does too. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		try {
			//? if >=26.2 {
			/*minecraft.gui.setScreen(parent);
			*///?} else {
			minecraft.setScreen(parent);
			//?}
		} catch (RuntimeException | LinkageError e) {
			fault.failed("closing", e);
		}
	}
}
