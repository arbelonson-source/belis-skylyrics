# NeoForge feasibility (Minecraft 1.21.11 only, this branch never lands)

<!-- SUMMARY -->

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
every question the mod asks its loader. The Fabric build scripts are untouched.
