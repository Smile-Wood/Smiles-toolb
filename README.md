# Smile's toolb

[中文文档](README.zh-CN.md)

A Fabric mod for Minecraft 1.20.1 – 26.2, **one jar for all versions**, depending only on the prerequisite library `Smile's Lib Box`. Its original feature is replacing the narrator's voice with a system speech engine.

## Features

- **Narrator** — local OneCore / SAPI5 voices (fully offline) and Edge neural voices (online); switchable in the config screen. If synthesis fails it falls back to the vanilla narrator — never silence.
- **Status bar control** (1.21.9+ / VanillaBackport) — keep the legacy experience bar, or use advanced mode to switch between experience / locator / charge bars by situation.
- **Chat draft retention** — restores the last unsent input after reopening chat, rejoining, or logging in from another client; keyed only by server address.
- **Combat assist** — armour lock with terrain guard, mace slam with latency-aware swing lead, and post-slam flight recovery.
- **Quick dummy summon** — batch summon / remove Carpet dummies with adjustable count and send interval.
- **Exit key mapping** — map any keyboard or mouse key to Esc.
- **Config screen** — declarative pages rendered by the prerequisite library with vanilla widgets; no third-party GUI library needed.

## Usage

1. Install the mod jar plus **Smile's Lib Box** (the jar matching your game version). Mod Menu is optional and only adds a "Config" button.
2. Press **F8** for the config screen, **F9** to preview the current voice, or rebind in "Controls → Smile's toolb".
3. Vanilla narration is off by default; toggle with **Ctrl + B** or enable "turn narrator on at startup".
4. The config screen has two pages: **Narrator** (master switch, rate, volume, character limit, voice picker, preview) and **Misc** (status bar, chat drafts, dummies, exit keys). Saving applies immediately, without restarting.
5. Files live in `.minecraft/config/smile_toolb/`: `tts.json` (config), `voices.json` (voice cache), `cache/edge_*.mp3` (temporary audio), `narrator_helper.ps1` (helper script, regenerated each start).

Requires Windows 10+ for system speech; other platforms fall back to the vanilla narrator. Online voices need a network connection.

## Prerequisite library

`Smile's Lib Box` publishes one jar per game version; its `smile_libbox.api` layer is pure Java, so this mod stays a single jar with zero `net/minecraft` references. Add `modImplementation "smile_libbox:smile_libbox:1.0.26+1.20.1"` and declare `"depends": { "smile_libbox": "*" }` in `fabric.mod.json`. Version-specific checks and adapter code live in the library; see its README for details.

Verification records and per-version checklists are in [`VERIFY.md`](VERIFY.md).

## Build

Build and publish the prerequisite library first, then build this mod (Gradle resolves the dependency during configuration):

```bash
cd "../Smile's Lib Box" && ./gradlew build publishToMavenLocal
cd "../Smile's toolb" && ./gradlew build
cd "../Smile's toolb" && python tools/build_release.py   # collapse into one jar
```

JDK 21+ is enough for this mod (the two Stonecutter nodes compile for 17 / 21); only the library's 26.2 jar needs JDK 26's `javac`. To launch a development client: `./gradlew :1.20.1:runClient`.

## License

MIT — see [LICENSE](LICENSE).
