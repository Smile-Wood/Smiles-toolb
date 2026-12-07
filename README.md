# Smile's toolb

[中文文档](README.zh-CN.md) · [Developer handover / 开发者交接](HANDOVER.md)

A Fabric **client** mod for **Minecraft 1.21.1** (version 1.0.37), depending on the
prerequisite library `Smile's Lib Box`. Its original feature is replacing the vanilla
narrator's voice with a system speech engine; it has since grown a few quality-of-life
client utilities around it.

## Features

- **Narrator** — local OneCore / SAPI5 voices (fully offline) and Edge neural voices
  (online); switchable in the config screen. If synthesis fails it falls back to the
  vanilla narrator — never silence.
- **Status bar control** (VanillaBackport) — keep the legacy experience bar, or use
  advanced mode to switch between experience / locator / charge bars by situation.
- **Chat draft retention** — restores the last unsent input after reopening chat,
  rejoining, or logging in from another client; keyed only by server address.
- **Quick dummy summon** — batch summon / remove Carpet dummies with adjustable count
  and send interval.
- **Exit key mapping** — map any keyboard or mouse key to Esc.
- **Config screen** — declarative pages rendered by the prerequisite library with
  vanilla widgets; no third-party GUI library needed.

## Usage

1. Install the mod jar plus **Smile's Lib Box** (the jar matching your game version).
   Mod Menu is optional and only adds a "Config" button.
2. Press **F8** for the config screen, **F9** to preview the current voice, or rebind
   in "Controls → Smile's toolb".
3. Vanilla narration is off by default; toggle with **Ctrl + B** or enable
   "turn narrator on at startup".
4. The config screen has two pages: **Narrator** (master switch, rate, volume,
   character limit, voice picker, preview) and **Misc** (status bar, chat drafts,
   dummies, exit keys). Saving applies immediately, without restarting.
5. Files live in `.minecraft/config/smile_toolb/`: `tts.json` (config),
   `voices.json` (voice cache), `cache/edge_*.mp3` (temporary audio),
   `narrator_helper.ps1` (helper script, regenerated each start). Chat drafts and
   dummy records are shared across launchers in `~/.smile_toolb/`:
   `chat-drafts.json` and `dummies.json`.

System speech requires **Windows 10 or newer**; on other platforms the mod falls back
to the vanilla narrator. Online voices need a network connection.

## Prerequisite library

`Smile's Lib Box` publishes one jar per game version; its `smile_libbox.api` layer is
pure Java. Add `modImplementation "smile_libbox:smile_libbox:1.0.28+1.21.1"` and
declare `"depends": { "smile_libbox": "*" }` in `fabric.mod.json` (this mod requires
`>=1.0.28`). The library covers Minecraft 1.20.1 – 26.2 and owns the version-bound
adapters for the config screen; this mod is locked to 1.21.1 because its own injection
points (chat draft, exit keys, narrator factory) are written against that version's
method signatures.

## Build

Build and publish the prerequisite library first, then build this mod (Gradle resolves
the dependency during configuration):

```bash
cd "../Smile's Lib Box" && ./gradlew :1.21.1:publishToMavenLocal
cd "../Smile's toolb" && ./gradlew :1.21.1:build
cd "../Smile's toolb" && python tools/build_release.py   # collapse into build/libs
```

JDK 21+ is enough for this mod (Minecraft 1.21.1 targets Java 21). To launch a
development client: `./gradlew :1.21.1:runClient`.

Build records, architecture notes and the full in-game verification checklist are in
[`HANDOVER.md`](HANDOVER.md).

## License

MIT — see [LICENSE](LICENSE).
