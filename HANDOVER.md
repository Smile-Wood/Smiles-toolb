# Smile's toolb — Developer handover

[中文文档](HANDOVER.zh-CN.md)

This document is for developers taking over the project: architecture, subsystem
internals, build/release flow, the in-game verification checklist, and known limits.
User-facing facts are in the [README](README.md).

Current state: **Minecraft 1.21.1 only** (Stonecutter single node, other version
nodes archived in `archived-versions/`), mod version **1.0.37**, prerequisite
library **Smile's Lib Box 1.0.28** (`>=1.0.28`). The former combat features (armor
lock, heavy slam, gliding, …) have been removed entirely.

## 1. Architecture overview

### 1.1 Module layout

Loom `splitEnvironmentSourceSets()`: code lives in `src/main` (the `ModInitializer`,
only logs one line and exposes `configDir()`) and `src/client` (everything else).
The version node lives in `versions/1.21.1/` with its own `gradle.properties`;
`build.gradle` is applied per node by Stonecutter (`stonecutter.active "1.21.1"`).

Client packages under `src/client/java/smile_toolb/client/`:

| Package | Contents |
| --- | --- |
| `config/` | `SmileConfig` (POJO + Gson, `config/smile_toolb/tts.json`), `SmileToolbConfig` (builds the `ConfigSpec`) |
| `tts/` | `TtsEngine` (PowerShell helper process), `SystemNarrator` (replaces vanilla narrator), `EdgeTtsClient` / `EdgeToken` (online synthesis), `VoiceRegistry` / `VoiceInfo` (voice lists + `voices.json` cache) |
| `chat/` | `ChatDraftStore` (draft persistence, `~/.smile_toolb/chat-drafts.json`) |
| `dummy/` | `DummySpawner` (Carpet `/player` command queue, `~/.smile_toolb/dummies.json`) |
| `hud/` | `BarFeatureDetector`, `ContextualBarController`, `BackportBridge`, `BackportBarLink`, `ModLinks` (status-bar control + third-party hook bus) |
| `compat/` | `InputEvents`, `ChatDraftEvents`, `ExitKeys` — plain-Java event buses between mixins and business logic |
| `mixin/` | The mod's own injection points (see 1.3) |
| `ui/` | `VoiceSelectScreen`, `ExitKeyScreen` — standalone screens built on the library's `UiScreen` interface |
| `integration/` | `ModMenuIntegration` — a `java.lang.reflect.Proxy` over Mod Menu's `ConfigScreenFactory` so no `Screen` type appears in this jar's constant pool |

Entry points (`fabric.mod.json`):

- `main`: `smile_toolb.SmileSToolb` — logs `Smile's toolb 已加载`.
- `client`: `smile_toolb.client.SmileSToolbClient` — all registration is deferred via
  `Ui.whenReady(...)`, because Fabric does not guarantee the library's client entry
  runs first; registering against an unready backend silently drops key bindings.
- `modmenu`: `smile_toolb.client.integration.ModMenuIntegration` — lazily resolved by
  the Loader, so Mod Menu is only a `suggests` dependency (compileOnly in Gradle).

### 1.2 Responsibility boundary with Smile's Lib Box

- **Config screen rendering is in the library.** The mod only produces a
  `ConfigSpec` (pages/rows/value readers-writers, `SmileToolbConfig.build()`); the
  library's `ConfigScreen` renders it with vanilla widgets — buttons, sliders,
  scrollbar, per-row `重置`, tooltips, number fields, `requires(...)` dependency
  gating. The mod does **not** depend on MaLiLib or any other GUI library.
- **Injection points bound to MC signatures are in the mod.** Chat draft, exit keys
  and the narrator factory are compiled against 1.21.1's method signatures in
  `client/mixin/`. That is exactly why the mod is locked to a single version while
  the library stays multi-version (1.20.1 – 26.2).
- **Business logic is plain Java** (`ExitKeys`, `BackportBarLink`, `ChatDraftStore`,
  `DummySpawner`), talking to the game only through the library's `Ui` facade and the
  `compat` event buses. Loosely-coupled third-party hooks travel over the `ModLinks`
  string-hook bus; the mixin class only dispatches, the rules live in a normal class.
