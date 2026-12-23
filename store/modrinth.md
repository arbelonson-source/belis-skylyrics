# Modrinth project page

Ready-to-paste text for the Modrinth project. Nothing here is published automatically.

## Project settings

| Field | Value |
| --- | --- |
| Name | Beli's SkyLyrics |
| Slug | `belis-skylyrics` |
| Summary (80 characters max) | Synced lyrics for the song you're playing, glowing in the Minecraft sky. |
| Project type | Mod |
| Loader | Fabric |
| Game versions | 1.21.1, 1.21.4, 1.21.5, 1.21.6, 1.21.7, 1.21.8, 1.21.10, 1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3, 26.4, 26.4.1 (one jar per version, see the README) |
| Client side | Required |
| Server side | Unsupported |
| Categories | Utility (main), Decoration |
| Search words | Modrinth has no free-form tags. The summary and description already contain lyrics, music, Spotify, karaoke, sky, Linux, Windows and MPRIS for search. |
| License | AGPL-3.0-only |
| Source code | https://github.com/arbelonson-source/belis-skylyrics |
| Issue tracker | https://github.com/arbelonson-source/belis-skylyrics/issues |
| Icon | `src/main/resources/assets/skylyrics/icon.png` |

Dependencies to add on each version:

- Fabric API: required
- Mod Menu: optional
- Sodium: optional
- Iris Shaders: optional

Gallery pictures (upload these, in this order): `docs/sunset-shaders.jpg`, `docs/aurora-shaders.jpg`, `docs/nebula.jpg`, `docs/floating.jpg`, `docs/daytime.jpg`, `docs/settings.jpg`.

## Description

Paste everything below the line into the description box.

---

