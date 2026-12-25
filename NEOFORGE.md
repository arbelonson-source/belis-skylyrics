# NeoForge beta (Minecraft 1.21.11 only)

## Summary (2026-12-24, queue item Q-G390)

**The 1.21.11 beta works in a real NeoForge install, and it holds everything on main up to batch 286. It is not released:
that is the owner's decision (D35).** Players get it as `belis-skylyrics-<version>+1.21.11-neoforge.jar`, with the two
dbus-java libraries for Linux players inside.

Seen in test games on 2026-12-24 (commit 60c9344d, the built jar in the `mods` folder of a real NeoForge 21.11.48 client, no
SkyLyrics error or warning in any log):

| What | Test game |
|---|---|
| Starts; Mods list with icon, version and a working Config button; J and N under "Beli's SkyLyrics" in Key Binds; Arc and Lines in the sky, the aurora, the top bar (below a boss bar too), the settings, the library, the title screen's lyrics, leaving and rejoining a world; the Linux music reader (dbus-java) loads | 51654927715 |
| The same script on commit d39485d5, with World by day and F3 added: the mod sees where F3's text is, and the bar at the bottom keeps clear of it | 51659226652 |
| With Jade: World, Lines, the Record card and F3; the top bar sits below Jade's block panel | 51656457710 |
| With Sodium 0.8.15, Iris 1.10.8 and the Complementary Unbound shader pack: Arc, Lines and World at night and at noon | 51656457702 |
| With Controlify, on a made-up controller: a new player's tour, then the settings and the library opened and used by its buttons alone (all 20 expected answers came) | 51656457679 |

Seen before the merge of batches 262 to 286 and not played again since: WTHIT (48037891246, 2026-12-08) and a new player's first
minute in Japanese (48473631885, 48707549385, 2026-12-10 and 11).

Tests on 2026-12-24: 5,629 on the NeoForge node, 26 skipped, none failing. Every shared test class runs there except the updater's,
the Fabric manifest's, the ones in `compat` and one that is for Minecraft 26.4 only.

What the merge of batches 262 to 286 needed: four small text conflicts (the 26.4.1 node, the start-language lines, the test
game's start command, comments). No NeoForge code had to change. Checked by hand against NeoForge's patched Minecraft:

- The start-language check (a "can't read your music player" pop-up waits until the player's language is loaded) sits outside
  the Fabric-only part of `onInitializeClient`, so NeoForge's entry point runs it too. The language is still Minecraft's
  built-in English at that moment (`RegisterKeyMappingsEvent`), as on Fabric.
- `DebugScreenOverlay.renderLines` and `LevelRenderer.renderLevel` have the arguments the mixins expect. The two new mixins do
  nothing on 1.21.11: `SubmitTextMixin` is empty there and the plugin leaves `DebugGroupContentsMixin` out.
- A NeoForge test game now notes its private display like a Fabric one, which a script's `xkey` needs (no NeoForge script uses it
  yet).

### Playing it in a test game

`gh workflow run screenshots.yml --ref feat/neoforgeG390 -f version=1.21.11 -f mod_ref=<commit> -f loader=neoforge -f
strict_log=true`. The `--ref` must be a branch that holds this file: main's workflow does not know `loader=neoforge`.
`.github/scripts/neoforge-client.py` runs NeoForge's official installer, fetches Mojang's libraries and assets, and starts the
client on Java 21 as a launcher does, with our jar in `mods` (alone unless `extra_mods` names others). It plays
`.github/checks/neoforge-beta.txt` by default; that file's top lines say what to look at. A private session bus is started, and
the test hook's `dbus` command connects to it, so the bundled dbus-java is really loaded. `lang`, `new_player`, `extra_mods` and
`shaderpack` work here too (a shader pack needs `extra_mods=sodium,iris`); `vanilla`, `vulkan` and `release_jar` do not apply.

What the jar holds: dbus-java-core and dbus-java-transport-native-unixsocket 5.2.2 under `META-INF/jarjar/` (the same two
libraries as the Fabric jar), `META-INF/neoforge.mods.toml`, the mixin config (no refmap: 1.21.11 NeoForge runs under Mojang's
names, which the code already uses), the licence. No access transformers.

### Before a beta can go out

1. The owner's go (D35).
   Also one test game on NeoForge 21.11.42, the oldest the jar now accepts (`mod.neoforge_min`): a throwaway branch with
   `deps.neoforge = "21.11.42"` plays it. Every game so far was on 21.11.48. By the sources nothing the mod uses differs: the same
   mod loader (10.0.36), the same bundled libraries, and only two patched Minecraft classes changed (ServerPlayer, TooltipFlag),
   neither of which the mod touches.
2. A release step: release.yml neither builds nor attaches the NeoForge jar (its count of ten Fabric jars is not disturbed by
   the extra node), the store pages and the README say Fabric and Quilt only, and there are no release notes for it.
   Its `./gradlew build` does build and test the NeoForge node, so a failure there stops the Fabric release too.
3. Windows and macOS: the tests run there, but no NeoForge game has been played on either.
4. A real song, and quitting the game: every test game so far played the demo song and was stopped from outside, so no lyrics
   lookup on the internet and no normal exit have been seen on NeoForge.

### Known limits, none of which stops a beta

1. The updater is off on NeoForge (`Platform.UPDATES`), decided in Q-O17: the About tab's Updates card shows one line ("Your
   launcher or the mod page tells you about new versions.") instead of the Install / Tell me / Off choice, no check is started,
   and neoforge.mods.toml has no `updateJSONURL`, so NeoForge asks nothing either. Once releases carry the NeoForge jar, "Tell
   me" alone is a small change (`UpdateCheck.pick` already matches that name); Install needs its own reading of
   neoforge.mods.toml and a swap proven on Windows.
2. Attack key: `InteractionKeyMappingTriggered` also fires every tick while a block is being mined. `AttackPress` acts once per
   press, however many clicks a held key brings, so mining does not knock a World word again and again.
   Unlike Fabric's, it stays silent while the game itself ignores the click: for half a second after a swing at nothing (not in
   creative) and while rowing a boat, so quick second clicks at a World word do nothing then.
