# Beli's SkyLyrics

Synced lyrics for the song you're listening to, glowing in the Minecraft sky.
A free, open-source mod for Fabric and Quilt, for Minecraft 1.21.1, 1.21.4, 1.21.5, 1.21.6 to 1.21.8, 1.21.10, 1.21.11, 26.1, 26.2, 26.3, 26.4 and 26.4.1.

![Lyrics fading in word by word over a sunset](docs/demo.webp)

<sub>Short clip: [docs/demo.mp4](docs/demo.mp4). The lyrics in all pictures are made up for the built-in demo song.</sub>

Download it from the [Releases page](https://github.com/arbelonson-source/belis-skylyrics/releases). Questions? See the [FAQ](docs/FAQ.md). Something not working? See [Troubleshooting](docs/TROUBLESHOOTING.md).

## What it does

- Sees what's playing on your PC: Spotify, a browser tab, or any other player that shows up in your media controls. Works on Linux and on Windows 10 and 11. On macOS it works with the Spotify and Apple Music apps.
- Gets the synced lyrics from [LRCLIB](https://lrclib.net) and shows them line by line, in time with the song. When LRCLIB is down or doesn't have a song, it asks [NetEase Cloud Music](https://music.163.com) instead.
- On Linux, your own .lrc files come first: if your music player plays a file from your computer and there is a "Song.lrc" next to "Song.flac" (the kind LRCGET and the MusicBrainz Picard plugins make), SkyLyrics shows that file's lyrics before asking any lyrics site. A "Song.txt" works too when it has time stamps. Nothing about your files is sent anywhere.
- Three layouts. **Arc** shows the line being sung on a gentle curve, each word tilted a little. **Lines** shows the previous, current and next lines, straight and centred. **World** places each word or two in the world around you as it's sung.
- In the **World** layout, words can flow into a line that glides in and lands with a flash. Each row bows gently, like handwriting across the sky. They keep clear of the middle of your view, slide out of each other's way, come out in front of hills and walls instead of sinking into them, and move off other players (handy in PvP). Hit a word to knock it back. When you die, the words drop out of the sky, spinning as they fade. You choose how words arrive (pop, drop, zoom, fade in, or typed letter by letter) and how they leave (shrink, float up, blow away, sink or dissolve). Their glow is a deeper shade of the letters' colour, like neon, and **Soft edges** drops the dark outline for the softest look. Most of these can be turned off under **Position**.
- **Sky mode** puts the lyrics far away in the sky. **Floating mode** keeps them in front of you. **View lock** (under **Lyrics → Position**, or the "Lock lyrics here" key you set) pins the lyrics where you are looking right now, so they stay put while you look around.
- The lyrics stay visible in caves and under roofs, instead of vanishing behind the rock (**See through blocks** is on at first; with it off, **Show underground too**, under **Display → Hide**, does the same for the Arc and Lines layouts).
- Words fade in one by one and light up as they are sung. Five other line animations are included (Fade, Rise, Pop, Type and Slide), plus an optional glow pulse on each new line. With **Lazy follow** (in the sky, with **Direction** on **Follow**, for the Arc and Lines layouts) the lyrics wait until you turn away, then glide over. In the World layout, **Elytra mode** lets the words travel with you when you glide, ride or fly.
- A bar at the top of the screen shows the round album cover and the line being sung, with the current word highlighted. A clock sits on its left (12 or 24 hours, the way your Minecraft language writes the time), and your ping and frames per second on its right. Each can be turned off on its own. **Song name only on change** is on at first, so the song name hides a few seconds after a song starts (longer with Minecraft's **Notification Time** turned up). **Bar position** puts the bar at the top or just above the hotbar. The album cover can spin slowly like a record.
- The bar can show an **Equaliser** (on by default) and a **Song progress** line. An optional **Record card** sits in a corner of your choice: a spinning vinyl with the album cover in the middle, the song title and artist, and a progress line with the time played and the song length, with the line being sung on a strip underneath. **Card lines** (under **Display → Record card**) can show the line before and the line after it too, dimmed. It keeps clear of your hotbar, your off-hand slot and your potion effect icons.
- The word being sung can grow a little in the sky (optional).
- Five letter styles for the sky lyrics: Bold, Smooth, Round, Handwritten or the Minecraft font. **Depth** (Arc layout) gives the letters a solid edge, so they look raised, like 3D.
- A soft periwinkle colour at first, with more soft colours to pick from. It can also take its colour from the album cover, follow the time of day (warm at sunrise and sunset, lilac at night), change with each new line, or use rainbow. **Two-tone** makes each line fade from your colour into a second one. The glow around the letters can have its own colour.
- At night, a sky of your choice can fill in behind the lyrics while music plays: an aurora, a nebula, both together (**Aurora + nebula**), **Synthwave** (a purple sky with a striped retro sun), **Eclipse** (a dark sun with a glowing ring), **Moonlight** (a big full moon over drifting clouds), **Galaxy** (a slowly turning spiral galaxy), **Comet** (a bright comet with two glowing tails), or **Random** for a different one with each song. **Constellations** join some of the stars with thin lines. **Pulse with the lyrics** makes the sky brighten for a moment with each new line.
- **Themes** (on the **Look** tab) set a whole look in one click. **Copy look** and **Paste look** under them send your own look to a friend as a short code. Under **Sky**, pick **Sky colours** and **Sky speed**, and turn **Shooting stars** and **Twinkling stars** on or off.
- **Lyrics on the title screen** (**Display → Main menu**) shows the lyrics under the buttons of the main menu. **Performance → Effects** (Auto, Full or Light) trades some glow for more frames per second.
- When a new song starts, its name and artist can float up in the sky (World layout).
- A hat for your character, seen in third person (F5): halo, neon headphones, conical hat, crown, cat ears, pumpkin head, top hat, devil horns, neon shades, antennae, a flower crown, a propeller cap or music notes circling your head, with parts that glow in your lyrics colour. Only you can see it.
- Crosshair styles: Minecraft's normal one, or a dot, cross, circle, corners, music note, heart or diamond in your lyrics colour. They can flash brighter as each new lyric line starts.
- **Spotify Web** follows your Spotify account, even when the song plays on your phone or another computer. It needs Spotify Premium and a free Spotify developer app, set up once on the **Music** tab; see the [FAQ](docs/FAQ.md).
- A **song library** (press **N**) with your Spotify liked songs and playlists. Show it as a grid, a shelf or a carousel. Search, then click a song to play it. Sign in to Spotify on the **Music** tab first. Without Spotify, it shows a **Recently heard** list of the songs you have played lately instead, kept on this computer only (clicking one to play it again works on Linux). You can empty it with **Forget recently heard** on the **Music** tab.
- Lyrics that have no timing are spread evenly over the song (**Untimed lyrics** on the **Music** tab, on at first). When a lyrics file gives a line and its translation at the same time, they show together as "line / translation"; the World layout shows the line alone, or with **Translation line** on (**Lyrics** tab, **Lines** card, off at first) the translation small and still under its flying words. For songs whose lyrics NetEase also has in Latin letters (many Japanese songs, and Chinese songs as pinyin), **Romaji / pinyin** (**Lyrics** tab, **Lines** card) shows them as a small dimmer line under the sung line in the Lines and Arc layouts (off at first). Korean lines get one worked out on your computer when NetEase has none.
- Lyrics come early or late? Press **Start** next to **Tap to sync** on the **Music** tab and tap when you hear the line shown, or move a slider. It's remembered for that song.
- Wrong lyrics for a song? **Look again** on the **Music** tab asks the lyrics sites once more; you keep the lyrics you had if nothing better turns up.
- Works with Sodium and Iris shaders. It was also played next to Jade, WTHIT, Xaero's Minimap and World Map, AppleSkin, ImmediatelyFast, Entity Culling, Distant Horizons, Zoomify, Dynamic FPS, Continuity and BetterF3 (on two or three of Minecraft 1.21.1, 1.21.11 and 26.3 each): the lyrics, the top bar, the Record card and the settings showed as usual. With Jade or WTHIT installed, the top bar moves down below their block panel while you look at a block. The smooth letters stay smooth with shader packs on. The **Draw on top** setting keeps the lyrics bright and in front of shader clouds, rain and fog.
- A settings screen with a live preview and play/pause/next buttons. Open it with **J** or through Mod Menu. You can use it with the keyboard alone (Tab or the arrow keys to move, Left and Right to change a value, Enter or Space to press, Page Up and Page Down to scroll, Ctrl+Tab for the next tab, Ctrl+F, or Cmd+F on a Mac, to search), or with a controller through [Controlify](https://modrinth.com/mod/controlify) (the D-pad moves, A presses, B goes back, LB and RB change tab; the song library works the same way). With the Narrator on, each row reads out its name, its value and its place in the list, and so does the song library. The Narrator also reads the mod's messages above the hotbar and its pop-ups.
- A demo mode with a built-in song, so you can try it without any music playing.
- Hebrew and Arabic lyrics are written from the right, with Arabic letters joined properly.
- Smooth letters for Latin, Cyrillic (Russian, Ukrainian and more), Greek, Vietnamese, Hebrew and Arabic lyrics. Chinese, Japanese, Korean, Thai and emoji are drawn with Minecraft's own font, as sharp with the smooth letter styles as with the Minecraft one.
- A short welcome tour the first time you start the game lets you pick a look and a layout, and tells you how your music is found.
- Updates itself: a new version downloads in the background and a pop-up tells you to restart Minecraft. An update that needs a newer Minecraft or Fabric API than yours isn't installed: the pop-up tells you what to update, and your working version stays. On the **About** tab you can set **Updates** to **Tell me** for just a notice, or turn it off. In a modpack that packwiz, the CurseForge app or Prism keeps up to date, or when its file in `mods` is a link to somewhere else, it only tells you. On Quilt it finds the mods folder you gave with `-Dloader.modsDir`.
- English, Spanish (Spain and Latin America), Portuguese (Brazil and Portugal), German (Germany, Austria and Switzerland), French (France and Canada), Russian, Ukrainian, Hebrew, Japanese, Simplified Chinese and Korean. The settings, song library, top bar, Record card and tour, their numbers and the top bar's clock follow your Minecraft language.

## Pictures

| | |
|---|---|
| ![Sunset with Complementary shaders](docs/sunset-shaders.jpg) | ![Aurora at night with shaders](docs/aurora-shaders.jpg) |
| Sunset, with shaders | Aurora at night, with shaders |
| ![Nebula at night](docs/nebula.jpg) | ![Daytime without shaders](docs/daytime.jpg) |
| Nebula at night | Daytime, no shaders |
| ![Synthwave sky](docs/synthwave.jpg) | ![Moonlight sky](docs/moonlight.jpg) |
| Synthwave sky, with shaders | Moonlight sky, with shaders |
| ![Eclipse sky](docs/eclipse.jpg) | ![World layout](docs/world-layout.jpg) |
| Eclipse sky, with shaders | World layout: words flowing across the aurora |
| ![Floating mode](docs/floating.jpg) | ![The settings screen, searching for a setting](docs/settings.jpg) |
| Floating mode, close by | The settings screen, searching for "glow" |
| ![A crown hat with words around it](docs/hat.jpg) | ![The song library](docs/library.jpg) |
| A crown hat, seen from behind | The song library (made-up songs shown) |

## Install

Each release has ten jars, one per Minecraft version from 1.21.1 to 26.4. Pick the one whose name ends in your version: `+1.21.1.jar`, `+1.21.4.jar`, `+1.21.5.jar`, `+1.21.8.jar` (for 1.21.6, 1.21.7 and 1.21.8), `+1.21.10.jar`, `+1.21.11.jar`, `+26.1.jar` (for 26.1, 26.1.1 and 26.1.2), `+26.2.jar`, `+26.3.jar` or `+26.4.jar` (for 26.4 and 26.4.1).

You need Fabric Loader 0.17.0 or newer (Quilt Loader works too, together with Fabric API: it was tested with Quilt Loader 0.30.2 on Minecraft 1.21.11 and 26.3), and Java 21 for the 1.21.x jars or Java 25 for the 26.x jars (the Minecraft launcher already brings the right Java).

Works on **Linux**, **Windows 10 or 11** and **macOS**. On Linux the mod finds your song through MPRIS. On Windows it reads the media controls that pop up when you press a media key. On macOS it works with the **Spotify** and **Apple Music** apps only, not browsers or other players. The first time, macOS asks whether your launcher (Minecraft, Prism Launcher…) may control them: click **OK**.

### With Prism Launcher (easiest)

1. Click **Add Instance**, pick Minecraft **1.21.1**, **1.21.4**, **1.21.5**, **1.21.8**, **1.21.10**, **1.21.11**, **26.1.2**, **26.2**, **26.3** or **26.4.1**, and choose **Fabric** as the mod loader.
2. Select the instance, click **Edit**, then open **Mods**.
3. Click **Download mods** and add **Fabric API**, a recent one: if Minecraft says to update it, do. You can also add **Sodium**, **Iris** and **Mod Menu** if you like.
4. Click **Add file** and pick the SkyLyrics `.jar` for your Minecraft version from the [Releases page](https://github.com/arbelonson-source/belis-skylyrics/releases).
5. Start the game, play a song in Spotify or your browser, and look up.

### With the official launcher

1. Run the [Fabric installer](https://fabricmc.net/use/installer/) and install Fabric for **1.21.1**, **1.21.4**, **1.21.5**, **1.21.8**, **1.21.10**, **1.21.11**, **26.1.2**, **26.2**, **26.3** or **26.4.1**.
2. Download a recent [Fabric API](https://modrinth.com/mod/fabric-api) (if Minecraft says to update it, do) and the SkyLyrics `.jar` for your Minecraft version.
3. Put both files in your `mods` folder. Create it if it doesn't exist.
   - Linux: `~/.minecraft/mods`
   - Windows: `%appdata%\.minecraft\mods` (paste this into the File Explorer address bar)
   - macOS: `~/Library/Application Support/minecraft/mods` (in Finder, choose **Go → Go to Folder…** and paste this)
4. In the launcher, pick the **fabric-loader** profile for your version and press Play.

### Using it

- **J** opens the settings and **N** opens the song library (**Esc** closes it). Change the keys under *Options → Controls → Key Binds → Beli's SkyLyrics*.
- The same place has optional keys for "Show or hide lyrics", "Show now-playing card", play/pause, next and previous song, "lyrics are early / late" for the song playing now, "Lock lyrics here" for View lock, "Read out the current line" for the Narrator, and "Take a picture without the HUD" (a screenshot with just the world, the sky and the lyrics).
- No lyrics showing? Open the settings and look at the **Music** tab. It tells you which player it's following and whether lyrics were found. Some songs simply have no lyrics on LRCLIB or NetEase. More help in [Troubleshooting](docs/TROUBLESHOOTING.md).

## Building it yourself

Gradle needs Java 25 to run. One source tree builds a jar for every supported Minecraft version with [Stonecutter](https://github.com/stonecutter-versioning/stonecutter): the code in `src/` is written for 1.21.11, and comments like `//? if >=26.1 {` hold the lines that differ in other versions. The versions and their dependencies are listed in `stonecutter.properties.toml`.

```
JAVA_HOME=/path/to/java-25 ./gradlew build
```

The jars end up in `build/libs/`, one per Minecraft version. `./gradlew :26.2:build` builds just one.

What's being worked on is tracked in [PLAN.md](PLAN.md).

## License

[GNU AGPL v3](LICENSE). You can use, change and share it, as long as you share your changes under the same license.

Lyrics are not part of this project. They're fetched from LRCLIB (or NetEase Cloud Music as a backup) while you play.

The fonts are Poppins, Nunito, Kaushan Script, Noto Sans (Cyrillic, Greek and Vietnamese letters), Noto Sans Hebrew and Noto Sans Arabic, all under the SIL Open Font License (see [fonts-license.txt](src/main/resources/assets/skylyrics/font/fonts-license.txt)).
