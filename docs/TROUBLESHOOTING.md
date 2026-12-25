# Troubleshooting

Something not working? Start with the problem that matches yours. For general questions, see [FAQ.md](FAQ.md).

The **Music** tab in the settings (press **J**) is the best place to start. It shows which player the mod is following and whether lyrics were found.

## No lyrics in the sky

Go through these in order:

1. **Is the mod turned on?** At the bottom left of the settings screen, under the list of tabs, there is a **Lyrics** switch. In a short window (with Force Unicode Font at 1280x720, say), the tabs close up a little so they stay above it and a click on the switch turns the lyrics on or off. If you set a key for "Show or hide lyrics", you may have pressed it by accident.
2. **Are you looking the right way?** On the **Lyrics** tab, **Direction** can be set to N, E, S or W (north, east, south or west). Then the lyrics stay on that side of the sky. (**Direction** only shows in the World layout, or with the Arc and Lines layouts when **Placement** is **Sky**; with **Floating** it is hidden.) Turn around, or set Direction to **Follow** so they stay where you look. If they seem stuck in one spot, **View lock** (under **Position**) may be on: turn it off, or press your "Lock lyrics here" key if you set one.
3. **Are they hidden on purpose?** On the **Display** tab check **Hide with F1** (on by default, so F1 hides lyrics along with the Minecraft HUD), **Hide in menus** (hidden while chat or any menu is open) and **Hide when paused** (hidden while the music is paused). Both settings also apply to the top bar and **Record card**. Turn **Hide when paused** off to keep those visible during a pause. **Music → Status** can still show which player SkyLyrics is following in either case. The pause of F3 + Esc, the death screen and the SkyLyrics settings don't count as menus. In the Nether or the End, underwater, in a cave or on a server, also check **Hide in the Nether**, **Hide in the End**, **Hide underwater**, **Hide in caves** and **Hide in multiplayer**. The Nether and End switches also count a server's extra Nether and End worlds, such as a resource Nether. To keep lyrics visible while the HUD is hidden, turn off **Hide with F1**. Lyrics that normally draw over the finished frame switch to drawing in the world. The now-playing bar and **Record card** still hide with the HUD. Press F1 again to bring back the HUD, including Minecraft's sound subtitles.
4. **Does the mod see your music?** On the **Music** tab, **Status** should say "Following" and the name of your player. If it says "No music playing" (on a Mac: "No Spotify or Music playing (browsers can't be read on a Mac)") or "Can't reach music players", see [Check that your player can be seen](#check-that-your-player-can-be-seen). With **Spotify Web**, "Can't reach the internet or Spotify" means your internet (or Spotify) isn't answering: check that a web page opens. The mod keeps asking and carries on by itself once it is back. If the mod can't read your music player (or reach the internet, with **Spotify Web**) for 10 seconds, a pop-up says "SkyLyrics can't read your music player" (or "SkyLyrics can't reach the internet or Spotify"), once per game start, next to any other pop-up (news of an update, say) rather than in its place; **Status** on the **Music** tab shows why, and the sections below say what to do.
5. **Were lyrics found?** Check **Now playing** on the Music tab. If the song title is missing and the **Lyrics** row says **Waiting for a song**, start a song in a supported player and follow step 4 to check that SkyLyrics can see it. If the title appears without an artist, try a player or file that supplies the artist so SkyLyrics can match the right song. Once SkyLyrics sees the track, the **Lyrics** row shows the lookup result:
   - **Looking for lyrics…**: wait a moment.
   - **Found, in the song's .lrc file**: the lyrics come from a "Song.lrc" next to your song's file (Linux only). See [My own .lrc file isn't used](#my-own-lrc-file-isnt-used).
   - **Lyrics off**: the **Lyrics** switch is off (see step 1), so the song isn't looked up. Turning it on looks it up.
   - **No lyrics found for this song. Try Retry.**: SkyLyrics sees the song, but the lookup found no usable match on LRCLIB or NetEase Cloud Music. Press **Retry** to look again now, or play the song again after a few days. If a lyrics site answers with something odd, this is what you see too (not a message about your internet), and **Retry** asks again. A sped-up, slowed or nightcore version ("Song (Sped Up)", "Song (Nightcore)") only gets lyrics made for that version: the original song's timed lyrics would drift further off the music with every line.
   - **Couldn't reach the lyrics sites. Check your internet, then press Retry.**: the mod uses two sites, LRCLIB first and NetEase Cloud Music as a backup, and it couldn't get lyrics from either. Try these in order:
     1. Check that your internet works (open a web page).
     2. Press **Retry**.
     3. If your internet is fine, one of the sites may be down or busy, and the other doesn't have this song. The mod keeps trying while the song plays, and doesn't remember the song as "no lyrics", so the lyrics usually appear by themselves once a site is back. Try again in a few minutes, or play another song.
     4. A school, work or antivirus network can block one of the sites. Try another network, or allow `lrclib.net` and `music.163.com`. A proxy that asks for a password shows this too: the mod keeps trying, and the lyrics come once the proxy lets it through.
     5. On hotel or café Wi-Fi you often have to log in first, and until you do, the lyrics site gets an empty page or a redirect instead of lyrics. The mod counts that as a failed try, not as "no lyrics", so the song isn't remembered as having none. Log in to the Wi-Fi, then press **Retry** or play the song again, and the lyrics come back.
   - **Instrumental, no words**: the song has no lyrics. A song whose lyrics are only music notes, or only time stamps with no words, shows as instrumental too, and so do lyrics without timing that are only a row like "(Instrumental)" or "[Music]". So does a song where NetEase Cloud Music only has its "pure music, please enjoy" note. Unless LRCLIB itself marks the song as instrumental, the mod first looks for a copy with words, and it asks again after a week.
   - **Found, without timing**: the lyrics exist but without times for each line. When LRCLIB only has untimed lyrics (or a copy whose time stamps have no words), the mod also asks NetEase Cloud Music for timed ones, and it asks again after a week. They only show if **Untimed lyrics** (Music tab) is on (it is at first). Then the lines are spread evenly over the song.
   - **A line shows as "line / translation"**: some lyrics files give a line and its translation (or romanization) the same time, so the mod shows both together. That is how the file is made.

## The lyrics are for the wrong song

- **More than one thing is playing.** The mod follows one player at a time. Pause the other one, or on the **Music** tab set **Player** to the app you want. The choices are different on Linux, Windows and macOS (see the [FAQ](FAQ.md#can-i-choose-which-player-it-follows)).
- **A browser tab is playing something else.** A muted video in another tab still counts as playing. Pause it or close it.
- **The song has no artist.** Browser audio often comes without an artist and without a length. Then the mod only accepts a lyrics match whose title is the same and, when the song's length is known, whose length is within about 3 seconds. When different artists have a song with that title, it shows no lyrics rather than guess and show another song's words, so a common title like "Intro" may show none. If you play the song in a player that shows the artist (like Spotify), the lyrics are found.
- **The song name is messy.** Video titles like "Artist - Song (Official Video)", "Artist - Song | Official Video" or "【MV】Artist - Song" (full-width brackets too) are cleaned up before looking for lyrics, in Floorp, Waterfox and GNOME Web too. A K-pop or J-pop title that quotes its song ("Artist 'Song' Official MV", "Artist「Song」") is read as that song, and so is "Song | Artist" on the artist's own channel. A title like "Song - Skrillex Remix" is no longer taken for "Artist - Song". Neither is "Song - From "Film"", "Song - Recorded at …" or "Song - Bonus Track". A version ending like "Song - Remastered", "Song - Live", "Song - Acoustic" or "Song - Stripped" is looked up as the song, and a title with a version tag in brackets, like "Song (2011 Remaster)", is looked up again without the tag when nothing is found. A radio stream in VLC or mpv that sends "Artist - Song" as its title, and a music file without tags named "Band - Song.mp3", show as that song by that artist. Some titles are still too unusual to match, or LRCLIB matched a different version. If the Music tab says no lyrics were found, press **Retry** to look again. If lyrics were found but are the wrong ones, press **Look again** in the same row: it asks the sites once more, and you keep the lyrics you had if nothing is found. If they are still wrong, play the song from a player that shows the artist (like Spotify) if you can. Lyrics that are only unsynced, or that came from the backup site, are looked up again after a week, and replaced if something better exists. If the words are only early or late, use the **This song** slider on the Music tab.

## Lyrics come early or late

Lyrics can be a little off when the version you're hearing is different from the one the lyrics were timed to. You can fix it for just this song, and the fix is remembered next time it plays.

**By tapping:** open the **Music** tab while the song plays and press **Start** next to **Tap to sync**. It shows the line that comes next; press Space, click, or press A on a controller when you hear it. After three taps that agree, the song is in time. Was the line sung already? An arrow key shows the next one. **Undo** puts the old timing back. It needs lyrics with timing and a player that says how far into the song it is.

**In the settings:** open the **Music** tab while the song plays and move the **This song** slider. If the words come late, move it right toward a positive value to show them earlier. If they come early, move it left toward a negative value to delay them. The **Timing** slider uses the same direction for all songs. It moves in steps of 0.05 seconds, up to 5 seconds either way. To remove this song’s adjustment, set **This song** back to **0** while that song is playing. You can focus the slider and use **Left** or **Right** to reach zero. Your global **Timing** setting still applies.

**With keys, without leaving the game:** in **Options → Controls → Key Binds → Beli's SkyLyrics**, give keys to **Lyrics are late (this song)** and **Lyrics are early (this song)**. Each press moves the lyrics by 0.1 seconds (hold the key to keep stepping), and a message above your hotbar shows the new timing.

A few more things to know:

- The fix is saved under the song's artist and title, so it also works when the same song plays in a different app.
- The mod remembers fixes for the last 500 songs.
- If *every* song is off by the same amount, use the **Timing** slider above **This song** instead. It moves all songs at once.

## My own .lrc file isn't used

The mod reads your own lyrics file (0.9.0 and later, Linux only) when your music player plays a file from your computer and tells the mod where it is, and a "Song.lrc" sits next to "Song.flac" (a "Song.txt" works too when it has time stamps. If both files have timed lyrics, SkyLyrics uses the `.lrc` file. If the `.lrc` has no timed lines, it tries the timed `.txt` instead). If the lyrics still come from the lyrics sites, check:

- **Lyrics** is on: with it off nothing is read.
- The file has timed lyrics, is no bigger than 1 MB, is a real file (not a link to somewhere else, and not an address going up a folder), and its name matches the song filename up to the final extension. For `Song.live.flac`, put `Song.live.lrc` or `Song.live.LRC` in the same folder. Match the capitalization of `Song.live` on Linux filesystems that distinguish uppercase and lowercase.
- If the text looks garbled or the file is skipped, open it in a text editor and make sure the words look right there. Save it as UTF-8, keep the same filename, then press **Look again** or **Retry** in the Music tab. SkyLyrics also reads UTF-16 files with a byte order mark.
- Your player is one that gives the mod the song's file (mpv, VLC, Amberol or Strawberry, say). Windows and macOS don't, so there the file is never read.

An `[offset:...]` tag shifts the timestamps in the lyrics file. For example, `[offset:+500]` moves each line half a second earlier. The **Timing** and **This song** sliders still apply on top of that. If you already corrected the timing in the file, you can set **This song** back to zero to remove that song’s extra adjustment.

When it is read, the **Music** tab says "Found, in the song's .lrc file". The file wins over lyrics saved earlier, and is not copied into the saved lyrics. After you edit it, press **Look again** in the Music tab’s **Lyrics** row to reload it. When there is no usable local file, **Look again** skips the saved copy and searches the lyrics sites again. That applies after you remove the local file and when the current lyrics came from a site. If the search finds nothing newer, SkyLyrics keeps the current lyrics and shows “Nothing newer found. Keeping these lyrics.” The local file and its path stay on your computer.

## Check that your player can be seen

### On Windows

The mod reads the media controls that Windows shows when you press a media key or change the volume. If your song shows up there, the mod can see it too.

**Quick check.** While the music plays, press a volume key on your keyboard. On Windows 11 you can also click the speaker icon in the taskbar. A small panel should show the song's name and the player. If it isn't there, the mod can't see it either.

**Spotify** works from spotify.com and from the Microsoft Store. If it doesn't show up in the panel, open Spotify's **Settings**, find **Display**, and turn on **Show desktop overlay when using media keys**. While the Spotify app plays an ad, the mod shows no song and stays with Spotify, so a song paused in another player doesn't take over. Windows doesn't say outright that it is an ad, so the mod goes by its name, and now and then one may still show as a song.

**Browsers** (Chrome, Edge, Firefox and others) show any tab that plays sound, such as YouTube, YouTube Music or SoundCloud. If several tabs play, the mod follows the one that is playing. Pause the others if it picks the wrong one.

**VLC and mpv** don't show up in that panel on their own, so the mod can't see them.

**Music tab Status mentions PowerShell or "media controls".** To read the media controls the mod starts a small hidden PowerShell helper. PowerShell comes with Windows 10 and 11. The helper can't run if:

- your computer is on Windows 8 or older,
- a school or work computer blocks PowerShell scripts, or
- an antivirus program blocks it. Allowing Minecraft (Java) to run PowerShell fixes this.

The helper writes its own error messages to `.cache\skylyrics\windows\windows-media.log` in your Minecraft folder. That file is useful to include if you [ask for help](#still-stuck). If the helper fails, or starts but never answers, the mod tries again on its own, first after 15 seconds and then less and less often, up to every 5 minutes. While the helper is slow to start (an antivirus can hold it up for most of a minute after the computer starts), **Status** says "Starting Windows PowerShell…".

**"The Windows music reader is missing from the mod. Download SkyLyrics again"** means the SkyLyrics file in your `mods` folder is incomplete or damaged (a download cut short, or a copy someone repacked). Download the jar for your Minecraft version again from the [Releases page](https://github.com/arbelonson-source/belis-skylyrics/releases) and put it in place of the old one.

**"The Windows music reader stopped right away…"** The Music tab shows this when PowerShell started and quit at once. PowerShell's own message follows in brackets, for example one about Constrained Language Mode or AppLocker. That means the computer is set up to block PowerShell, which is common on school and work PCs. The mod can't change that, and only whoever looks after the PC (your school or IT) can allow it. You can use the mod anyway: on the **Music** tab set **Player** to **Spotify Web** and sign in to Spotify there. Spotify Web asks Spotify over the internet, so it doesn't need PowerShell, and while it is picked the mod stops the PowerShell helper (see "Can it follow Spotify on my phone or another computer?" in the [FAQ](FAQ.md)).

### On Linux

The mod finds your song through MPRIS, the Linux feature behind your desktop's media keys and music controls. If your desktop's music controls show the song, the mod can usually see it too.

**Quick check with playerctl.** Open a terminal and type:

```
playerctl -l
```

This lists the players that are visible. Then type:

```
playerctl metadata
```

If this shows the title and artist of your song, the mod can see it too. If `playerctl` isn't installed, install it from your system's package manager (it's usually called `playerctl`).

**Spotify from Flatpak** works normally. It shows itself to the system the same way the regular Spotify app does. While the Spotify app plays an ad, the mod shows no song and stays with Spotify, so a song paused in another player doesn't take over, and the next song shows as soon as the ad ends.

**Browsers** (Firefox, Chrome, Chromium, Brave and others) show any tab that plays sound, such as YouTube, YouTube Music or SoundCloud. If several tabs play, the mod follows the one that is playing. Pause the others if it picks the wrong one. Each browser shows under its own name ("Following Brave", "Following LibreWolf", "Following GNOME Web"), and so does the song library ("Brave isn't open"). **Player** on **Chrome** or **Firefox** follows any browser built on it (see the [FAQ](FAQ.md#can-i-choose-which-player-it-follows)).

**mpv** needs the mpv-mpris plugin before it shows up.

**A music player that stopped answering.** If one player is stuck (a frozen browser tab, say), the mod no longer waits for it: it goes on with the players that answer, and the lyrics and the other players keep working. If the song you want isn't followed, pause or close the stuck one, or set **Player** on the Music tab to the app you want. A player that is only slow to answer (a browser busy with a heavy page, say) doesn't put the lyrics ahead of the song.

**Browsers that don't say where the song is.** Some browsers (and a few other players) never tell the mod how far into the song they are, so the mod counts the time itself from when the song shows up. A slow moment in the browser, or pressing Stop, doesn't send the lyrics back to the first line. When the same song plays again on repeat, the lyrics go back to the start about 2 seconds after it ends, if the browser gives the song's length.

**Playback speed.** If you play a podcast or video faster or slower (1.5x, 2x), the lyrics keep time with it on Linux players and on Windows players that report their speed.

**Minecraft from a Flatpak (Prism Launcher, for one).** If you run Minecraft through a Flatpak, such as the Flatpak version of Prism Launcher, it is kept in a sandbox that can't see your music players. Music tab Status then says "No music playing" or "Can't reach music players" even though music is playing, and the message names the command to use. Allowing it to talk to music players should fix it. For Prism Launcher, in a terminal, type:

```
flatpak override --user --talk-name=org.mpris.MediaPlayer2.* org.prismlauncher.PrismLauncher
```

For another Flatpak, put its own app id at the end instead of `org.prismlauncher.PrismLauncher` (the message in the game shows it). Then close the launcher completely and open it again. If you prefer a window to a terminal, the Flatseal app can do the same: pick Prism Launcher, and under **Session Bus → Talks** add `org.mpris.MediaPlayer2.*`.

**No session bus.** Some containers and launchers have no desktop message bus, so there is nothing for the mod to ask. Music tab **Status** then says "Can't reach your music players (no D-Bus session). Start the game from your desktop session." It says the same right away when the bus stops working (it crashed or was restarted), and the play buttons, changing **Player** and the song library don't wait for it. The mod then waits longer between tries (up to 30 seconds) and picks the music up when a bus shows up later. If you never see lyrics there, run Minecraft from your normal desktop session. Since 0.9.0 the mod also finds players when the launcher hides your session or the bus address is wrong or missing, so older versions may need this where 0.9.0 doesn't.

### On macOS

On a Mac the mod can see only two apps: **Spotify** and Apple's **Music** app. macOS doesn't tell other apps what's playing, so the mod asks these two directly. YouTube and other sites in a browser, VLC and other players can't be seen on a Mac.

**The app has to be open.** The mod only asks Spotify or Music while they are already running, so it never opens them by itself. If both play at once, set **Player** on the Music tab to the one you want.

**Allow your launcher to control Spotify and Music.** The first time, macOS shows a message like *"Minecraft" wants access to control "Spotify"*. Click **OK**. The name in the message is the app that started the game: Minecraft for the official launcher, but Prism Launcher, MultiMC, Modrinth App, CurseForge, Terminal or "java" for others. Until you answer, the Music tab says it is waiting for Spotify or Music.

If **Music → Status** says **No Spotify or Music playing**, start a song in the Spotify or Apple Music desktop app. Playing Spotify in a browser leaves that desktop-player status unchanged. To follow Spotify from a browser, phone or another computer, choose **Spotify Web** under **Music → Player** and follow the [Spotify Web setup steps](FAQ.md#can-it-follow-spotify-on-my-phone-or-another-computer).

If you clicked **Don't Allow**, the Music tab says "Allow your launcher (Minecraft, Prism Launcher…) to control Spotify in System Settings → Privacy & Security → Automation". To fix it:

1. Open **System Settings**, then **Privacy & Security**, then **Automation**.
2. Find your launcher (Minecraft, Prism Launcher…) or "java" in the list, and turn on **Spotify** and **Music** under it.
3. Go back to the game. The mod notices within about 15 seconds.

If nothing like that is in the list, you can make macOS ask again. Quit Minecraft, open the Terminal app and type:

```
tccutil reset AppleEvents
```

Then start Minecraft and play a song. Note that this makes macOS ask again for every app that controls other apps, not only your launcher.

**No album cover for Music songs.** Spotify gives the mod a link to the album cover, but the Music app doesn't, so the top bar shows no album cover for songs played in Music.

**Internet radio and ads.** When Music plays an internet radio station, the mod shows the song the station is playing now, not just the station's name. Spotify's ads are skipped: the mod doesn't look up lyrics for them. While an ad plays, the mod stays with Spotify, so it doesn't switch to a song paused in Music, and the play/pause key still reaches Spotify.

**One app frozen.** If Spotify or Music freezes (the spinning beach ball) while both are open, the mod stops waiting for the frozen one after 2 seconds, follows the other, and asks the frozen one again every few seconds. If the frozen one is the app you were listening to, its song and lyrics stay on for up to about 10 seconds first, so a short freeze (a busy Mac, or one just woken from sleep) doesn't switch the lyrics to a song paused in the other app and back.

**Music tab Status mentions osascript.** The mod talks to Spotify and Music with `osascript`, a tool that comes with every Mac. If it fails a few times in a row, the mod waits 15 seconds and then tries again on its own.

## The album cover is missing

The top bar and **Record card** show the cover your player gives. If it is a web link that can't be downloaded (no internet, a busy server, a hotel Wi-Fi sign-in page, or a proxy that asks for a password), the mod tries again every so often for about half an hour, then stops for that song. A cover the game can't or won't read is given up on straight away: a picture format other than JPEG, PNG, GIF or BMP (WebP or TIFF, say), a BMP with a JPEG or PNG inside it (a kind made for printers), an odd colour format, a cut-off file, or a picture over 8 MB or more than 4096 pixels wide or tall. Play the song again to try once more.

In the **song library**, a song without a cover shows a coloured card with its first letter. A cover that isn't there, can't be read, or sits behind a redirect the game won't follow (into your home network, or from https down to plain http) is given up after three tries; one that failed for no internet or a busy server is tried again every two minutes.

## The flashes or motion stopped, or seem gone

Check **Calm motion** in the SkyLyrics settings (**Look** tab, under **Style**): on, it stops every flash and motion of the mod, and hides the settings that only pick one. Then check Minecraft's **Accessibility** settings. **Hide Sky Flashes** (called **Hide Lightning Flashes** on 1.21.8 and older) on turns off the lyrics' flashes (glow pulse, crosshair flash, hat flare, sky pulse and the World words' white flash when they land or you hit them), and **Distortion Effects** at 0 keeps the line pop, the World words' sway, knock and arrival bounce, the hat's wobble and spin and the spinning record still. The World words then only fade when they leave, fall, slide in or make room for each other. Turn the flashes back on, or raise **Distortion Effects**, to get them back.

With the flashes on, the World words' white flash still starts at most three times a second: in a fast line, the words that come quicker than that land in their own colour, and a word you click at quickly flashes only on some clicks. The flashes at a new line are held to three a second the same way. This is on purpose, for players sensitive to flashing light.

## Lyrics vanish in caves

With the Arc and Lines layouts, and **Hide in caves** (Display tab) off, the lyrics stay visible underground when **See through blocks** (Look tab) is on, when **Draw on top** (Look tab) is on **Always**, or, on **Auto**, when **Show underground too** (Display tab) is on. **Hide in caves** hides them on purpose when there is no open sky above you. See [the FAQ](FAQ.md#why-dont-i-see-lyrics-in-caves) for more.

## Shaders make the lyrics dim

Shader packs darken the sky and draw clouds and fog over it. With the Arc or Lines layout, open the settings, go to **Look** and set **Draw on top** to **Always**. Then the lyrics are drawn on top of the finished picture, so shaders, clouds, rain and fog can't dim them.

**Draw on top** only shows with the Arc and Lines layouts. **Shadow** shows with Lines, and with Arc when **Depth** is off. The World layout (it has **Soft edges** instead of Shadow) draws its words in the world itself, except with a shader pack on: while **Draw on top** is on **Auto** (the value is kept from Arc and Lines), its words are drawn on top of the finished picture, so the pack can't wash them out, and hills and blocks no longer hide them. With F1 (HUD hidden) they stay in the world.

On **Auto** (the starting setting), the mod already draws Arc and Lines on top when a shader pack is on, when **See through blocks** is on, when it rains and you are out in the open, or when you are in a cave or under a roof (with **Show underground too** on; with it off, the roof or the rock over you hides the lyrics, rain or not). **Never** keeps the lyrics inside the world, so hills and buildings can hide them.

In bright daytime without shaders, keep **Shadow** on (Look tab, on at first). It gives the words a dark edge that makes them easier to read against a pale sky. In the Arc layout, **Shadow** only shows when **Depth** is off, because Depth already gives the letters a solid edge.

## Replay Mod and Flashback recordings

The mod draws the lyrics and the night sky live, from whatever is playing on your PC at the moment you watch or render the replay. It does not remember the song that played while you recorded, and it doesn't know a replay is running. The sky animation runs on real time, so a slowed down or sped up replay doesn't slow the lyrics or the sky.

If the video shows the wrong lyrics, or lyrics you didn't want:

- Turn the lyrics off before you render: press your "Show or hide lyrics" key (it has no key at first; set one under **Options → Controls → Key Binds → Beli's SkyLyrics**), or use the **Lyrics** switch in the settings.
- Or pause your music before you render.
- To have lyrics in the video, start the same song from the beginning right when the render starts.

## Distant Horizons

If you use Distant Horizons and see a painted night sky shape in front of far-away mountains or other distant terrain, that may be this mod. The painted sky is drawn at one set distance from you (at most 110 blocks, or just short of the fog for the sky-wide shapes), so terrain farther away than that can end up behind it. It could happen with **Synthwave** (its sun and sky reach the horizon), **Moonlight** (its low clouds drift round the horizon), **Eclipse** (the sun sits low) and **Comet** (the head sits low). You can try:

- On the **Look** tab, set **Night sky** to **Aurora**, **Nebula**, **Aurora + nebula** or **Galaxy**. Their shapes sit higher up in the sky.
- Or set **Night sky** to **Off**.

## Lyrics trail behind when I turn (Exordium)

Exordium redraws the HUD less often than the game draws frames, and the lyrics are drawn as part of the HUD, so they can lag behind your camera. Turn off Exordium's HUD buffering (in Exordium's own settings) and they follow smoothly again. The game log says the same when Exordium is installed.

## The top bar covers another mod's info (Jade, WTHIT, a minimap)

Since 0.9.0, with Jade or WTHIT installed, the top bar moves down below their block panel while you look at a block, and goes back up when the panel goes away, the same way it does for boss bars. On an older version the song bar sits at the top centre, where Jade and WTHIT show what you're looking at, and covers it.

A wide bar can still reach a minimap in the top right corner. On the **Display** tab, set **Bar position** to **Bottom** (it sits just above the hotbar), or make it smaller with **Bar size**, or turn off **Clock**, **Ping** and **FPS** to make it narrower.

## The Record card moves or fades

The **Record card** steps out of the way of other things on screen. On the right it moves above or below the scoreboard sidebar, and fades if there is no room. In the bottom right it moves up above the subtitles while some show. While the chat is open, both bottom cards sit above its text box, and a card fades while the chat's messages cover it: in the bottom left most often, and in the other corners too in a small window or at a big GUI scale (not when chat is set to Hidden). A card in a top corner moves down below your potion effect icons when they reach it, and below recipe and advancement pop-ups while they show (it goes back up when they are gone). A card in a top corner hides while the debug screen (F3) is open. A card in a bottom corner hides only while F3's text or one of F3's charts along the bottom of the screen reaches it (on a small window or at a big GUI scale, say). On Minecraft 26.3, where the debug options (F3 + F6) give F3 a **GUI Scale** of its own (on Auto, smaller than the rest of the game), the card goes by the size F3 is really drawn at. On Minecraft 1.21.9 and later, F3 lines you set to show always (in the debug options, F3 + F6) push a card in a top corner down below them, and it hides when they reach too far down. This is on purpose; it comes back when the other thing goes away.

## The top bar and the player list (Tab)

While you hold **Tab** on a server, the top bar and a **Record card** in a top corner fade out so the player list shows clearly, and they come back when you let go. They also fade while the chat is open or you sleep. A bar at the bottom stays. The same happens while the debug screen (F3) is open, except that a bar at the bottom hides too while F3's text or one of its charts reaches it (on 26.3 at the size F3 is really drawn at, which its own **GUI Scale** can make smaller). On Minecraft 1.21.9 and later, F3 lines you set to show always move the top bar down below them instead (it hides when they reach too far down). When you pause with F3 + Esc, a top bar at the top steps down under the "Game Paused" text the game draws there and goes back up when the game goes on; with the pause menu (Esc) or chat open it stays where it is.

## Spotify sign-in doesn't start

- **"Paste your Client ID first"** (under **Account** in the **Spotify account** card on the **Music** tab): **Sign in** needs your Spotify app's Client ID. Press **Paste** next to **Client ID**. Steps are in the [FAQ](FAQ.md#can-it-follow-spotify-on-my-phone-or-another-computer).
- **"Spotify sign-in needs port ... but another program is using it"**: close the other program or Minecraft game that holds that port (often a second game with SkyLyrics), then press **Sign in** again. The red line goes away when you press **Sign in** or **Sign out**.
- **"Can't reach the internet or Spotify"**: your internet (or Spotify) isn't answering. Check that a web page opens, then try again.
- **"Spotify no longer accepts your Client ID, check it and sign in again"**: your Spotify app was deleted or reset, so you are signed out. Check the Client ID in your app on the Spotify dashboard (or make a new app), paste it, and press **Sign in**.
- **"Sign-in timed out"**: the Spotify page in your browser wasn't answered within 5 minutes. Press **Sign in** again.
- **"If Spotify shows INVALID_CLIENT, check the Client ID and that your app has the Redirect URI above, exactly as shown"**: the Music tab says this while the Spotify page is open in your browser. If that page says INVALID_CLIENT ("Invalid redirect URI", say), Spotify never sends you back to the game. On the Spotify dashboard, check that your app's Client ID is the one you pasted and that the app has the Redirect URI exactly as the settings show it (press **Copy** next to **Redirect URI** and paste it again). Then press **Cancel** and **Sign in** again.
- **Spotify is busy**: when Spotify says there are too many requests, the mod waits as long as Spotify asks before trying again. Usually no message shows; if it happens while you sign in or the sign-in is renewed, it says "Spotify is getting too many requests, wait a moment". There is nothing for you to do but wait.
- **"Spotify is having problems right now"**: Spotify's own servers are failing. The mod keeps trying by itself; to sign in, press **Sign in** again a little later.
- **"Sign-in failed: Something went wrong, try again"**: Spotify didn't take this sign-in, or sent an answer the mod couldn't read. Press **Sign in** again. What Spotify said is in the game log, which helps if you [ask for help](#still-stuck).

## Spotify Web: play/pause or the song library doesn't work

- **An ad, or nothing on the bar.** Spotify doesn't tell apps the name of an ad (or of what it calls "unknown"), so the bar shows nothing while one plays. The play/pause key still pauses it, and the song after it shows within about a second.
- **Play after Spotify sat paused a while.** Spotify then no longer counts any device as in use. The play/pause key (and **Play** in the song library) starts the music again on your computer, or on another device Spotify lists. If no Spotify app is open on any device, open one first.
- **"Spotify is getting too many requests, wait a moment"** or **"Spotify is having problems right now"** in the song library: Spotify is busy or failing on its side. Wait a little, then press **Try again**.

## The mod says a new version is out, but won't install it

**What the three choices do.** Under **About → Updates**: **Install** downloads a new version by itself (you restart Minecraft to use it), **Tell me** only says that a new version is out ("SkyLyrics … is out, get it from the GitHub page") and downloads nothing, and **Off** never looks. **Install** also only tells you, instead of downloading, when the SkyLyrics file in `mods` is a link to a file somewhere else, when a packwiz modpack, the CurseForge app or a Prism modpack instance keeps the file (below), and on Windows when the path to the `mods` folder is very long. So "is out" without "downloaded" doesn't always mean something broke.

**It needs something newer.** If the pop-up says "SkyLyrics 0.9.0 needs Fabric API 0.137.0 or newer" (or a newer Minecraft, Fabric Loader or Java, and "Update Minecraft to get it" below it), the new version wouldn't start on what you have, so the mod doesn't install it and your working version stays. Update what it names (Fabric API, say) and the next start installs the new SkyLyrics. Until then the mod remembers the refusal, so it doesn't download the same update again on every start; a newer release, or updating Fabric API, Fabric Loader, Minecraft or Java, makes it check again. The mod only ever fetches the jar for the Minecraft version you are on, so for a newer Minecraft you need the SkyLyrics jar for that version from the [Releases page](https://github.com/arbelonson-source/belis-skylyrics/releases). Only **Install** checks this; **Tell me** just says the version is out. Updating from 0.8.0, which can't check this yet, Minecraft may ask for a newer Fabric API after the restart: install the one it names.

**Windows.** The update is swapped in when you close the game, with a small PowerShell script. Any user name or folder name works: accents, Hebrew, Cyrillic, spaces, & and ’ included. The old version stays in place until the new one takes its place in one step, so a power cut or a crash while the update goes in leaves you with the old version or the new one, never without the mod; cut off half way, the old version keeps working and the next start finishes the update. It also goes in on school and work PCs where PowerShell is locked down (Constrained Language Mode). There the swap works the older way, so a power cut at that very moment can still leave no SkyLyrics jar: download it again from the Releases page. If the path to your `mods` folder is very long (about 190 characters or more), the swap can't handle it, so the mod doesn't download the update and only tells you it is out. If the new version isn't there after you close and restart the game, download the new jar for your Minecraft version from the Releases page, put it in your `mods` folder and delete the old SkyLyrics jar. You can also set **About → Updates** to **Tell me** if you only want the notice.

Other reasons for the notice: the download failed (a slow connection, say; one that stops halfway is given up after 5 minutes and the unfinished file is removed from your `mods` folder), or it wasn't accepted. The mod only uses a download from its own GitHub releases, only if it is Beli's SkyLyrics in the version it expected, and refuses one over 20 MB.

**The mod file is a link.** If the SkyLyrics file in your `mods` folder is a link to a file somewhere else (Nix and GNU Stow do this), the mod still tells you about the new version, but it can't replace the file. Download the new jar from the Releases page and swap it in yourself.

If you launch with a launcher that links the `mods` or instance folder to somewhere else, updates still work.

**A packwiz modpack.** If SkyLyrics came with a modpack that packwiz keeps up to date each time you press Play (the pack's `packwiz.json` lists the SkyLyrics file), **Install** acts like **Tell me** and the mod only tells you about a new version: the pack's installer would put the old jar back next to the new one. The pack's maker updates SkyLyrics in the pack. This also works when the pack's `mods` folder is a link to another place, or SkyLyrics sits in a folder inside `mods`. If you added SkyLyrics to the pack yourself, it still updates itself.

**A CurseForge app or Prism modpack.** If the CurseForge app, or a Prism (or MultiMC) instance made from a modpack, lists the SkyLyrics file among the mods it installed, **Install** acts like **Tell me** in the same way, because updating or repairing the pack would put the old jar back. This includes a CurseForge modpack installed through Prism. A SkyLyrics jar you put in `mods` by hand, which the launcher doesn't list, still updates itself.

## Settings or Spotify sign-in not saved on Windows

Antivirus, OneDrive or the Windows search indexer sometimes hold a file open for a moment. The mod tries again for up to about a second before giving up, for the settings, the Spotify sign-in, saved album covers and the Windows music reader's helper file. When the game starts, it also tries reading the settings and the Spotify sign-in again, so you don't start signed out of Spotify because the file was held. If a setting still won't stick, update to the newest version first.

## Two Minecraft games open at once

Two games can share one Minecraft folder (two instances, or a game and a test copy). When one saves its settings or song timings it keeps what the other changed, so they don't undo each other. This also works across Minecraft versions: running two Minecraft versions of the mod on the same folder doesn't wipe the settings the other one saved, and your per-song timings are kept. Going back to SkyLyrics 0.8.0 keeps your per-song timings too, but 0.8.0 and older versions don't know the settings added after 0.8.0: once one of them saves (when you change something in it), those settings are back at their defaults when you update again. They share one Spotify sign-in: when both renew it at the same moment, the second waits briefly for the first one's new sign-in.

Both can update SkyLyrics too. When both install the same update, both say it is downloaded and to restart Minecraft. When a new version came out between their update checks, so each got a different one, the second leaves the first one's jar in place instead of adding its own next to it (Minecraft won't start with two), and a later start updates to the newest.

## Hebrew or Arabic looks wrong

- **Boxes in the lyrics.** Invisible left-to-right or right-to-left marks in copied lyrics no longer show as small boxes in the sky, the top bar or the **Record card**. They still set the word order. Hidden codes that force a direction on a whole line (copied from some websites) are removed, so the line no longer shows backwards.
- **Numbers with the game in Hebrew or Arabic.** The **Record card**'s time left reads "-2:35", and the **Height**, **Distance** and **Size** sliders read the right way round ("-10°", "0.50×"). If you still see one the other way round, update to the newest version.
- **Lines missing from a lyrics file.** A Hebrew, Arabic or Persian lyrics file that puts an invisible direction mark in front of each line (as some editors and websites do) no longer loses those lines. A line with only such a mark (or a mark and a ♪) is a pause in the singing.
- **A gap or "…" after an Arabic song name.** A song name or artist written in Arabic presentation forms (as older tag editors and some web pages write Arabic) is measured the way it is drawn, joined, so the top bar and the **Record card** no longer leave a gap before the "·" or cut a name that fits.
- **Typing in a search box.** A Hebrew or Arabic search in the settings or the song library stays still while you type. The blinking "_" sits at the left end of the words, where the next letter appears.

## Very long words and fast lyrics

- **A very long word or web address in the top bar** shows its start while it is sung, not its end.
- **A line too tall for the screen** (a long line at a big **Size**, with a low FOV or in a narrow window, cut into many rows) scrolls to the words being sung in **Arc** and **Lines**: it starts with its first row at the top of the screen and ends with its last row at the bottom.
- **A word too wide for the screen** in the **Arc** layout (a very long word at a big **Size**, or a long stretch of Thai, which has no spaces between its words) is drawn smaller so it fits.
- **Fast lyrics (rap).** In **World** and **Arc**, all the words of a short, quick line now show: World lets the last words out before the next line takes over, and Arc fades in the words not yet out as the line leaves. In **Lines** and **Arc**, a line shorter than the move to the next one (under about half a second) finishes moving in before the next one comes, so the lines no longer jump with **Rise** or vanish half way with **Fade**, **Pop** and **Slide**.

## Opening the settings

- Press **J** while playing (not while another menu is open).
- If J does nothing, another mod may use the same key. Check **Options → Controls → Key Binds → Beli's SkyLyrics → Open settings** and pick a free key.
- With [Mod Menu](https://modrinth.com/mod/modmenu) installed you can also open them from the **Mods** list: select Beli's SkyLyrics and click its settings button.

## A pop-up says "Something went wrong, try again"

The mod hit an error in the settings, the song library or the welcome tour. Instead of closing Minecraft with a crash report, that screen closes, back to the game or the screen you came from, and this pop-up shows, with "Beli's SkyLyrics" or "Song library" above it. Settings you changed before the error are saved as usual. You can open the screen again (**J** or **N**); the tour doesn't open again until you restart the game. If a screen it opened was in front (Minecraft's **Key Binds**, say), that one stays open, and the settings or the library work as usual when you go back to them.

Errors while drawing don't end the game either: if one comes while the mod draws the lyrics, the top bar, the **Record card**, the night sky or your hat, that part pauses for about 5 seconds and then tries again. This holds on every Minecraft version, for the night sky and the hat on 1.21.9 and newer too.

Either way it is a bug in the mod. The game log (`logs/latest.log` in your Minecraft folder) has a line starting with "Error in" (such as "Error in the settings" or "Error in sky effects") with the details. Please [report it](#still-stuck) with the log, and say what you were doing.

"Sign-in failed: Something went wrong, try again" on the **Music** tab is something else, about Spotify: see [Spotify sign-in doesn't start](#spotify-sign-in-doesnt-start).

## Where the files are

Everything is inside your Minecraft folder:

| What | Where |
| --- | --- |
| Settings | `config/skylyrics.json` |
| Saved lyrics | `.cache/skylyrics/` |
| Recently heard list | `.cache/skylyrics/heard.json` |
| Spotify Web sign-in | `.cache/skylyrics/spotify-login.json` |

Your Minecraft folder is:

- **Official launcher on Linux:** `~/.minecraft` (`~` is your home folder; folders starting with a dot are hidden, press Ctrl+H in the file manager to see them).
- **Official launcher on Windows:** `%appdata%\.minecraft`. Paste that into the File Explorer address bar and press Enter.
- **Official launcher on macOS:** `~/Library/Application Support/minecraft`. In Finder, choose **Go → Go to Folder…**, paste that and press Return.
- **Prism Launcher:** right-click the instance and choose **Folder**. The `config` folder and the hidden `.cache` folder are inside.

To start over with all settings, use **Reset all** at the bottom of the settings screen: click it, then click again within 3 seconds while it says "Click again to reset" (a double-click counts as one click, and holding Enter or Space down counts as one press). It keeps your finished intro tour, your update choice, your Spotify app id (Client ID), your per-song timings and your recent searches. Or close Minecraft and delete `skylyrics.json`.

Deleting the `skylyrics` cache folder is safe, but it holds more than lyrics. The mod looks up the lyrics and covers again next time, the **Recently heard** list starts empty, and you are signed out of Spotify Web. Your per-song timing fixes are kept in the settings file, not in the cache.

## My settings went back to default, or the Recently heard list is empty

If the settings file has a value the mod can't read (a typo, or a value from another version), only that setting goes back to its default and the rest are kept. The mod keeps a copy of the file as `skylyrics.json.bad` next to it in the `config` folder, so nothing is lost. If the whole file is unreadable, the mod starts with the defaults and keeps the copy the same way. A comma left before a closing `}` (the usual slip when you take a line out by hand) is read past, so it no longer sends every setting back to its default. A settings file over 10 MB is far too big to be SkyLyrics' own (a broken tool or a disk error): it is not read, it is kept as `skylyrics.json.bad` the same way, the mod starts with the defaults, and the next save writes a fresh `skylyrics.json`.

The **Recently heard** list does the same: a damaged `heard.json` is kept as `heard.json.bad` in `.cache/skylyrics`, and one bad song in it no longer drops the others. A `heard.json` or `spotify-login.json` over 1 MB is too big to be ours: it is set aside the same way (as `.bad`), the game log says so, and the list starts empty or you are signed out of Spotify Web.

A wrongly typed value is fixed the next time the mod saves, so it doesn't make a new `.bad` copy every time you start the game. If the **Updates** value is the one that can't be read, or the whole file is damaged, **Updates** goes to **Tell me**, not **Install**, so a damaged file never turns automatic updates on; set it again under **About**.

If Windows, an antivirus or OneDrive holds the settings file when the game starts, the mod tries again. If it still can't read it, it leaves the file alone, doesn't save defaults over your settings, and doesn't check for updates in that game. It reads the file again a few times over the next minute or so, and your settings come back as soon as it can; if the file is still held after that, closing and reopening the game once the lock is gone gets them back. A half-written `.tmp` file next to the settings, the Spotify sign-in, the Recently heard list or the update memory (or next to the shared file your settings, sign-in or Recently heard list link to), or one left by the Windows music reader's helper, when the game was killed, is cleaned up on a later start, once it is a day old. So is one that 0.8.0 or older left behind, so an old copy of your Spotify sign-in doesn't stay on the disk after you update or sign out.

To get your old values back, close Minecraft and open the profile's `config` folder. Check the dates and contents of `skylyrics.json.bad` and any numbered copies, such as `skylyrics.json.bad.1`, to find the settings you want. The number is a backup slot, so use the dates and values to choose. Keep a copy of your current `skylyrics.json`. Then copy the values you need into it, or fix a copy of the damaged backup and save that copy as `skylyrics.json`. Start Minecraft again to load the restored settings.

A damaged file is copied to `.bad`; if a `.bad` already exists it is kept and the new copy goes to `.bad.1` to `.bad.9`, and only when all ten are taken is the oldest one replaced. The same damaged file is not copied twice. A file the mod can't open at all (for example because of its permissions) is moved aside instead, as `.bad`, or `.bad.1` to `.bad.9` when that name is taken, so no earlier copy is lost.

If your Minecraft folder can't be written to (a read-only folder, a full disk), your settings and the **Recently heard** list still change while you play, but they aren't saved, so the next start brings back what was saved last. The game log says so once: "Couldn't save settings" or "Couldn't save the recently heard songs".

## Still stuck?

Open a [SkyLyrics issue](https://github.com/arbelonson-source/belis-skylyrics/issues) and include:

- Your Minecraft and SkyLyrics versions, mod loader and operating system.
- What you did, what you expected, and what happened. For music or lyrics issues, include the player you use and what the **Music** tab shows under **Status** and **Lyrics**. For display issues, include the layout and shader pack if you use one.
- The relevant lines around the problem in `logs/latest.log` from the game folder for that launcher profile. Review the excerpt before posting. SkyLyrics filters private details in its own messages, and the same log also contains messages from Minecraft and other mods. Remove any private details you see, such as account names, local paths or sign-in codes.
