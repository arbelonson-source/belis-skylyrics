<!-- Marks to strip before release (each is a trailing *(...)* at the end of a bullet): *(seen in a test game)* = the change was seen working in a game, in a test game or in its pictures; *(tested only)* = unit tests only, nothing seen in a game; *(partly seen in a test game, the rest tested only)* = some of the bullet was seen, the rest only has tests. A bullet that only introduces sub-bullets has no mark, its sub-bullets carry them. -->

### Fixed

- **Lyric line lost behind an offset tag.** A line like `[offset:+500][00:12.00]words`, with the offset tag right in front of the time stamp, was dropped from the lyrics; it is shown now, and the offset still applies. *(tested only)*
- **Record card under the music pop-up.** On Minecraft 1.21.8 and later, a Record card in the top left corner now moves down below Minecraft's own "Now Playing" music pop-up while it shows, and back up when it slides away, instead of sitting on top of it. *(seen in a test game)*
- **Update that does not fit your game.** When an update is skipped because it needs another Minecraft version, the pop-up now says "Minecraft >=1.21.11 <1.22.0" instead of the made-up "Minecraft 1.21.11.x". *(tested only)*
- **Updates in a modpack with a linked mods folder.** A SkyLyrics brought by a packwiz modpack now also only tells you a new version is out when the mods folder is a link to another place, or the jar sits in a folder inside mods, instead of swapping its jar and getting the old one back from the pack. *(tested only)*
- **Updates in a CurseForge app or Prism modpack.** When the CurseForge app or a Prism modpack instance lists SkyLyrics' jar, SkyLyrics now only tells you a new version is out instead of swapping its jar and getting the old one back from the pack. *(tested only)*
