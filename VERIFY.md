# Per-version verification checklist

[中文文档](VERIFY.zh-CN.md)

This checklist is executed manually on a real client before a release. Section 0 of the Chinese edition
([`VERIFY.zh-CN.md`](VERIFY.zh-CN.md)) holds the full auto-verification changelog — several hundred lines recording
what each build verified, the commands used and the artifacts produced. It is kept in Chinese as the historical record.

Current build under test: **1.0.37** (library **1.0.28**; locked to **Minecraft 1.21.1**).

## 1. Startup and injection

- [ ] The game reaches the main menu (no `Mixin apply for mod smile_toolb failed`)
- [ ] The log contains `Smile's toolb 已加载` and `讲述人已切换到系统语音引擎`
- [ ] The log contains `系统语音讲述人已初始化（启用=…，在线音色=…）`

## 2. Config screen

- [ ] `F8` opens **Smile's toolb 配置**; the title must not read `smile_toolb.gui.title.configs`
- [ ] Both tabs — **Narrator** / **Misc** — are present with the current one greyed out; clicking the other switches without errors
- [ ] Every control uses **vanilla assets**: toggles are vanilla buttons, sliders are vanilla sliders (brighten on hover),
      and the reset key on the right is the vanilla `重置` button; no flat colour-block controls should remain anywhere
- [ ] The scrollbar on the far right has **two layers**: a dark track (background) plus a thumb using the vanilla button texture (foreground);
      fully visible, not covered by controls or `重置`; test at 427×240 and at fullscreen
- [ ] At 427×240 / GUI scale 3 the 148 px viewport shows **7 complete rows** (the old build showed 6 plus a sliver),
      leaving at most 1 px below the last row, with no half-drawn control or half-drawn label
- [ ] One wheel notch moves 2 whole rows; dragging the thumb or clicking the track snaps to rows, and every row is complete at rest
- [ ] Switching between the two tabs leaves row height, column boundaries and scrollbar length unchanged
- [ ] Resizing the window, toggling fullscreen and switching tabs several times keeps row widths correct and unshifted
- [ ] Dragging the speech-rate slider changes `config/smile_toolb/tts.json` immediately, and the next utterance uses the new rate
- [ ] Clicking the small button to the right of a slider (placeholder glyph `T`) turns the slider into a number field and focuses it;
      typing `137` and pressing Enter sets the value to 137, restores the slider and updates `tts.json`; clicking again shows `≡`
- [ ] `Esc` in the number field discards only the input and **does not close the screen**
- [ ] **Clicking elsewhere does not revert to the slider**: clicking blank space outside the tabs, another row, or the scrollbar keeps the field
      and its typed content (focus only is lost); clicking back allows continued editing. Only Enter, clicking `≡` again or `Esc` ends edit mode
- [ ] Live validation: typing `abc` turns the text **red** immediately; the red tooltip appears **only with the pointer over the field**
      and is a single line `不合法的字符串！仅支持整数`; typing `9999` gives red text plus
      `不合法的数字！仅支持1~50之间的数据`; clearing gives `不合法的字符串！仅支持整数`.
      **No tooltip when valid** (it would cover the input); moving the pointer away hides the tooltip while the red text stays
- [ ] **Prerequisite linkage**: turning off "keep experience bar" greys out the whole "advanced status bar control" row and makes it inert; hovering it
      shows the row's description first and the red line `要启用此项，你需要开启『保留经验条』` last; re-enabling the prerequisite restores it at once.
      Same for: disabling "enable system speech" → rate / volume / per-utterance character limit / auto-enable narrator on join are all disabled;
      disabling "keep chat box contents" → draft retention disabled; disabling "enable exit key" → the exit key list button disabled
- [ ] Pressing Enter on an invalid value does not write the config and stays in the field; clicking `≡` or closing the screen then discards the input
- [ ] Pressing Enter on a valid value (e.g. `7`) clears the red text, writes the value, restores the slider and updates `tts.json`
- [ ] **Text-field-only rows**: "per-utterance character limit" (Narrator page, 0–1000) and "draft retention"
      (Misc page, 60–3600) have **no slider and no `T`/`≡` on the right**; the whole control column is the field,
      followed directly by `重置`. These rows exist for precise seconds / character counts
- [ ] Typing a valid number (e.g. `450`) in those rows and pressing Enter writes it to `tts.json`; pressing "Done" or closing with Esc
      also writes it (closing the screen is a save point)
- [ ] Typing an out-of-range value (e.g. `5000`) in those rows turns it red at once and does not write; closing the screen from there discards
      the input, restores the previous value and leaves `tts.json` unchanged
- [ ] **Tooltips are vanilla**: dark background with the vanilla border texture (not a hand-drawn purple edge), following the mouse,
      flipping to the other side near the right / bottom edge, and wrapping long text