![Lyrics in the sky at sunset](https://raw.githubusercontent.com/arbelonson-source/belis-skylyrics/main/docs/demo.webp)

**Beli's SkyLyrics** shows the words of the song you're listening to in the Minecraft sky, in time with the music. It finds the song your music player is playing, looks up synced lyrics, and draws them as glowing text far away in the sky or floating close to you.

It's free and open source, and it always will be.

> **Works on Linux, on Windows 10 and 11, and on macOS with Spotify or Apple Music.** On Windows the mod reads the media controls that pop up when you press a media key. On Linux it uses MPRIS, the feature behind your desktop's media keys. On macOS it asks the Spotify and Music apps directly, so other players and browsers can't be seen there.

### Features

- **Lyrics in the sky**, in time with the song. Pick a layout: **Arc** puts the line being sung on a gentle curve, **Lines** shows the previous and next lines too, and **World** places each word in the world around you as it's sung.
- **Word-by-word animation**: words appear as they are sung. Or pick Fade, Rise, Pop, Type or Slide, plus a karaoke fill and a small pulse on each new line.
- **A top bar** with the album cover, the song name and the line being sung, a clock on its left and your frames per second and ping on its right.
- **Themes**: ready-made looks (Neon, Minimal, Karaoke, Retro, Dreamy, Rainbow and more) in one click; a theme changes only what it sets, so your other settings stay as you made them.
- **Five letter styles**: Bold, Smooth, Round, Handwritten or the Minecraft font, with an optional **Depth** edge that makes the letters look 3D.
- **Colours**: a soft periwinkle to start with, other colours you pick, the album cover's colour, or rainbow. Glow, shadow and opacity are all adjustable.
- **Stays bright with shaders**: the lyrics can be drawn on top of the finished picture, so shader packs, clouds, rain and fog don't dim them.
- **Night skies**: an aurora, a nebula, a synthwave sky with a striped retro sun, an eclipse, moonlight, a spiral galaxy or a comet behind the lyrics at night, plus optional constellations.
- **Per-song timing**: if a song's lyrics run early or late, nudge them and the fix is remembered for that song.
- **Music controls**: play, pause, skip and see the song's progress from the settings screen or with keys you choose.
- **Pinning and more**: **View lock** keeps the lyrics where you looked, **Show underground too** keeps them visible in caves, an optional **Record card** shows the song with the lines around the one being sung, and a **Recently heard** list in the song library works without Spotify.
- **Settings with the keyboard** and the Narrator: Tab or the arrow keys, Enter or Space, Page Up and Page Down, Ctrl+Tab, Ctrl+F.
- **Controllers**: with [Controlify](https://modrinth.com/mod/controlify), the settings and song library work with the D-pad, **A**, **B**, **LB** and **RB**, and the Narrator reads along.
- **English, Spanish (Spain and Latin America), Portuguese (Brazil and Portugal), German (Germany, Austria and Switzerland), French (France and Canada), Russian, Ukrainian, Hebrew, Japanese, Simplified Chinese and Korean** settings, song library, top bar and Record card, following your Minecraft language.
- **Romaji / pinyin** under Japanese, Korean and Chinese lyrics: an optional small line of Latin letters under the line being sung
- **Your own .lrc files** (Linux): a "Song.lrc" next to your music file is used before any lyrics site
- **Spotify Web** follows your Spotify account, even when the song plays on your phone. It needs Spotify Premium and a free developer app, set up once on the **Music** tab. The song library (press **N**) shows your liked songs and playlists.
- **Lyrics on the title screen**: under the buttons of the main menu (on at first; **Display → Main menu** turns it off).
- **Demo song** with made-up lyrics, for trying the settings without music.
- Works with Sodium, Iris and shader packs, and was played next to Jade, WTHIT, Xaero's Minimap and World Map, AppleSkin, ImmediatelyFast, Entity Culling, Distant Horizons, Zoomify, Dynamic FPS, Continuity and BetterF3. Client side only, so it works in single player and on any server.

![Aurora over the lyrics with shaders](https://raw.githubusercontent.com/arbelonson-source/belis-skylyrics/main/docs/aurora-shaders.jpg)

### Requirements

- Minecraft 1.21.1, 1.21.4, 1.21.5, 1.21.6 to 1.21.8, 1.21.10, 1.21.11, 26.1, 26.2, 26.3, 26.4 and 26.4.1
- Fabric Loader 0.17.0 or newer (Quilt Loader works too, with Fabric API; tested with Quilt Loader 0.30.2 on 1.21.11 and 26.3)
- A recent [Fabric API](https://modrinth.com/mod/fabric-api) (each jar needs a minimum version; if Minecraft says to update it, do)
- Java 21 or newer for Minecraft 1.21.x, Java 25 for 26.x (the Minecraft launcher already includes it)
- Linux, or Windows 10 or 11, with a music player that shows up in your media controls; or macOS with the Spotify or Music app
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) to open the settings from the mod list

### Install

1. Install Fabric for your Minecraft version (Prism Launcher can do this for you when you make a new instance).
2. Put a recent **Fabric API** and **Beli's SkyLyrics** in your `mods` folder, or add them from Prism Launcher's mod browser.
3. Start the game and play a song in Spotify, a browser tab or any other music app.
4. Press **J** in game to open the settings.

### FAQ

**Does it work on Windows or macOS?**
Windows 10 and 11: yes, it reads the media controls that pop up when you press a media key. macOS: yes, with the Spotify and Apple Music apps only. The first time, macOS asks whether your launcher (Minecraft, Prism Launcher...) may control them: click OK.

**Which music players work?**
On Windows: anything that shows up in the media panel when you press a media key, such as Spotify, Chrome, Edge, Firefox and other browsers, Media Player and Apple Music (VLC and mpv don't show up there). On Linux: anything that shows up in your desktop's media controls: Spotify (including the Flatpak version), Firefox, Chrome and other browsers (so YouTube, YouTube Music and SoundCloud in a tab), VLC, Rhythmbox, Elisa and most other music apps. mpv works with the mpv-mpris plugin. On macOS: the Spotify and Music apps, while they are open. You can tell the mod which player to follow in the Music tab.

**Where do the lyrics come from?**
From [LRCLIB](https://lrclib.net), a free, volunteer-run lyrics database. When LRCLIB is down or doesn't have a song, the mod asks [NetEase Cloud Music](https://music.163.com) instead. No account needed for either. If neither has a song, the mod can't show lyrics for it. Lyrics with no timing are spread evenly over the song, and a line with its translation shows as "line / translation". Lyrics it finds are saved on your computer, so songs it has seen before work offline.

**Does it work with shaders?**
Yes. Shader packs can darken the sky, so the mod can draw the lyrics on top of everything to keep them bright. On **Auto** it does this whenever a shader pack is on. If they still look dim, set **Look → Draw on top** to **Always**.

**The lyrics are early or late.**
Open the **Music** tab and move the **This song** slider, or give keys to "Lyrics are late (this song)" and "Lyrics are early (this song)" in Minecraft's key binds. The fix is remembered for that song.

**Does the server need it?**
No. It's client side only.

**Is this the Neon Lyrics mod?**
No. It's a free mod with a similar idea, written from scratch, and not connected to Neon Lyrics or its maker.

More answers: [FAQ](https://github.com/arbelonson-source/belis-skylyrics/blob/main/docs/FAQ.md) and [Troubleshooting](https://github.com/arbelonson-source/belis-skylyrics/blob/main/docs/TROUBLESHOOTING.md).

![The settings screen](https://raw.githubusercontent.com/arbelonson-source/belis-skylyrics/main/docs/settings.jpg)

### Credits

- Made by Beli.
- Lyrics from [LRCLIB](https://lrclib.net) and [NetEase Cloud Music](https://music.163.com). The lyrics belong to their writers and are not part of this mod.
- Fonts: Poppins, Nunito, Kaushan Script, Noto Sans (Cyrillic, Greek and Vietnamese letters), Noto Sans Hebrew and Noto Sans Arabic, all under the SIL Open Font License.

### License

[AGPL-3.0](https://github.com/arbelonson-source/belis-skylyrics/blob/main/LICENSE). You can use, change and share the mod freely. If you share a changed version, share its source too.