- Note: the 1.21.9 native contextual-bar path has been deleted. On 1.21.1 the only
  *managed* status-bar path is the VanillaBackport adaptation (see 2.5);
  `BarFeatureDetector` still distinguishes kinds, but its `VANILLA` branch cannot
  trigger on 1.21.1.

### 1.3 Mixin inventory

`smile_toolb.client.mixins.json` (`required: true`, `defaultRequire: 1`):

| Mixin | Target | Behaviour |
| --- | --- | --- |
| `NarratorFactoryMixin` | `com.mojang.text2speech.Narrator#getNarrator` @ RETURN | Replaces the return value with `SystemNarrator.wrap(...)` (Windows only). Injecting the factory instead of `GameNarrator` keeps the vanilla narrator state machine untouched; this interface has been stable since 1.13. |
| `ScreenKeyMixin` | `Screen#keyPressed(int,int,int)` @ HEAD, cancellable | Forwards to `InputEvents.dispatchScreenKey`; `true` consumes the key. |
| `MouseMixin` | `MouseHandler#onPress(long,int,int,int)` @ HEAD, cancellable | Forwards to `InputEvents.dispatchMouseButton`; `true` swallows the click. |
| `ChatDraftMixin` | `ChatScreen#init` @ TAIL (restore), `#onClose` @ HEAD (capture, `require=0`), `#removed` @ HEAD (capture, fallback), `#handleChatInput(String,Z)` @ HEAD (`require=0`, submit tracking) | See 2.3. |

`smile_toolb.backport.mixins.json` (`required: false`, `defaultRequire: 0`, gated by
`BackportMixinPlugin`, which extends the library's `SoftTargetMixinPlugin` with
`modId = vanillabackport` and a marker class):

| Mixin | Target | Behaviour |
| --- | --- | --- |
| `VanillaBackportBarMixin` | `com.blackgear.vanillabackport.client.api.modules.waypoints.LocatorBarRenderer#shouldSkipRendering()Z` @ RETURN, `remap = false` | Thin dispatch only: `ModLinks.dispatchBoolean("vanillabackport.locator_bar.skip", original)`. Because the target class is not `net.minecraft.*`, this class needs no remapping and survives namespace changes. The `HOOK` string must match `BackportBarLink.HOOK` exactly. |

No refmap is needed: this Loom version remaps mixin bytecode directly during
`remapJar`, so sources are written with official (Mojang) names.

### 1.4 Key classes and files

- `SmileConfig` — lazy-loaded on first access (the narrator is constructed during
  `Minecraft` init, before entrypoints run). `sanitized()` clamps every numeric field
  and migrates the legacy GLFW `exitKeyCodes` list to key names.
- `SmileToolbConfig` — two pages: **Narrator** (6 rows + voice-picker / preview
  footers) and **Misc** (status bar, chat drafts, dummies, exit keys; the two
  status-bar rows are added only when `BarFeatureDetector` finds a locator source).
- `ModLinks` — string-hook bus (`onOverride` / `dispatchBoolean` …). Callback
  exceptions are isolated; multiple mods can register the same hook (first override
  wins).

## 2. Subsystems

### 2.1 TTS engine selection and fallback

- Local synthesis runs in a **persistent PowerShell helper process**
  (`narrator_helper.ps1`, extracted from jar resources into
  `config/smile_toolb/` on every start). OneCore (WinRT, Natural HD etc.) and SAPI5
  live in two incompatible Windows speech stacks, and the JVM has no bindings for
  either — hence the subprocess, driven over stdin/stdout.
- Protocol: line-based, tab-separated, all free text Base64-encoded.
  `SPEAK <seq> <voiceId> <rate> <volume> <text>` / `STOP` / `LIST` / `PING` / `QUIT`
  → `READY`, `ENGINE <name> <ok> <msg>`, `HINT <msg>`,
  `VOICE <n> <id> <name> <gender> <lang> <online> <engine>`, `VOICES_END`,
  `SPOKEN`, `PLAYING`, `ERR`.
