![Lyrics in the sky at sunset](https://raw.githubusercontent.com/arbelonson-source/belis-skylyrics/main/docs/demo.webp)

**Beli's SkyLyrics** shows the words of the song you're listening to in the Minecraft sky, in time with the music. It finds the song your music player is playing, looks up synced lyrics, and draws them as glowing text far away in the sky or floating close to you.

It's free and open source, and it always will be.

> **Works on Linux, on Windows 10 and 11, and on macOS with Spotify or Apple Music.** On Windows the mod reads the media controls that pop up when you press a media key. On Linux it uses MPRIS, the feature behind your desktop's media keys. On macOS it asks the Spotify and Music apps directly, so other players and browsers can't be seen there.

### What you get

- **Lyrics in the sky**, in time with the song. Pick a layout: **Arc** puts the line being sung on a gentle curve, **Lines** shows the previous and next lines too, and **World** places each word in the world around you as it's sung.
- **Word-by-word animation**: words appear as they are sung, or Fade, Rise, Pop, Type or Slide, with a karaoke fill and a small pulse on each new line.
- **A top bar** with the album cover, the song name and the line being sung, a clock on its left and your frames per second and ping on its right. An optional **Record card** shows the song with the lines around the one being sung.
- **Pick a look**: ready-made themes (Neon, Minimal, Karaoke, Retro, Dreamy, Rainbow and more) that change only what a theme sets, so your other settings stay as you made them. Five letter styles (Bold, Smooth, Round, Handwritten, Minecraft), glow, shadow, opacity and an optional **Depth** edge.
- **Night skies**: Aurora, Nebula, Synthwave, Eclipse, Moonlight, Galaxy or Comet behind the lyrics at night, plus **Constellations** and **Shooting stars**.
- **Works with shaders**: **Draw on top** keeps the lyrics from being washed out by shader packs. In Arc and Lines it also helps against clouds, rain and fog.
- **Song library** (press **N**): your Spotify liked songs and playlists, or a **Recently heard** list that works without Spotify.
- **Timing** you can fix per song: if a song's lyrics run early or late, nudge them with the **This song** slider or with keys, and the fix is remembered.
- **Spotify Web** follows your Spotify account, even when the song plays on your phone. It needs Spotify Premium and a free developer app, set up once on the **Music** tab.
- **Romaji / pinyin** under Japanese, Korean and Chinese lyrics: an optional small line of Latin letters under the line being sung, so you can sing along without reading kana, hangul or Chinese characters.
- **Your language**: the settings, song library, top bar and Record card follow your Minecraft language: English, Spanish, Portuguese, German, French, Russian, Ukrainian, Hebrew, Japanese, Simplified Chinese and Korean (21 Minecraft language settings in all).
- **Keyboard, controller and Narrator**: the settings and song library work with the keyboard alone, or with a controller through [Controlify](https://modrinth.com/mod/controlify), and the Narrator reads along.
- **Lyrics on the title screen**: under the buttons of the main menu (on at first; **Display → Main menu** turns it off).
- **A demo song** with made-up lyrics, for trying the settings without any music.
- **Your own .lrc files** (Linux): a "Song.lrc" next to your music file is used before any lyrics site.
- Client side only: it works in single player and on any server, with Sodium, Iris and Mod Menu. Also played next to Jade, WTHIT, Xaero's Minimap and World Map, AppleSkin, ImmediatelyFast, Entity Culling, Distant Horizons, Zoomify, Dynamic FPS, Continuity and BetterF3.

### New in 0.9.1

- **Minecraft 26.4 and 26.4.1.** SkyLyrics now runs on them too (one jar for both).
- **Controllers.** With [Controlify](https://modrinth.com/mod/controlify), the settings and song library work with a controller: the D-pad moves, **A** presses, **B** goes back, **LB** and **RB** change tab, and the Narrator reads along.
- **Japanese, Chinese and Korean menus.** The settings, song library, top bar, Record card and welcome tour now also come in Japanese, Simplified Chinese and Korean, following your Minecraft language. Long Japanese, Chinese and Korean lines now wrap properly (Korean words move to the next line whole), and in **Arc** a long Japanese or Chinese line reads as continuous text instead of tiny pieces.
- **Lyrics staying in time.** A music player running a little fast or slow, or stalling for a moment, could leave the lyrics up to about a third of a second off; they are now brought back to within about a sixth of a second, without stepping back.
- **World words with shader packs.** With an Iris shader pack on and **Draw on top** left on **Auto**, the words of the default World layout are now drawn over the finished picture, so the pack's fog, night tint and haze no longer wash them out. The cost: they no longer hide behind hills and blocks.
- **Minimal and Retro at noon.** Under a high, clear sun in the open, Minimal now draws the word being sung near black and Retro draws its words in a deep green, so they are easier to read. Under a roof, in a cave and at other times they look as before.
- **Lighter World layout.** Hidden World lyrics no longer place words behind your back, each new word finds its spot with fewer block lookups, a very long word no longer causes a stutter, and fading words cost less. With **One big word** on, the big word is now always a real word, never two little ones like "in the".
- **Look again.** Wrong lyrics? The **Lyrics** row on the **Music** tab now has a **Look again** button. It asks the lyrics sites once more for this song, and you keep the lyrics you had if nothing is found.
- **Romaji / pinyin.** The **Romaji** setting has a new name, because it covers Chinese songs too. Your setting stays as it was. A line of romaji also no longer lands on the wrong lyric line.
- **Lyrics and song names.** A "Remix" is looked up as the remix, a title with a full-width bar "｜" between artist and song is split like one with a dash, a .lrc file saved as plain "Unicode" is read, a line with an `[offset:]` tag in front of its time is no longer lost, and a broken answer from the lyrics site is no longer remembered as "No lyrics found". NetEase now takes the playing singer's own copy before another singer's, and finds songs named in Traditional Chinese. More video titles are also read as artist and song. In lyrics without timing, a row like "(Instrumental)" is a pause, not sung words. The England, Scotland and Wales flags no longer bring a row of boxes, and a comma or "!" after a number or English word in a Hebrew or Arabic line sits where the line reads.
- **Title screen and Record card.** A long lyric line now fits under the title screen's buttons. On Minecraft 1.21.8 and later, a Record card in the top left corner moves below Minecraft's "Now Playing" music pop-up while it shows.
- **Song library and settings search.** Pressing Right in the shelf's last column no longer moves the choice down, long Arabic names are no longer cut too early, deleting the last letter of a search takes you back to your tab, and searching with a Japanese or Chinese keyboard in full-width mode finds what you spell.
- **Windows and Mac.** On Windows, SkyLyrics no longer jumps to another app between two songs of the one you listen to. On a Mac, an unanswered permission question no longer keeps popping up again at once, and an Apple Music radio line written "Band – Song" with an en or em dash is split into band and song.
- **Updates.** In a packwiz, CurseForge app or Prism modpack, SkyLyrics only tells you a new version is out instead of swapping its jar. On Quilt it finds the mods folder you gave it. An empty settings file now means "tell me", not "install".
- **Game log.** Your home folder, a Spotify token or a sign-in code no longer reach the log, and error lines say which SkyLyrics version, layout, lyrics site and music reader were in use.

### New in 0.9.0

- **Quilt.** SkyLyrics also runs on Quilt Loader (tested with Quilt Loader 0.30.2 on Minecraft 1.21.11 and 26.3, with Fabric API).
- **Romaji.** A new **Romaji** setting (now called **Romaji / pinyin**) shows a small, dimmer line of Latin letters under the line being sung in Japanese and Korean songs (off at first; in the Lines and Arc layouts).
- **Your own .lrc files (Linux).** If your music player plays a file from your computer and there is a "Song.lrc" next to it, SkyLyrics shows that file's lyrics first, before asking any lyrics site.
- **Popular mods.** SkyLyrics was played next to Jade, WTHIT, Xaero's Minimap and World Map, AppleSkin, ImmediatelyFast, Entity Culling, Distant Horizons, Zoomify, Dynamic FPS, Continuity and BetterF3, each on two or three of Minecraft 1.21.1, 1.21.11 and 26.3: the lyrics, the top bar, the Record card and the settings showed as usual. With Jade or WTHIT, the top bar moves below their block panel while you look at a block.
- **More languages.** The settings, song library, top bar, Record card and welcome tour now come in Spanish (Spain and Latin America), Portuguese (Brazil and Portugal), German (Germany, Austria and Switzerland), French (France and Canada), Russian and Ukrainian, and Hebrew and English as before, following your Minecraft language. Numbers and the top bar's clock are written your language's way. Translations are new, so if a sentence reads oddly, please tell me.
- **Lyrics in more alphabets.** Russian, Ukrainian, other Cyrillic, Greek and Vietnamese lyrics use smooth letters like the rest of the line. Hebrew and Arabic lyrics read the right way round, also in mixed lines.
- **Skies that fade instead of popping.** The sky effects fade in and out when the time of day jumps, when you leave the Nether or End, and when you change a sky setting. Synthwave, Moonlight and Eclipse fade in evenly at dusk.
- **A calmer top bar and Record card** that keep clear of F3, the player list, chat, boss bars and the hotbar, and keep the last song and cover on screen while they fade out.
- **Easier on the eyes and the keyboard.** The lyrics follow Minecraft's accessibility settings (Hide Sky Flashes, Distortion Effects, Notification Time), and the tour, settings and song library work better with the Narrator and the keyboard. Settings fit small windows.
- **Better lyrics matching.** Browser video titles ("Artist - Song (Official Video)" and many more), sped-up, slowed, nightcore, karaoke and instrumental versions, and songs with no artist tag are told apart from the original song, so you get fewer wrong or missing lyrics.
- **Smoother timing** on Linux, Windows, macOS and Spotify: fewer jumps after pausing, sleeping or a slow player.
- **Faster and lighter.** Settings are saved in the background so the game doesn't hitch, album covers are saved small, and the skies and lyrics do less work per frame.
- **More players recognised**, such as Brave, Vivaldi, Opera, LibreWolf and Zen on Linux, and MPC-HC, PotPlayer and foobar2000 on Windows. If SkyLyrics can't read your player, it now tells you with a pop-up and says where to look.
- **Safer updates and files.** Updates are only installed when they really are SkyLyrics for your Minecraft, and your settings files survive a crash or a power cut.
- **With Lyrics off, nothing is sent** to the lyrics sites and no cover is downloaded.

Your settings, saved lyrics, Spotify sign-in, key bindings and per-song timings carry over from older versions.

### Requirements

- Minecraft 1.21.1, 1.21.4, 1.21.5, 1.21.6 to 1.21.8, 1.21.10, 1.21.11, 26.1, 26.2, 26.3, 26.4 or 26.4.1 (one jar per version; 26.4 and 26.4.1 share one)
- Fabric Loader 0.17.0 or newer (Quilt Loader works too, with Fabric API; tested with Quilt Loader 0.30.2 on 1.21.11 and 26.3)
- A recent [Fabric API](https://modrinth.com/mod/fabric-api) (if Minecraft says to update it, do)
- Java 21 or newer for Minecraft 1.21.x, Java 25 for 26.x (the Minecraft launcher already includes it)
- Linux, or Windows 10 or 11, with a music player that shows up in your media controls; or macOS with the Spotify or Music app
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) to open the settings from the mod list

### Install

1. Install Fabric for your Minecraft version (Prism Launcher can do this when you make a new instance).
2. Put a recent **Fabric API** and **Beli's SkyLyrics** in your `mods` folder.
3. Start the game and play a song in Spotify, a browser tab or any other music app.
4. Press **J** in game to open the settings.

### FAQ

**Which music players work?**
On Windows: anything that shows up in the panel when you press a media key, such as Spotify, browsers, Media Player and Apple Music. On Linux: anything that shows in your desktop's media controls, such as Spotify, Firefox, Chrome and other browsers, VLC and Rhythmbox. On macOS: the Spotify and Music apps. You can tell the mod which player to follow in the **Music** tab.

**Where do the lyrics come from?**
From [LRCLIB](https://lrclib.net), a free, volunteer-run lyrics database, and when it doesn't have a song, from [NetEase Cloud Music](https://music.163.com). No account needed. If neither has a song, the mod can't show lyrics for it. Lyrics it finds are saved on your computer.

**The lyrics are early or late.**
Open the **Music** tab and move the **This song** slider, or give keys to "Lyrics are late (this song)" and "Lyrics are early (this song)" in Minecraft's key binds. The fix is remembered for that song.

**The lyrics look dim with my shader pack.**
In the World layout, keep **Draw on top** on **Auto** (the starting setting). In Arc and Lines, set **Look → Draw on top** to **Always**.

**Does the server need it?**
No. It's client side only.

**Is this the Neon Lyrics mod?**
No. It's a free mod with a similar idea, written from scratch, and not connected to Neon Lyrics or its maker.

More answers: [FAQ](https://github.com/arbelonson-source/belis-skylyrics/blob/main/docs/FAQ.md) and [Troubleshooting](https://github.com/arbelonson-source/belis-skylyrics/blob/main/docs/TROUBLESHOOTING.md).

### Credits and license

Made by Beli. Lyrics come from LRCLIB and NetEase Cloud Music; they belong to their writers and are not part of this mod. Fonts: Poppins, Nunito, Kaushan Script, Noto Sans (with Cyrillic, Greek and Vietnamese), Noto Sans Hebrew and Noto Sans Arabic, all under the SIL Open Font License. Licensed [AGPL-3.0](https://github.com/arbelonson-source/belis-skylyrics/blob/main/LICENSE): use, change and share it freely, and if you share a changed version, share its source too.
