<!-- Marks to strip before release (each is a trailing *(...)* at the end of a bullet): *(seen in a test game)* = the change was seen working in a game, in a test game or in its pictures; *(tested only)* = unit tests only, nothing seen in a game; *(partly seen in a test game, the rest tested only)* = some of the bullet was seen, the rest only has tests. A bullet that only introduces sub-bullets has no mark, its sub-bullets carry them. -->

### Fixed

- **Updates in a modpack with a linked mods folder.** A SkyLyrics brought by a packwiz modpack now also only tells you a new version is out when the mods folder is a link to another place, or the jar sits in a folder inside mods, instead of swapping its jar and getting the old one back from the pack. *(tested only)*
- **Updates in a CurseForge app or Prism modpack.** When the CurseForge app or a Prism modpack instance lists SkyLyrics' jar, SkyLyrics now only tells you a new version is out instead of swapping its jar and getting the old one back from the pack. *(tested only)*