- **Never silent:** `SystemNarrator.onSay` falls back to the wrapped vanilla narrator
  whenever the engine is disabled, not ready, or synthesis fails
  (`TtsEngine.speak` returns false). Edge synthesis failure also re-sends the same
  text to the local engine. Three consecutive failures mark the engine unusable
  (`isUsable()`); it retries with an 8 s cooldown, and saving the config or opening
  the config screen forces an immediate retry.
- Rate/volume/max-chars travel with each `SPEAK`; voice and switch changes apply via
  `TtsEngine.applyConfig()` without restarting the process or the game.
- Spoken text is sanitized in `SystemNarrator.sanitize`: `§` formatting codes and
  control characters are removed, whitespace collapsed, and the text truncated to
  `maxChars` (0 = unlimited).

### 2.2 Online voices (Edge)

- `EdgeTtsClient` speaks to the Edge read-aloud WebSocket from Java
  (`java.net.http.WebSocket`): handshake URL carries a `Sec-MS-GEC` token computed in
  `EdgeToken`; `speech.config` then SSML; audio comes back as binary frames
  (first 2 bytes of the frame header = header length); `Path:turn.end` ends the job.
- Synthesized MP3 files are written to `config/smile_toolb/cache/edge_<seq>.mp3` and
  handed to the helper process for playback (its WinRT player also honours `STOP`).
  Older files are deleted lazily (`seq - 3`) because the player may still hold them.
- Only the newest pending job is kept (`edgeJob` single slot): when chat is busy,
  stale messages are dropped instead of queued — a narrator should stay current.
- The voice list is fetched per primary game language (`zh_cn` → `zh`). The service
  is unofficial; any failure just disables online voices and keeps local ones.
- `VoiceRegistry` merges local (helper enumeration) and online lists, replacing each
  list wholesale so the render thread never sees an empty intermediate state, and
  caches both into `config/smile_toolb/voices.json` for offline starts.

### 2.3 Chat drafts

- Capture timing: `ChatScreen#onClose` @ HEAD captures first (1.21.1's `onClose`
  clears the box before `removed()` runs, so an early capture keeps the original
  text); `removed()` @ HEAD is the fallback for disconnects / kicks, which never go
  through `onClose`. A `@Unique` flag makes each opening persist at most once.
- **Sent messages must not persist.** Vanilla `handleChatInput` sends the packet but
  leaves the `EditBox` filled; the following `setScreen(null)` then triggers
  `removed()`, which would store the just-sent line as a draft. The mixin therefore
  records the submitted text at `handleChatInput` HEAD — only when the argument
  equals the box content, so commands sent by other mods (macros) do not clear the
  player's own draft — and skips persistence when the closing text matches.
- Storage (`ChatDraftStore`): key is the connection address
  (`Ui.serverAddress()`), normalized to lowercase with a trailing `:25565` stripped;
  deliberately in `~/.smile_toolb/chat-drafts.json` (user home, not gameDir) so a
  different launcher / game directory reads the same file. Writes are temp-file +
  atomic move; reads re-read the disk every time so two running clients see each
  other's updates; the file is deleted once no valid drafts remain. A 400 ms grace
  window ignores a "clear" immediately following a save (the double
  `onClose`/`removed` callback reads an already-cleared box).
- TTL (60–3600 s, default 600) is checked on read; expired entries are purged.

### 2.4 Quick dummies

- Everything is Carpet's `/player` command sent via `Ui.sendCommand` — plain packet
  send, never opens the chat. `Ui.hasCommand("player")` decides availability
  (Carpet installed, `commandPlayer` enabled, player authorised); without it the
  Misc page shows only a hint line, no buttons.
- Names are random `bot_xxxx`; removal sends `drop` then `kill` per dummy (twice the
  commands of summoning).
- **Send cadence:** commands queue through `DummySpawner.tick()`, one per
  `dummyIntervalTicks` (slider 1–100, default 10 ≈ 2 commands/s; override with
  `-Dsmile_toolb.dummyIntervalTicks=N`). Rationale: vanilla `disconnect.spam` /
  server `TickThrottler` is a token bucket around 20 commands/s; "one per tick"
  already drains it when client/server ticks misalign (measured).
