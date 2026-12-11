# NeoForge feasibility (Minecraft 1.21.11 only, this branch never lands)

## Summary (2026-12-08, queue item Q-G66)

**Verdict: a NeoForge port is much cheaper than "weeks".** The shared code compiles for NeoForge with only small, local
changes, and a 1.21.11 jar builds. The built jar has **never been run in a real install** (for the test games see
open point 1).

How far the goals got:

- (a) the NeoForge jar compiles: **yes** (`belis-skylyrics-0.9.0+1.21.11-neoforge.jar`, dbus-java nested inside).
- (b) the common code compiles for both loaders: **yes**. The shared tests pass on the NeoForge node (Q-O15, 2026-12-08):
  4,580 run, 25 skipped, none failing (how, under "Tests on the NeoForge node"). The updater's tests and the
  Fabric-only ones are left out there. The mixin test classes pass against NeoForge's patched Minecraft classes, so
  every mixin target exists.
- (c) entry point, sky and HUD drawing, key bindings through NeoForge events: **written and compiling** (see open point 1 for what was seen in a game).
- (d) the settings screen from the Mods list's Config button: **written and compiling** (see open point 1 for what was seen in a game).
- (e) Fabric build of all 9 versions: **green**, with main up to batch 240 merged in. `./gradlew build --continue`
  through remote.sh on builder-48gb (commit cbc90950, 2026-12-08 10:15, 12 min): all 9 Fabric versions (4,753 to 4,756
  tests each) and the NeoForge node, no failures. Fabric behaviour was not checked in a test game.

Refreshed 2026-12-10 (Q-G75): main up to batch 248 merged in (Minecraft 26.4, Japanese, Chinese and Korean, CJK line
breaks, the new test-game inputs). `./gradlew build` through remote.sh (commit 87812bcb): all 10 Fabric versions (4,770
to 4,774 tests each) and the NeoForge node (4,600), no failures. No NeoForge code had to change; the only gap was the
branch's own language line in the three new languages. The jar holds all 21. `-f lang=` and `-f new_player=true` work
with `-f loader=neoforge` (a new player gets no quick play). No test game since this merge.