3. Tests that start Minecraft's registries are picked for the loader by the words `Bootstrap.bootStrap()` in their source. A
   test that needs the loader some other way fails in `plainTest` with "There is no current FML Loader".
4. src/neoforge is not run through Stonecutter. For more versions its code must move to where `//?` comments work.
5. Stonecutter trap: the `.drawString(` to `.text(` swap runs backwards on any second 1.21.11 node and broke
   `LyricLine.text()`. Guarded by loader now; every other "only forwards" swap needs the same care per new node.
6. The mod calls neither Sodium nor Iris: Iris is asked "is a shader pack in use" by reflection under the same mod id and class
   as on Fabric. Embeddium and Oculus had no 1.21.11 build on Modrinth. ImmediatelyFast and Exordium keep the same mod ids, so
   their rules apply as on Fabric. Mod Menu has no part here: NeoForge's Mods list has its own Config button.

### Cost of a full port (estimate, helper-days; a judgement from this day, not a measurement)

NeoForge has builds for all 9 versions (newest: 21.1.268, 21.4.161, 21.5.101, 21.8.57, 21.10.64, 21.11.48, 26.1.2.130,
26.2.0.95, 26.3.0.119, checked on maven.neoforged.net).

| Area | Helper-days |
|---|---|
| Finish 1.21.11 (done: boot fixes, tests under the loader, jar in a real install) | 0 |
| 1.21.1 to 1.21.10 (older HUD and world-render events; 1.21.1 draws differently) | 3.5 |
| 26.1.2, 26.2, 26.3 | 2 |
| Updater for NeoForge jars | 1.5 |
| Jade, WTHIT, Sodium, Iris (done on 1.21.11; other versions) | 1 |
| CI matrix and test games (install NeoForge for real, 9 versions, look at pictures) | 2 |
| Release packaging (jar names, release.yml jar count, notes, README, store pages) | 1 |
| **Total** | **about 11 (8 to 15)** |

The estimate is from 2026-12-08; Minecraft 26.4 has come since and is not in it. The ongoing cost is separate: every change
would then have to hold on two jars per Minecraft version instead of one.

## Survey: every Fabric touch point (2026-12-08, main at f8a07a38)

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

- `test`: the classes that call `Bootstrap.bootStrap()` (10 classes, 58 tests), with NeoForge's loader started by
  ModDevGradle's `unitTest`. NeoForge's own `SharedConstants` asks the loader a question as it loads, so they cannot run
  without it.
- `plainTest`: everything else (595 classes, 5,571 tests, 26 skipped), in a plain JVM like Fabric's. Putting all tests inside the
  loader broke 116 of them (its working folder, class loader and network settings are the game's).

`test` runs `plainTest` after it, so `--tests` on `test` finds only loader tests (add `-x :1.21.11-neoforge:plainTest`),
and on `plainTest` only the others. Results are in `build/test-results/test` and `build/test-results/plainTest`;
build.yml's report checks read both.