- **Live list:** every 10 ticks the tab list is reconciled for names starting with
  `bot_` — the on-screen count and the removal targets come from this live list,
  not the disk file. The file `~/.smile_toolb/dummies.json` mirrors the reconciled
  list per connection address (again user home for cross-launcher continuity) so
  there is a clue before the tab list arrives. A non-empty list is only persisted
  after `SYNC_DELAY_TICKS` (100 ticks = 5 s) since join and after a 20-tick quiet
  period following a batch — otherwise not-yet-announced dummies would be pruned.
- **Join calibration:** on join the countdown starts; after 5 s the online list
  prunes records of dummies that no longer exist. If the tab list has not arrived
  (empty online list), calibration is skipped and records stay untouched.

### 2.5 Status bar control

- `BarFeatureDetector` (cached, computed once) decides whether the two status-bar
  switches appear at all: on 1.21.1 the realistic kinds are `VANILLA_BACKPORT`
  (VanillaBackport detected — managed), `API_BACKPORT` (some other mod ported the
  contextual-bar API — shown but *not* managed), `THIRD_PARTY` (heuristic: mod
  id/name contains "locator"/"waypoint", or id `wayfarer` — shown but not managed)
  and `NONE` (both switches hidden). Its log line
  `状态条特性检测：…` is the single entry point for debugging "why don't the
  switches show".
- `BackportBarLink` registers on the `ModLinks` hook and implements the rules:
  switch off → no intervention; on + advanced off → always skip the locator bar
  (fixed experience bar); advanced on → experience bar by default, locator bar
  while the player-list key (Tab) is held, charge bar when riding a *jumpable*
  mount with jump held (plus a 2.5 s grace after release,
  `ContextualBarController`). Guards: no intervention without waypoints
  (`BackportBridge.hasWaypoints()`, reflective read of VanillaBackport's
  `ClientWaypointManager`), with the mod's own switch off, or when the reflective
  parse fails (safe "do not intervene" values everywhere — a VanillaBackport update
  breaking internals only disables the feature, never crashes).
- Sitting on a boat / minecart / furniture chair must never yield an empty charge
  bar: charge-bar priority requires `Ui.hasJumpableVehicle()` (library-provided,
  interface-shape based), not just "has a vehicle".

### 2.6 Exit keys