- [ ] **Row descriptions**: with the pointer over any row's **label area** (not the slider, not the reset key) that row's description appears;
      for example "keep chat box contents", "summon count" and "dummy send interval" each have their own text;
      moving to another row swaps it; moving over the control area shows nothing; moving far from the label area hides it
- [ ] The `重置` key is grey while the value equals the default and becomes clickable after a change; clicking restores the row's default
- [ ] "Reset all" at the bottom restores every row and persists it
- [ ] The "Voice: <current voice>" button shows the current voice name; clicking opens a separate list, not a long dropdown

## 3. Voice picker screen

- [ ] The list renders and scrolls with the wheel
- [ ] Clicking a row switches, previews and updates the button text immediately
- [ ] The search box accepts typed text (input events are written directly against 1.21.1 `EditBox` signatures; check here first when something breaks)
- [ ] `↑` / `↓` / Enter work, `Esc` returns

## 4. Exit key mapping (Misc)

- [ ] "exit key mapping" is on by default; after disabling it the side button no longer closes screens
- [ ] On any screen, pressing the rear side mouse button equals pressing Esc (closes the current screen)
- [ ] Pressing the side button while recording does not close the settings screen itself
- [ ] The button on the exit key row reflects the entry count (`编辑（N 个）`), and clicking it opens a separate key list screen
- [ ] Editing `exitKeys` in `tts.json` by hand and restarting has the same effect as editing in the screen

## 5. Status bar control (VanillaBackport, Misc)

### General

- [ ] **Sitting on an interactive object does not crash** (key regression): sit for at least 3 seconds on a **furniture chair**
      (mcwfurnitures), a **boat** and a **minecart**. All three are "has a vehicle but it is not jumpable", so
      `LocalPlayer.jumpableVehicle()` is `null`; the old implementation crashed there
- [ ] While sitting on a chair / boat / minecart the strip above the hotbar shows the **experience bar** (or the locator bar), **not** an empty jump charge bar
- [ ] In the same situation, holding and releasing Tab switches to the locator bar and back without crashing
- [ ] Riding a real **horse / camel** and pressing space shows the charge bar as usual, returning to the experience bar about 2.5 s after release
      (confirming the crash fix did not break the normal path)
- [ ] **Misc** shows "use legacy experience bar behaviour" (on) and "advanced status bar control" (off);
      **without a locator-bar backport mod, neither is shown**
- [ ] With another locator-style mod installed (name containing locator / waypoint, or Wayfarer) both switches still appear,
      with an extra line "only takes over vanilla and VanillaBackport"; the log contains `检测到外部定位条特性`
- [ ] With an unrelated mod whose name contains locator present: the switches appearing is expected (heuristic detection) and affects nothing else
- [ ] Disabling the first switch and saving returns fully to vanilla / the backport's own behaviour
- [ ] Spectator mode never draws an empty experience bar

### VanillaBackport 1.2.2 (specific adaptation)

- [ ] The log contains `检测到 VanillaBackport 定位条` and `VanillaBackport 定位条接口解析成功`
- [ ] Below the switches under **Misc** the line `已适配 VanillaBackport 1.2.2：两个开关可直接控制定位条。` is shown
- [ ] With only the first switch on: near waypoints the experience bar background and level number remain fully visible, and neither the locator-bar background nor the waypoint icons appear
- [ ] With both on: the default is the experience bar; holding Tab shows the locator-bar background plus waypoint icons together, and releasing restores the experience bar at once
- [ ] With both on: pressing Tab with no waypoints does not produce an empty locator-bar background
- [ ] If the backport's `locator_display_info_bar` is on, a hint appears on the screen; after turning it off, Tab shows the full locator bar
- [ ] Riding without jumping shows the (empty) jump bar — a vanilla limitation, not a regression; holding jump does not let the locator bar cover the charge bar
- [ ] With `F1` hiding the HUD, no locator bar is drawn

## 6. Speech