Refreshed 2026-12-11 (Q-O35): main up to batch 258 merged in (CJK line breaks and Arc runs, controller navigation, the
Narrator with a controller, the test hook's pad commands, NetEase own-artist matching, the song clock fix) without
conflicts, and no NeoForge code had to change. The NeoForge build takes Modrinth's packages only from Modrinth, like the
Fabric one. `:1.21.11:build` and `:1.21.11-neoforge:build` passed (commit 163a257d): Fabric 4,859 tests (37 skipped),
NeoForge 33 in `test` and 4,655 in `plainTest` (26 skipped), none failing. No test game since this merge. Controlify has a
NeoForge 1.21.11 build (3.0.1), so the controller game can run here: `-f loader=neoforge -f extra_mods=controlify -f
new_player=true -f script=.github/checks/controller.txt`.

Controller keys (2026-12-11, Q-O39): in the NeoForge controller game Controlify 3.0.1 offered none of SkyLyrics' keys,
so no controller button could be given to them. Controlify's NeoForge jar saves the game's own key list when `Options`
is built, which on 1.21.11 NeoForge is after `RegisterKeyMappingsEvent`, so every mod's keys count as the game's own.
`neoforge/ControlifyKeys` takes SkyLyrics' keys out of that saved list at client setup. Unit tested only until the
controller game is run again. Controlify gives these actions ids like `fabric-key-binding-api-v1:key.skylyrics.library`.

Build structure: a second Stonecutter node `1.21.11-neoforge` with its own build script (details below). It was set up
within the first hour, so no fallback was needed.

Booting it (orchestrator): `gh workflow run screenshots.yml --ref feat/neoforgeQG66 -f version=1.21.11 -f
mod_ref=feat/neoforgeQG66 -f loader=neoforge` (the `--ref` must be this branch: it holds the changed game-check.sh).
Since Q-O16 (2026-12-08) it plays the **built jar in a real NeoForge client**: `.github/scripts/neoforge-client.py` runs
NeoForge's official installer (`--install-client`), fetches Mojang's libraries and assets, and starts the client on
Java 21 as a launcher does, with our jar in `mods` (alone unless `extra_mods` names others). It runs `.github/checks/neoforge-beta.txt` by default; that
file's top lines say what to look at in the pictures and the log. A private session bus is started, and the test hook's
`dbus` command connects to it, so the nested dbus-java is loaded and used. The old development run is gone.
Install and start line were tried on a builder up to (not including) starting the game.

What the jar holds for players: dbus-java-core and dbus-java-transport-native-unixsocket 5.2.2 under
`META-INF/jarjar/` (the same two libraries as the Fabric jar), `META-INF/neoforge.mods.toml`, the mixin config (no
refmap: 1.21.11 NeoForge runs under Mojang's names, which the code already uses), the licence. No access transformers.

GitHub's `build` workflow builds the NeoForge node too (`buildShard` takes every project, this one included). Its
tests passed on Linux on the builder; Windows and macOS have only GitHub's run to show. Should this branch ever land,
a failing NeoForge test would turn the whole `build` run red.

### Blockers and open points

1. A NeoForge development test game started and drew all three layouts (reported by the orchestrator, before the merge
   of main). The built jar in a real install has not been played yet: that is the run above.
2. Tests that start Minecraft's registries are picked for the loader by the words `Bootstrap.bootStrap()` in their
   source. A test that needs the loader some other way fails in `plainTest` with "There is no current FML Loader".
3. The updater is off on NeoForge (`Platform.UPDATES`), decided in Q-O17: the About tab's Updates card shows one line
   ("Your launcher or the mod page tells you about new versions.") instead of the Install / Tell me / Off choice, no
   check is started, and neoforge.mods.toml has no `updateJSONURL`, so NeoForge asks nothing either. The mod asks
   GitHub's latest release, which holds no NeoForge jar and release.yml attaches none. Once releases carry
   `belis-skylyrics-<version>+1.21.11-neoforge.jar`, "Tell me" alone is a small change (`UpdateCheck.pick` already
   matches that name); Install needs its own reading of neoforge.mods.toml and a swap proven on Windows.
4. Jade and WTHIT (Q-O18): hooked as on Fabric, so the top bar steps aside for their panels. NeoForge's Jade finds
   `JadeCompat` by its `@WailaPlugin` annotation, WTHIT reads the same `waila_plugins.json`. Compiled against Jade
   21.1.7 and WTHIT neo-18.3.0; not yet seen in a game. Mod Menu has no part here (the Mods list's Config button).
5. Attack key: NeoForge has no event with the click count; `InteractionKeyMappingTriggered` also fires while mining.
6. dbus-java inside NeoForge's jar-in-jar (module loading, its ServiceLoader transport) is not proven until the test
   game's "Linux music reader (dbus) works" line.
7. Sodium (0.8.15) and Iris (1.10.8) have NeoForge builds for 1.21.11; not yet seen in a game next to our jar. The
   mod calls neither: Iris is asked "is a shader pack in use" by reflection under the same mod id and class as on
   Fabric. Embeddium and Oculus have no 1.21.11 build on Modrinth. ImmediatelyFast and Exordium keep the same mod ids,
   so their rules apply as on Fabric. Test games: `-f loader=neoforge -f extra_mods=sodium,iris -f
   shaderpack=complementary-unbound -f script=.github/checks/shader-lyrics.txt`, and `-f extra_mods=jade` / `wthit` with
   `-f script=.github/checks/popular-mods.txt`.
8. src/neoforge is not run through Stonecutter. For more versions its code must move to where `//?` comments work.
9. Stonecutter trap found: the `.drawString(` to `.text(` swap runs backwards on any second 1.21.11 node and broke
   `LyricLine.text()`. Guarded by loader now; every other "only forwards" swap needs the same care per new node.

### Cost of a full port (estimate, helper-days; a judgement from this day, not a measurement)

NeoForge has builds for all 9 versions (newest: 21.1.268, 21.4.161, 21.5.101, 21.8.57, 21.10.64, 21.11.48, 26.1.2.130,
26.2.0.95, 26.3.0.119, checked on maven.neoforged.net).

| Area | Helper-days |
|---|---|
| Finish 1.21.11 (boot fixes, attack key, tests under the loader, jar in a real install) | 2 |
| 1.21.1 to 1.21.10 (older HUD and world-render events; 1.21.1 draws differently) | 3.5 |
| 26.1.2, 26.2, 26.3 | 2 |
| Updater for NeoForge jars | 1.5 |
| Jade, WTHIT, Sodium, Iris (hooked on 1.21.11; other versions) | 1 |
| CI matrix and test games (install NeoForge for real, 9 versions, look at pictures) | 2 |
| Release packaging (jar names, release.yml jar count, notes, README, store pages) | 1 |
| **Total** | **about 13 (10 to 17)** |

The ongoing cost is separate: every change would then have to hold on 18 jars instead of 9.

## Survey: every Fabric touch point (main at f8a07a38)

Code: 176 Java files in src/client, 16 in the mixin folder. 12 of them import Fabric.
Names are already Mojang's (`loomx.applyMojangMappings()`), so NeoForge sees the same class and method names: no
re-mapping of our code. Parchment only adds parameter names and is not needed.

| Kind | Where | What | NeoForge equivalent |
|---|---|---|---|
| Entry point | fabric.mod.json, SkyLyricsClient | 1 `client` entry | `@Mod(dist = CLIENT)` class |
| Lifecycle / tick | SkyLyricsClient | END_CLIENT_TICK (2), CLIENT_STOPPING | `ClientTickEvent.Post`, `GameShuttingDownEvent` |
| World join / leave | SkyLyricsClient | JOIN, DISCONNECT | `ClientPlayerNetworkEvent.LoggingIn` / `LoggingOut` |
| Attack key | SkyLyricsClient | ClientPreAttackCallback (gives the click count) | partial: `InputEvent.InteractionKeyMappingTriggered` (per attack, also while mining) |
| World drawing | SkyLyricsClient, LyricsRenderer, SkyEffects | 3 level render hooks + WorldRenderContext (matrices, submit collector) | `SubmitCustomGeometryEvent` and `RenderLevelStageEvent` |
| HUD | SkyLyricsClient | 3 HUD elements (lyrics first; bar and card after boss bars) | `RegisterGuiLayersEvent` |
| Player hat layer | SkyLyricsClient | LivingEntity render layer callback | `EntityRenderersEvent.AddLayers` |
| Title screen | SkyLyricsClient | ScreenEvents AFTER_INIT, afterRender, Screens.getButtons | `ScreenEvent.Init.Post`, `ScreenEvent.Render.Post`, `screen.children()` |
| Key bindings | SkyLyricsClient | 11 mappings, KeyBindingHelper (register, bound key) | `RegisterKeyMappingsEvent`, `KeyMapping.getKey()` |
| Config screen | ModMenuIntegration | Mod Menu entry | `IConfigScreenFactory` (built in, no extra mod) |
| Loader API | SkyLyricsConfig, SkyLyricsScreen, Updater, SkyLyricsClient, DevTestHook, TestHookSwitch, ScreenLayer, SkyLyricsMixinPlugin | config folder 1, game folder 5, mod version 3, mod loaded 3, dev environment 1, own jar 1 | FMLLoader / FMLPaths (all have one) |
| Version rules | update/Needs | Fabric `Version`, `VersionPredicate` | none; Maven version ranges are a different syntax |
| Updater | update/Updater, Refusal, UpdateCheck | reads fabric.mod.json from the downloaded jar, picks release jars by name, Quilt/Fabric mods-folder settings, Windows swap script greps fabric.mod.json | none: needs a NeoForge reading of neoforge.mods.toml and its own jar names |
| Mixins | skylyrics.client.mixins.json | 15 mixins + 1 plugin (list below) | Sponge Mixin and MixinExtras ship with NeoForge |
| Fabric impl | PaintedSkyType (<1.21.2 only) | FabricShaderProgram | `RegisterShadersEvent` (1.21.1 only) |
| Other mods | compat/JadeCompat, compat/WthitCompat | plugin entry points | Jade uses `@WailaPlugin` on NeoForge; WTHIT keeps a plugin json |
| Resources | assets/skylyrics (lang, fonts, shaders, textures) | plain resource pack | unchanged |
| Networking | none | the mod sends no packets | nothing to do |
| Access wideners | none | | nothing to do |
| Tests | src/test: 16 files mention Fabric (mostly Updater*, Needs*, ModManifestTest) | | need a NeoForge variant or must stay Fabric-only |

Mixin targets: BossHealthOverlay, ChatComponent, DebugScreenOverlay, FontTexture (2 mixins), GlyphStitcher, Gui (2),
LevelRenderer, Minecraft, NowPlayingToast, SubtitleOverlay and its Subtitle, ToastManager,
TrueTypeGlyphProvider$Glyph$1. NeoForge patches several of these classes, so each target has to be checked against the
patched jar, per version.

## Build structure

One Stonecutter tree, a second node `1.21.11-neoforge` (settings.gradle.kts) with its own build script
(build.neoforge.gradle.kts, ModDevGradle 2.0.149, NeoForge 21.11.48). Constants `fabric` / `neoforge` for `//?`
comments. Loader code and `neoforge.mods.toml` are in src/neoforge, which only that node reads. `util/Platform` holds
every question the mod asks its loader. build.gradle.kts (Fabric) is untouched; settings.gradle.kts,
stonecutter.gradle.kts and stonecutter.properties.toml gained the node. The neoforge jar is not copied to build/libs, so
release.yml would not pick it up.

## Tests on the NeoForge node

`:1.21.11-neoforge:check` (or `:test`) runs two tasks:

- `test`: the classes that call `Bootstrap.bootStrap()` (8 classes, 33 tests), with NeoForge's loader started by
  ModDevGradle's `unitTest`. NeoForge's own `SharedConstants` asks the loader a question as it loads, so they cannot run
  without it.
- `plainTest`: everything else (4,547 tests, 25 skipped), in a plain JVM like Fabric's. Putting all tests inside the
  loader broke 116 of them (its working folder, class loader and network settings are the game's).

`test` runs `plainTest` after it, so `--tests` on `test` finds only loader tests (add `-x :1.21.11-neoforge:plainTest`),
and on `plainTest` only the others. Results are in `build/test-results/test` and `build/test-results/plainTest`;
build.yml's report checks read both.