`ExitKeys` registers two callbacks on the input buses: a screen key handler and a
mouse button handler. Both refuse to act while `ExitKeyScreen` itself is open (so
recording a side key doesn't close the settings screen), only fire on
`Ui.shouldCloseOnEsc(screen)` screens, and honour the master switch. Default list:
`key.mouse.4` (mouse back button — note `key.mouse.N` counts buttons from 1, so
GLFW button 3 = `key.mouse.4`). Unparsable or duplicate names in a hand-edited
`tts.json` are dropped silently at load.

## 3. Build and release

### 3.1 Local build

```bash
# 1. prerequisite library → mavenLocal (Gradle resolves it during configuration)
cd "../Smile's Lib Box" && ./gradlew :1.21.1:publishToMavenLocal
# 2. this mod
cd "../Smile's toolb" && ./gradlew :1.21.1:build      # or ./gradlew build
# 3. collapse the node jar into build/libs/smile_toolb-<version>.jar
python tools/build_release.py
# dev client (root project forwards to the node)
./gradlew :1.21.1:runClient
```

JDK 21+ (`deps.java_release=21`). `org.gradle.jvmargs=-Xmx4G` and
`-Dfabric.loom.ci=true` (skip sources remapping); parallel and configuration cache
are off on purpose. Version pins live in `versions/1.21.1/gradle.properties`:
loader 0.20.1, fabric-api 0.116.17+1.21.1, modmenu 11.0.5, libbox 1.0.28+1.21.1.

### 3.2 Tools

- `tools/build_release.py` — copies the node jar to `build/libs/`, verifies
  `fabric.mod.json` (`minecraft ~1.21.1`, `smile_libbox >=1.0.28`, no malilib
  residue) and reports the class file version.
- `tools/apply_pending.py` — installs `_mods_backup_smile/*.pending` staged jars
  into a live instance (jar files are locked by javaw while the game runs, so
  updates are staged and swapped after the game exits). Old same-prefix jars are
  moved to the backup dir; exits with code 2 if the game still holds a file.

### 3.3 CI

`.github/workflows/build.yml` (on push / pull_request): checkout, checkout the
library repo `Smile-Wood/Smiles-Lib-Box` into `.libbox`, gradle wrapper validation,
JDK 25 (microsoft), `./gradlew :1.21.1:publishToMavenLocal` in `.libbox`,
`./gradlew :1.21.1:build`, `python3 tools/build_release.py`, upload
`build/libs/*.jar` as artifacts.

### 3.4 Diagnostic switches

- `-Dsmile_toolb.selftest.open_config=true` (or env
  `SMILE_TOOLB_SELFTEST_OPEN_CONFIG=1`) — opens the config screen automatically on
  startup; `runClient` forwards this property.
- `-Dsmile_toolb.selftest.chat_draft=1` / `-Dsmile_toolb.selftest.dummy=1` — run the
  pure-Java self tests of the draft store / dummy records at startup.
- `-Dsmile_toolb.dummyIntervalTicks=N` — override the command interval.
- `-Dmixin.debug.verbose=true` / `-Dmixin.debug.export=true` — forwarded to the dev
  client for mixin debugging (exported classes can be decompiled to verify
  injections).
- Startup log lines worth grepping: `Smile's toolb 已加载`,
  `讲述人已切换到系统语音引擎`, `系统语音讲述人已初始化（启用=…，在线音色=…）`,
  `Ui 后端：ready=…`, `状态条特性检测：…`, `聊天草稿：…`, `假人：…`.

## 4. Verification checklist

Run manually on a real client before every release. Any failure: attach the
`smile_toolb` / `SmileTTS` lines from `logs/latest.log`.

Current build under test: **1.0.37** (library **1.0.28**; Minecraft **1.21.1**).

### 4.1 Startup and injection

- [ ] The game reaches the main menu (no `Mixin apply for mod smile_toolb failed`)
- [ ] The log contains `Smile's toolb 已加载` and `讲述人已切换到系统语音引擎`
- [ ] The log contains `系统语音讲述人已初始化（启用=…，在线音色=…）`

### 4.2 Config screen

- [ ] `F8` opens **Smile's toolb 配置**; the title must not read `smile_toolb.gui.title.configs`
- [ ] Both tabs — **Narrator** / **Misc** — are present with the current one greyed out; clicking the other switches without errors
- [ ] Every control uses **vanilla assets**: toggles are vanilla buttons, sliders are vanilla sliders (brighten on hover), and the reset key on the right is the vanilla `重置` button; no flat colour-block controls should remain anywhere
- [ ] The scrollbar on the far right has **two layers**: a dark track (background) plus a thumb using the vanilla button texture (foreground); fully visible, not covered by controls or `重置`; test at 427×240 and at fullscreen
- [ ] At 427×240 / GUI scale 3 the 148 px viewport shows **7 complete rows**, leaving at most 1 px below the last row, with no half-drawn control or half-drawn label
- [ ] One wheel notch moves 2 whole rows; dragging the thumb or clicking the track snaps to rows, and every row is complete at rest
- [ ] Switching between the two tabs leaves row height, column boundaries and scrollbar length unchanged
- [ ] Resizing the window, toggling fullscreen and switching tabs several times keeps row widths correct and unshifted
- [ ] Dragging the speech-rate slider changes `config/smile_toolb/tts.json` immediately, and the next utterance uses the new rate
- [ ] Clicking the small button to the right of a slider (placeholder glyph `T`) turns the slider into a number field and focuses it; typing `137` and pressing Enter sets the value to 137, restores the slider and updates `tts.json`; clicking again shows `≡`
- [ ] `Esc` in the number field discards only the input and **does not close the screen**
- [ ] **Clicking elsewhere does not revert to the slider**: clicking blank space outside the tabs, another row, or the scrollbar keeps the field and its typed content (focus only is lost); clicking back allows continued editing. Only Enter, clicking `≡` again or `Esc` ends edit mode
- [ ] Live validation: typing `abc` turns the text **red** immediately; the red tooltip appears **only with the pointer over the field** and is a single line `不合法的字符串！仅支持整数`; typing `9999` gives red text plus `不合法的数字！仅支持1~50之间的数据`; clearing gives `不合法的字符串！仅支持整数`. **No tooltip when valid** (it would cover the input); moving the pointer away hides the tooltip while the red text stays
- [ ] **Prerequisite linkage**: turning off "keep experience bar" greys out the whole "advanced status bar control" row and makes it inert; hovering it shows the row's description first and the red line `要启用此项，你需要开启『保留经验条』` last; re-enabling the prerequisite restores it at once. Same for: disabling "enable system speech" → rate / volume / per-utterance character limit / auto-enable narrator on join are all disabled; disabling "keep chat box contents" → draft retention disabled; disabling "enable exit key" → the exit key list button disabled
- [ ] Pressing Enter on an invalid value does not write the config and stays in the field; clicking `≡` or closing the screen then discards the input
- [ ] Pressing Enter on a valid value (e.g. `7`) clears the red text, writes the value, restores the slider and updates `tts.json`
- [ ] **Text-field-only rows**: "per-utterance character limit" (Narrator page, 0–1000) and "draft retention" (Misc page, 60–3600) have **no slider and no `T`/`≡` on the right**; the whole control column is the field, followed directly by `重置`
- [ ] Typing a valid number (e.g. `450`) in those rows and pressing Enter writes it to `tts.json`; pressing "Done" or closing with Esc also writes it (closing the screen is a save point)
- [ ] Typing an out-of-range value (e.g. `5000`) in those rows turns it red at once and does not write; closing the screen from there discards the input, restores the previous value and leaves `tts.json` unchanged
- [ ] **Tooltips are vanilla**: dark background with the vanilla border texture (not a hand-drawn edge), following the mouse, flipping to the other side near the right / bottom edge, and wrapping long text
- [ ] **Row descriptions**: with the pointer over any row's **label area** (not the slider, not the reset key) that row's description appears; moving to another row swaps it; moving over the control area shows nothing; moving far from the label area hides it
- [ ] The `重置` key is grey while the value equals the default and becomes clickable after a change; clicking restores the row's default
- [ ] "Reset all" at the bottom restores every row and persists it
- [ ] The "Voice: <current voice>" button shows the current voice name; clicking opens a separate list, not a long dropdown

### 4.3 Voice picker screen

- [ ] The list renders and scrolls with the wheel
- [ ] Clicking a row switches, previews and updates the button text immediately
- [ ] The search box accepts typed text (input events are written directly against 1.21.1 `EditBox` signatures; check here first when something breaks)
- [ ] `↑` / `↓` / Enter work, `Esc` returns

### 4.4 Exit key mapping (Misc)

- [ ] "exit key mapping" is on by default; after disabling it the side button no longer closes screens
- [ ] On any screen, pressing the rear side mouse button equals pressing Esc (closes the current screen)
- [ ] Pressing the side button while recording does not close the settings screen itself
- [ ] The button on the exit key row reflects the entry count (`编辑（N 个）`), and clicking it opens a separate key list screen
- [ ] Editing `exitKeys` in `tts.json` by hand and restarting has the same effect as editing in the screen

### 4.5 Status bar control (VanillaBackport, Misc)

General:

- [ ] **Sitting on an interactive object does not crash** (key regression): sit for at least 3 seconds on a **furniture chair** (mcwfurnitures), a **boat** and a **minecart**. All three are "has a vehicle but it is not jumpable", so `LocalPlayer.jumpableVehicle()` is `null`; the old implementation crashed there
- [ ] While sitting on a chair / boat / minecart the strip above the hotbar shows the **experience bar** (or the locator bar), **not** an empty jump charge bar
- [ ] In the same situation, holding and releasing Tab switches to the locator bar and back without crashing
- [ ] Riding a real **horse / camel** and pressing space shows the charge bar as usual, returning to the experience bar about 2.5 s after release (confirming the crash fix did not break the normal path)
- [ ] **Misc** shows "use legacy experience bar behaviour" (on) and "advanced status bar control" (off); **without a locator-bar backport mod, neither is shown**
- [ ] With another locator-style mod installed (name containing locator / waypoint, or Wayfarer) both switches still appear, with an extra line "only takes over vanilla and VanillaBackport"; the log contains `检测到外部定位条特性`
- [ ] With an unrelated mod whose name contains locator present: the switches appearing is expected (heuristic detection) and affects nothing else
- [ ] Disabling the first switch and saving returns fully to the backport's own behaviour
- [ ] Spectator mode never draws an empty experience bar

VanillaBackport 1.2.2 (targeted adaptation):

- [ ] The log contains `检测到 VanillaBackport 定位条` and `VanillaBackport 定位条接口解析成功`
- [ ] Below the switches under **Misc** the line `已适配 VanillaBackport 1.2.2：两个开关可直接控制定位条。` is shown
- [ ] With only the first switch on: near waypoints the experience bar background and level number remain fully visible, and neither the locator-bar background nor the waypoint icons appear
- [ ] With both on: the default is the experience bar; holding Tab shows the locator-bar background plus waypoint icons together, and releasing restores the experience bar at once
- [ ] With both on: pressing Tab with no waypoints does not produce an empty locator-bar background
- [ ] If the backport's `locator_display_info_bar` is on, a hint appears on the screen; after turning it off, Tab shows the full locator bar
- [ ] Riding without jumping shows the (empty) jump bar — a vanilla limitation, not a regression; holding jump does not let the locator bar cover the charge bar
- [ ] With `F1` hiding the HUD, no locator bar is drawn

### 4.6 Speech

- [ ] After enabling narration with `Ctrl + B`, chat / screen text is spoken in a system voice (not vanilla SAPI's robotic voice)
- [ ] `F9` previews the current voice
- [ ] Switching to an online (Edge) voice produces audio; after disconnecting from the network it falls back to a local voice rather than going silent

### 4.7 Keeping chat box contents (Misc)

Configuration: **Misc → keep chat box contents** (on by default), **draft retention**
(600 s by default). The draft file is `user home/.smile_toolb/chat-drafts.json`;
different client instances (different game directories / different launchers) read
the same file — that is how "log in again from another client" works. The key is the
connection address the player entered (case-insensitive; with or without the default
`:25565` port counts as the same server). The file is deleted automatically once
drafts are empty. With two clients online, every read and write re-reads and merges
from disk, but concurrent edits to the same address are still not recommended.
**Boundaries**: text is persisted in `ChatScreen#onClose` / `#removed()` (screen
closed / disconnected / kicked) and invalidated on message submission; force-killing
the process skips both, so the last edit is lost. If two clients run under different
system accounts, `user.home` differs and they cannot read the same file.

- [ ] Join a server, press `T`, type something **unsent**, close with Esc, press `T` again — the content is still there
- [ ] Leave the server in that state, rejoin the same address within 10 minutes, press `T` — the content is still there
- [ ] Log in from another client / launcher with the same account, join the same address, press `T` — the content is still there
- [ ] Set retention to 60 seconds, wait past it, rejoin — the draft should be gone
- [ ] After sending a message with Enter, reopen chat — the box is empty (nothing duplicated)
- [ ] Leave one draft on each of two different addresses — they do not leak into each other
- [ ] After disabling "keep chat box contents", nothing is written or restored

### 4.8 Quick dummy summon / removal (Misc)

Configuration: **Misc → summon count** (slider, 1–50, default 20), **dummy send
interval** (slider, 1–100 ticks, default 10), **quick dummy summon**, **remove
dummies**. The server must have Carpet installed, `commandPlayer` enabled and the
current player authorised; otherwise Misc shows only the line
`未检测到 Carpet 的 /player 命令` and the buttons do not appear. The record file is
`user home/.smile_toolb/dummies.json`, grouped by connection address and deleted
once everything is removed.

- [ ] Join a server with Carpet, open the config screen and confirm both sliders and both buttons are present
- [ ] **The bottom row does not scroll**: scroll the middle list to the bottom and to the top — the two buttons and the red hint do not move
- [ ] The button reads "召唤假人" (no count); the removal button carries the live record count "删除假人（N）"
- [ ] Drag the slider to 7 and the summon button text **does not change** (the count lives only in the slider above)
- [ ] **Both buttons grey out during a batch**: click "Summon dummies" and look at the bottom immediately — neither button responds, and a red line `有进行中的批量执行任务` appears to the right on the same row; both recover and the red text disappears when the queue drains (about 10 s at the default interval)
- [ ] A greyed button shows a tooltip on hover; without a specific reason it reads `该选项暂不可用`
- [ ] Pressing and dragging the slider changes the value continuously and stops on release
- [ ] **The interval is adjustable and takes effect immediately**: set "dummy send interval" to 20 ticks, summon, and observe a clearly slower packet cadence in chat / log (about 1 per second); at 1 tick it is clearly faster (and more likely to be kicked — short test only)
- [ ] Clicking "Summon" creates 20 dummies in about 10 s at the default 10 ticks, and `bot_xxxx` players appear on the server (recognisable by name in the tab list); the client must never be kicked for spam
- [ ] Summoning again adds a new batch with names not repeating the previous batch
- [ ] Let a dummy pick up / wear a few items, then click "Remove": the items drop on the ground first, then the dummy disappears
- [ ] After removal the button reads "删除假人（0）" and `dummies.json` is deleted
- [ ] Log in from another client, join the same address — the button shows the previous round's count (if not fully removed)
- [ ] **Calibration on join**: summon a few dummies → leave the server → kill 2 of them manually server-side with `/player <name> kill` (or restart the server so they vanish) → rejoin, wait about 5 s, and the log shows `假人：进服校准，移除 N 个已不存在的记录 [...]` with the button count decreasing accordingly
- [ ] Calibration must not over-delete: within the first 5 s of joining, dummies still online must not be cleared; if the server has not yet sent the tab list, the log should read `在线名单为空……本次跳过校准` and records stay unchanged
- [ ] Opening the screen on a server without Carpet (or with `commandPlayer` disabled): both buttons are grey and inert, with the hover hint `该选项暂不可用`

## 5. Known limits and pitfalls

- **Chat drafts**: force-killing the process skips `onClose`/`removed()`, so the
  last edit is lost. Different OS accounts → different `user.home` → different
  draft files. Concurrent edits from two clients to the same address are merged
  per read/write but still not recommended.
- **Dummies**: vanilla `disconnect.spam` token bucket is ~20 commands/s; "one per
  tick" already drains it when client/server ticks misalign — keep the interval at
  10 ticks or more. Disconnecting mid-summon voids the remaining commands while
  dummies already created stay on the server (the next join calibration corrects
  the record). Dummy names are random and could theoretically collide with a real
  player; the probability is tiny and Carpet rejects that entry with a warning.
  Calibration deliberately waits 5 s and skips when the online list is empty, to
  avoid over-deleting records.
- **Status bar**: riding without jumping still shows the (empty) vanilla jump bar —
  a vanilla limitation, not a regression. External locator-bar detection is a name
  heuristic and can false-positive; in that case the switches show but do nothing.
  The `locator_display_info_bar` hint of the backport must be off for the full
  locator bar to render on Tab.
- **TTS**: system speech is Windows 10+ only; other platforms always use the
  vanilla narrator. The Edge read-aloud service is unofficial and may change —
  failures fall back to local voices. The PowerShell helper is re-extracted on
  every start, so hand-editing `narrator_helper.ps1` is lost. After three
  consecutive engine failures the engine is marked unusable until a retry succeeds
  (config save / opening the config screen forces one).
- **Config**: `SmileConfig.get()` is accessed during `Minecraft` construction (via
  the narrator factory), before entrypoints run — never move config loading to the
  client entrypoint. The config screen self-check must not build a full `ConfigSpec`
  inside the client entrypoint either (`Ui.narratorOff()` touches
  `Minecraft.options`, which is still null there); it runs at runtime instead.
- **Library readiness**: the mod's client entry defers all registration via
  `Ui.whenReady(...)` — registering directly has been observed to silently drop
  key bindings and tick callbacks depending on entrypoint order.

## License

MIT — see [LICENSE](LICENSE).