- [ ] After enabling narration with `Ctrl + B`, chat / screen text is spoken in a system voice (not vanilla SAPI's robotic voice)
- [ ] `F9` previews the current voice
- [ ] Switching to an online (Edge) voice produces audio; after disconnecting from the network it falls back to a local voice rather than going silent

## 7. Keeping chat box contents (Misc)

Configuration: **Misc → keep chat box contents** (on by default), **draft retention** (600 s by default).
The draft file is `user home/.smile_toolb/chat-drafts.json`; different client instances (different game directories /
different launchers) read the same file — that is how "log in again from another client" works. The key is the connection address the player entered
(case-insensitive; with or without the default `:25565` port counts as the same server). The file is deleted automatically once drafts are empty.
With two clients online, every read and write re-reads and merges from disk, but concurrent edits to the same address are still not recommended.
**Boundaries**: text is persisted only in `ChatScreen#removed()` (screen closed / disconnected / kicked) and on message submission;
force-killing the process skips `removed()`, so the last edit is lost. If two clients run under different system accounts,
`user.home` differs and they cannot read the same file.

**Sending does not persist**: vanilla `handleChatInput` only sends the packet and does not clear the `EditBox`; `setScreen(null)` follows,
so `removed()` still reads the line just sent — an early implementation therefore stored sent content as a draft
(Enter to send → reopen → content still there). The library now records the submitted text and skips persisting when the content is unchanged;
1.21.x vanilla uses its own `exitReason == DONE` for the same decision, and 1.20.x has no such field.

- [ ] Join a server, press `T`, type something **unsent**, close with Esc, press `T` again — the content is still there
- [ ] Leave the server in that state, rejoin the same address within 10 minutes, press `T` — the content is still there
- [ ] Log in from another client / launcher with the same account, join the same address, press `T` — the content is still there
- [ ] Set retention to 60 seconds, wait past it, rejoin — the draft should be gone
- [ ] After sending a message with Enter, reopen chat — the box is empty (nothing duplicated)
- [ ] Leave one draft on each of two different addresses — they do not leak into each other
- [ ] After disabling "keep chat box contents", nothing is written or restored

## 8. Quick dummy summon / removal (Misc)

Configuration: **Misc → summon count** (slider, 1–50, default 20), **dummy send interval** (slider, 1–100 ticks,
default 10), **quick dummy summon**, **remove dummies**.
The server must have Carpet installed, `commandPlayer` enabled and the current player authorised; otherwise Misc shows only the line
`未检测到 Carpet 的 /player 命令` and the buttons do not appear. The record file is
`user home/.smile_toolb/dummies.json`, grouped by connection address and deleted once everything is removed.

- [ ] Join a server with Carpet, open the config screen and confirm both sliders and both buttons are present
- [ ] **The bottom row does not scroll**: scroll the middle list to the bottom and to the top — the two buttons and the red hint do not move
- [ ] The button reads "召唤假人" (no count); the removal button carries the current record count "删除假人（N）"
- [ ] Drag the slider to 7 and the summon button text **does not change** (the count lives only in the slider above)
- [ ] **Both buttons grey out during a batch**: click "Summon dummies" and look at the bottom immediately — neither button responds,
      and a red line `有进行中的批量执行任务` appears to the right on the same row; both recover and the red text disappears when the queue drains (about 10 s)
- [ ] A greyed button shows a tooltip on hover; without a specific reason it reads `该选项暂不可用`
- [ ] Pressing and dragging the slider changes the value continuously and stops on release
- [ ] **The interval is adjustable and takes effect immediately**: set "dummy send interval" to 20 ticks, summon, and observe a clearly slower
      packet cadence in chat / log (about 1 per second); at 1 tick it is clearly faster (and more likely to be kicked — short test only)
- [ ] Clicking "Summon" creates 20 dummies in about 10 s at the default 10 ticks, and `bot_xxxx` players appear on the server
      (recognisable by name in the tab list); the client must never be kicked for spam
- [ ] Summoning again adds a new batch with names not repeating the previous batch
- [ ] Let a dummy pick up / wear a few items, then click "Remove": the items drop on the ground first, then the dummy disappears
- [ ] After removal the button reads "删除假人（0）" and `dummies.json` is deleted
- [ ] Log in from another client, join the same address — the button shows the previous round's count (if not fully removed)
- [ ] **Calibration on join**: summon a few dummies → leave the server → kill 2 of them manually server-side with `/player <name> kill`
      (or restart the server so they vanish) → rejoin, wait about 5 s, and the log shows
      `假人：进服校准，移除 N 个已不存在的记录 [...]` with the button count decreasing accordingly
- [ ] Calibration must not over-delete: within the first 5 s of joining, dummies still online must not be cleared; if the server has not yet sent the
      tab list, the log should read `在线名单为空……本次跳过校准` and records stay unchanged
- [ ] Opening the screen on a server without Carpet (or with `commandPlayer` disabled): both buttons are grey and inert,
      with the hover hint `该选项暂不可用`

**Boundaries**: commands are sent at the configured interval (default 10 ticks ≈ 2 per second), so 20 dummies take about 10 s; removal takes twice as long
(one `drop` plus one `kill` each). Disconnecting mid-summon voids the remaining commands while dummies already created stay on the server
(the next join calibration corrects the record from the online list). If the server still flags spam, raise the interval further
(maximum 100 ticks = one per 5 s); lowering it is faster but risks a kick (vanilla `disconnect.spam`'s token bucket is
about 20 per second, and with client / server tick misalignment "one per tick" already drains it — measured).
Dummy names are random and could in theory collide with a real player; the probability is very low, Carpet rejects that entry and logs a warning.

