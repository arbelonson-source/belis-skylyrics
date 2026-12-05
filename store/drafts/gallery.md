# Gallery drafts

Upload in this order. All six were taken in the real game on Minecraft 1.21.11 (GitHub test games), straight from the screenshot folders, not edited. The "Neon Skyline" song is the built-in demo song, so the lyrics are made up.

1. `gallery/01-lines.png` — "Lines" layout: the line being sung big in the middle, the lines before and after it faded, and the top bar with the highlighted words. Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-rtl282/1.21.11/check-1.21.11/rtl282-lines-sky-large-english.png`
2. `gallery/02-arc.png` — "Arc" layout: the words curve across the night sky with a soft 3D edge. Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-rtl282/1.21.11/check-1.21.11/rtl282-arc-sky-large-english.png`
3. `gallery/03-record-card-world.png` — The optional Record card (spinning record, song name, progress and the line being sung) with the "World" layout: words float around you in the daytime sky. Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-card268/1.21.11/check-1.21.11/card268-with-cover.png`
4. `gallery/04-settings-looks.png` — The settings screen (press J): pick a look from Neon, Minimal, Karaoke, Retro, Dreamy, Rainbow and more, with the top bar already showing the chosen look. Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-themes236/branch/check-1.21.11/themes236-karaoke.png`
5. `gallery/05-song-library.png` — The song library (press N): liked songs and playlists as a grid, with a shelf and a carousel view too (the songs shown here are the demo library's made-up ones). Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-library216/branch/check-1.21.11/library216-grid-end.png`
6. `gallery/06-hebrew-lyrics.png` — Right-to-left lyrics: Hebrew (and Arabic) lines read the right way round, in the sky and in the top bar. Source: `/home/shrek/.claude/night-shift/skylyrics-shots/gh-rtl282/1.21.11/check-1.21.11/rtl282-he-sky-hebrew.png`

## To refresh for 0.9.1

Checked on 2026-12-05 against newer test-game pictures in `/home/shrek/.claude/night-shift/skylyrics-shots/` (boot264, noon44*, pinyin48). Nothing here shows an old setting name, but some pictures no longer look like the game:

- `01-lines.png` (and `06-hebrew-lyrics.png`, from the same rtl282 run): taken with a long test line plus Arabic and Hebrew rows, so the rows run under the top bar, and the bar's clock touches the bar. The top bar has more room around its clock since 0.9.0 (compare `boot264/check-26.4-rc-1/lines-night.png`). Retake with the demo song's own lines. 06 only needs a retake if you want the cleaner bar.
- `02-arc.png`: same rtl282 run and the same top bar; retake with 01. Compare `boot264/.../arc-night.png`.
- `05-song-library.png`: shows the end of the list, with no top bar. Still correct, but the top of the list (`boot264/.../library.png`, taken on 26.4, so retake on 1.21.11) looks better as the first picture.
- `04-settings-looks.png`: still matches the Look tab's Themes card (Neon to Corona, same names as `noon44-pick-minimal.png`). Fine as it is.
- `03-record-card-world.png`: still correct. It is the Record card in the bottom-left; the 0.9.1 change (card below Minecraft's "Now Playing" pop-up in the top left, 1.21.8 and later) is not shown and needs no new picture.
- No picture shows the Romaji setting or the title-screen lyrics; add one if you want them on the page (Lyrics tab, Lines card for Romaji; Display tab, Main menu card for the title screen).
