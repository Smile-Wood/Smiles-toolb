# Smile's toolb — 开发者交接

[English](HANDOVER.md)

写给接手项目的开发者：架构、各子系统实现要点、构建与发布流程、游戏内验证清单、
已知边界。面向用户的事实说明在 [README](README.zh-CN.md)。

当前状态：**仅 Minecraft 1.21.1**（Stonecutter 单节点，其余版本节点归档在
`archived-versions/`），模组版本 **1.0.37**，前置库 **Smile's Lib Box 1.0.28**
（`>=1.0.28`）。原战斗功能（护甲锁、重锤猛击、滑翔等）已全部删除。

## 1. 架构总览

### 1.1 工程结构

Loom `splitEnvironmentSourceSets()`：代码分两处 —— `src/main` 是 `ModInitializer`
（只打一行日志、提供 `configDir()`），其余全在 `src/client`。版本节点在
`versions/1.21.1/`（带自己的 `gradle.properties`），`build.gradle` 由 Stonecutter
按节点应用（`stonecutter.active "1.21.1"`）。

`src/client/java/smile_toolb/client/` 下的包：

| 包 | 内容 |
| --- | --- |
| `config/` | `SmileConfig`（POJO + Gson，落盘 `config/smile_toolb/tts.json`）、`SmileToolbConfig`（构造 `ConfigSpec`） |
| `tts/` | `TtsEngine`（PowerShell 辅助进程）、`SystemNarrator`（替换原版讲述人）、`EdgeTtsClient` / `EdgeToken`（在线合成）、`VoiceRegistry` / `VoiceInfo`（音色列表 + `voices.json` 缓存） |
| `chat/` | `ChatDraftStore`（草稿持久化，`~/.smile_toolb/chat-drafts.json`） |
| `dummy/` | `DummySpawner`（Carpet `/player` 命令队列，`~/.smile_toolb/dummies.json`） |
| `hud/` | `BarFeatureDetector`、`ContextualBarController`、`BackportBridge`、`BackportBarLink`、`ModLinks`（状态条控制 + 第三方联动总线） |
| `compat/` | `InputEvents`、`ChatDraftEvents`、`ExitKeys` —— mixin 与业务逻辑之间的纯 Java 事件总线 |
| `mixin/` | 模组自己的注入点（见 1.3） |
| `ui/` | `VoiceSelectScreen`、`ExitKeyScreen` —— 基于库的 `UiScreen` 接口实现的独立界面 |
| `integration/` | `ModMenuIntegration` —— 用 `java.lang.reflect.Proxy` 包 Mod Menu 的 `ConfigScreenFactory`，避免 `Screen` 类型进本 jar 的常量池 |

入口点（`fabric.mod.json`）：

- `main`：`smile_toolb.SmileSToolb` —— 打日志 `Smile's toolb 已加载`。
- `client`：`smile_toolb.client.SmileSToolbClient` —— 全部注册通过
  `Ui.whenReady(...)` 推迟执行。Fabric 不保证前置库的客户端入口先跑，直接注册
  会落到库的占位实现，键位与每帧回调被静默丢掉（表现为 F8 打不开配置）。
- `modmenu`：`smile_toolb.client.integration.ModMenuIntegration` —— Loader 惰性
  解析，没装 Mod Menu 就不会被加载，因此 Mod Menu 只在 `suggests` 里（Gradle
  侧是 compileOnly）。

### 1.2 与前置库（Smile's Lib Box）的职责边界

- **配置界面渲染在库里。** 本模组只产出 `ConfigSpec`（页 / 行 / 值读写，
  `SmileToolbConfig.build()`）；库的 `ConfigScreen` 用原版 widget 渲染 —— 按钮、
  滑条、滚动条、按行 `重置`、tooltip、数字输入框、`requires(...)` 前置联动。
  本模组**不**依赖 MaLiLib 或任何第三方 GUI 库。
- **绑定 MC 签名的注入点在模组里。** 聊天草稿、退出键、讲述人工厂都在
  `client/mixin/` 按 1.21.1 的方法签名编译。这正是模组锁单版本、而库保持多版本
  （1.20.1 ~ 26.2）的原因。
- **业务逻辑都是普通 Java**（`ExitKeys`、`BackportBarLink`、`ChatDraftStore`、
  `DummySpawner`），只通过库的 `Ui` 门面和 `compat` 事件总线接触游戏。第三方
  联动走 `ModLinks` 字符串 hook 总线：mixin 类只做派发，规则注册在普通类里。
- 注意：1.21.9 原生上下文条路径已删除。在 1.21.1 上唯一**可接管**的状态条路径是
  VanillaBackport 适配（见 2.5）；`BarFeatureDetector` 仍区分各种结论，但它的
  `VANILLA` 分支在 1.21.1 上不可能命中。

### 1.3 Mixin 清单

`smile_toolb.client.mixins.json`（`required: true`，`defaultRequire: 1`）：

| Mixin | 注入目标 | 行为 |
| --- | --- | --- |
| `NarratorFactoryMixin` | `com.mojang.text2speech.Narrator#getNarrator` @ RETURN | 用 `SystemNarrator.wrap(...)` 替换返回值（仅 Windows）。注入工厂方法而不是 `GameNarrator`，原版讲述人状态机原封不动；该接口自 1.13 起稳定。 |
| `ScreenKeyMixin` | `Screen#keyPressed(int,int,int)` @ HEAD，可取消 | 转给 `InputEvents.dispatchScreenKey`；返回 true 即消费该键。 |
| `MouseMixin` | `MouseHandler#onPress(long,int,int,int)` @ HEAD，可取消 | 转给 `InputEvents.dispatchMouseButton`；返回 true 即吞掉点击。 |
| `ChatDraftMixin` | `ChatScreen#init` @ TAIL（回填）、`#onClose` @ HEAD（落盘，`require=0`）、`#removed` @ HEAD（落盘兜底）、`#handleChatInput(String,Z)` @ HEAD（`require=0`，提交追踪） | 见 2.3。 |

`smile_toolb.backport.mixins.json`（`required: false`，`defaultRequire: 0`，
由 `BackportMixinPlugin` 门控——继承库的 `SoftTargetMixinPlugin`，声明
`modId = vanillabackport` 与标记类）：

| Mixin | 注入目标 | 行为 |
| --- | --- | --- |
| `VanillaBackportBarMixin` | `com.blackgear.vanillabackport.client.api.modules.waypoints.LocatorBarRenderer#shouldSkipRendering()Z` @ RETURN，`remap = false` | 薄派发：`ModLinks.dispatchBoolean("vanillabackport.locator_bar.skip", original)`。目标类不是 `net.minecraft.*`，无需重映射，跨命名空间代际可复用。`HOOK` 字符串必须与 `BackportBarLink.HOOK` 完全一致。 |

不需要 refmap：这版 Loom 在 `remapJar` 时直接重映射 mixin 字节码里的符号，
源码直接写官方（Mojang）名即可。

### 1.4 关键类与文件

- `SmileConfig` —— 首次访问时惰性加载（讲述人在 `Minecraft` 构造期间被创建，
  早于入口点执行）。`sanitized()` 对所有数字字段做钳制，并把旧版 GLFW
  `exitKeyCodes` 迁移成键名。
- `SmileToolbConfig` —— 两页：**讲述人**（6 行 + 音色选择 / 试听两个底部按钮）与
  **杂项**（状态条、聊天草稿、假人、退出键；状态条两行只在 `BarFeatureDetector`
  找到定位条来源时才加）。
- `ModLinks` —— 字符串 hook 总线（`onOverride` / `dispatchBoolean` …）。回调异常
  被隔离；多个模组可注册同一 hook（取第一个干预值）。

## 2. 各子系统实现要点

### 2.1 TTS 引擎选择与回退

- 本地合成跑在**常驻 PowerShell 辅助进程**里（`narrator_helper.ps1`，每次启动从
  jar 资源重新释放到 `config/smile_toolb/`）。OneCore（WinRT，含 Natural HD）与
  SAPI5 分属 Windows 两套互不相通的语音栈，JVM 两者都没有绑定 —— 所以用子进程，
  经 stdin/stdout 行协议驱动。
- 协议：行式、制表符分隔、自由文本一律 Base64。
  `SPEAK <seq> <voiceId> <rate> <volume> <text>` / `STOP` / `LIST` / `PING` /
  `QUIT` → `READY`、`ENGINE <name> <ok> <msg>`、`HINT <msg>`、
  `VOICE <n> <id> <name> <gender> <lang> <online> <engine>`、`VOICES_END`、
  `SPOKEN`、`PLAYING`、`ERR`。
- **绝不静默**：引擎被关、未就绪或合成失败时，`SystemNarrator.onSay` 一律退回被
  包装的原版讲述人（`TtsEngine.speak` 返回 false 即退回）；Edge 合成失败也会把
  同一段文本改发本地引擎。连续失败 3 次标记引擎不可用（`isUsable()`），带 8 秒
  冷却重试；保存配置或打开配置界面会跳过冷却立即重试。
- 语速 / 音量 / 截断长度随每条 `SPEAK` 下发；音色与开关经 `TtsEngine.applyConfig()`
  即时生效，不用重启辅助进程或游戏。
- 朗读前经 `SystemNarrator.sanitize` 清洗：去掉 `§` 格式码与控制字符、压缩空白、
  按 `maxChars` 截断（0 = 不限制）。

### 2.2 在线音色（Edge）

- `EdgeTtsClient` 在 Java 侧对接 Edge read-aloud WebSocket（`java.net.http.WebSocket`）：
  握手 URL 带 `EdgeToken` 算出的 `Sec-MS-GEC` 令牌；先发 `speech.config` 再发
  SSML；音频以二进制帧返回（帧头前 2 字节是头部长度）；收到 `Path:turn.end`
  即结束。
- 合成出的 MP3 写到 `config/smile_toolb/cache/edge_<seq>.mp3`，交给辅助进程播放
  （它的 WinRT 播放器同样响应 `STOP`）。旧文件延迟删除（`seq - 3`），因为播放器
  可能还握着更早的文件。
- 同一时刻只保留最新一条待合成任务（`edgeJob` 单槽）：聊天刷屏时丢弃过期消息
  而不是排队 —— 讲述人应该念最新的。
- 音色列表按游戏主语言拉取（`zh_cn` → `zh`）。该服务是非公开接口，任何失败只
  停用在线音色、保留本地。
- `VoiceRegistry` 合并本地（辅助进程枚举）与在线两个来源，各自整体替换而非
  原地清空重填（渲染线程不能看到中间态空列表），并缓存到
  `config/smile_toolb/voices.json`，离线启动时界面也能立即列出上次的结果。

### 2.3 聊天草稿

- 落盘时机：`ChatScreen#onClose` @ HEAD 先抓（1.21.1 的 `onClose` 会在
  `removed()` 之前清掉输入框，先抓才拿得到原文）；`removed()` @ HEAD 兜底
  （断线 / 被踢不走 `onClose`）。`@Unique` 标记保证一次打开只落一次盘。
- **发送的消息不能当草稿存**。原版 `handleChatInput` 只发包、不清空 `EditBox`，
  随后的 `setScreen(null)` 触发 `removed()`，会把刚发出去那条存成草稿。所以
  mixin 在 `handleChatInput` HEAD 记下提交文本 —— 只认「参数与输入框内容一致」的
  提交，别的 mod 代发命令（宏、快捷键）时不会误清玩家自己没写完的草稿 —— 关闭时
  内容与之相同就跳过落盘。
- 存储（`ChatDraftStore`）：key 是连接地址（`Ui.serverAddress()`），小写归一化、
  去掉结尾的默认端口 `:25565`；文件刻意放在用户主目录
  `~/.smile_toolb/chat-drafts.json`（不是 gameDir），不同启动器 / 游戏目录顶号
  重启也能读到同一份。写盘用临时文件 + 原子替换；读盘每次都重新读，让两个同时
  在线的客户端尽量看到彼此的更新；草稿清空后文件自动删除。保存后有 400 毫秒
  宽限窗：紧跟保存的「清空」被忽略（`onClose` / `removed` 双回调的后一次读到的
  是已被原版清过的框）。
- TTL（60~3600 秒，默认 600）在读取时校验，过期条目被清除。

### 2.4 快速假人

- 全部走 Carpet 的 `/player` 命令，经 `Ui.sendCommand` 纯发包，不开聊天框。
  `Ui.hasCommand("player")` 决定可用性（装了 Carpet、`commandPlayer` 未关、玩家
  有权限）；不可用时杂项页只显示一行说明，不出按钮。
- 名字是随机 `bot_xxxx`；删除对每个假人先发 `drop` 再发 `kill`（命令量是召唤的
  两倍）。
- **发送节奏**：命令进队列由 `DummySpawner.tick()` 逐条发，间隔
  `dummyIntervalTicks`（滑块 1~100，默认 10 ≈ 2 条/秒；可用
  `-Dsmile_toolb.dummyIntervalTicks=N` 覆盖）。依据：原版 `disconnect.spam` /
  服务端 `TickThrottler` 是约 20 条/秒的令牌桶，客户端与服务端 tick 稍一错开，
  「每 tick 一条」就已经会抽干它（实测）。
- **实时名单**：每 10 tick 对一次 tab 列表，取 `bot_` 开头的名字 —— 界面数量与
  删除目标都来自这份实时名单，不读磁盘。文件 `~/.smile_toolb/dummies.json` 把
  对账结果按连接地址镜像（同样是用户主目录，跨启动器可用），作为名单尚未下发
  时的线索。非空名单只在进服 `SYNC_DELAY_TICKS`（100 tick = 5 秒）之后、且批次
  发完静默 20 tick 之后才落盘，否则刚召唤好、还没在名单里出现的名字会被误删。
- **进服校准**：进服先起倒计时；5 秒后拿在线名单修剪「已不存在」的记录。tab
  列表还没下发（在线名单为空）时跳过校准，记录保持不变。

### 2.5 状态条控制

- `BarFeatureDetector`（只算一次并缓存）决定那两个状态条开关要不要显示：在
  1.21.1 上实际可能出现的结论是 `VANILLA_BACKPORT`（检测到 VanillaBackport ——
  可接管）、`API_BACKPORT`（别的模组搬来了上下文条 API —— 显示但**不**接管）、
  `THIRD_PARTY`（启发式：模组 id / 名字含 "locator"/"waypoint"，或 id
  `wayfarer` —— 显示但不接管）与 `NONE`（两个开关都不显示）。它的日志行
  `状态条特性检测：…` 是排查「开关为什么不出现」的唯一入口。
- `BackportBarLink` 注册在 `ModLinks` hook 上，规则：开关关 → 不干预；开 +
  高级关 → 恒跳过定位条（固定经验条）；高级开 → 默认经验条，按住玩家列表键
  （Tab）显示定位条，骑**可跳跃**坐骑按住跳跃键时露蓄力条（松开后保留 2.5 秒，
  `ContextualBarController`）。防护：没有路径点（`BackportBridge.hasWaypoints()`，
  反射读 VanillaBackport 的 `ClientWaypointManager`）、模组自己的开关关闭、或
  反射解析失败时不干预 —— 全部返回「不干预」的安全值，VanillaBackport 换版本改
  内部 API 最多让功能失效，不会崩游戏。
- 坐船 / 矿车 / 家具座椅绝不能出现空的蓄力条：蓄力条优先要求
  `Ui.hasJumpableVehicle()`（库提供，按接口形状判定），而不是「有载具」。

### 2.6 退出按键

`ExitKeys` 在输入总线上注册两个回调：界面按键与鼠标按键。两者在
`ExitKeyScreen` 自己打开时都不动作（录制侧键不会把设置界面关掉），只在
`Ui.shouldCloseOnEsc(screen)` 的界面上生效，并尊重总开关。默认列表：
`key.mouse.4`（鼠标侧后键 —— 注意 `key.mouse.N` 从 1 数，GLFW button 3 对应
`key.mouse.4`）。手改 `tts.json` 里写错或重复的键名在加载时被静默丢弃。

## 3. 构建与发布

### 3.1 本地构建

```bash
# 1. 前置库 → mavenLocal（Gradle 配置期解析坐标）
cd "../Smile's Lib Box" && ./gradlew :1.21.1:publishToMavenLocal
# 2. 本模组
cd "../Smile's toolb" && ./gradlew :1.21.1:build      # 或 ./gradlew build
# 3. 把节点产物收敛成 build/libs/smile_toolb-<版本>.jar
python tools/build_release.py
# 开发客户端（根工程转发到节点）
./gradlew :1.21.1:runClient
```

JDK 21+（`deps.java_release=21`）。`org.gradle.jvmargs=-Xmx4G` 与
`-Dfabric.loom.ci=true`（跳过 sources 下载重映射）；并行与配置缓存刻意关闭。
版本钉在 `versions/1.21.1/gradle.properties`：loader 0.20.1、fabric-api
0.116.17+1.21.1、modmenu 11.0.5、libbox 1.0.28+1.21.1。

### 3.2 工具脚本

- `tools/build_release.py` —— 把节点 jar 复制到 `build/libs/`，核对
  `fabric.mod.json`（`minecraft ~1.21.1`、`smile_libbox >=1.0.28`、无 malilib
  残留）并报告 class 版本号。
- `tools/apply_pending.py` —— 把 `_mods_backup_smile/*.pending` 暂存包正式装进
  实例（游戏运行中 jar 被 javaw 锁住，更新一律先暂存、退出后换装）。旧的同前缀
  jar 挪进备份目录；文件仍被占用时退出码 2。

### 3.3 CI

`.github/workflows/build.yml`（push / pull_request 触发）：checkout、把库仓库
`Smile-Wood/Smiles-Lib-Box` 检出到 `.libbox`、gradle wrapper 校验、JDK 25
（microsoft）、在 `.libbox` 跑 `./gradlew :1.21.1:publishToMavenLocal`、
`./gradlew :1.21.1:build`、`python3 tools/build_release.py`、上传
`build/libs/*.jar`。

### 3.4 诊断开关

- `-Dsmile_toolb.selftest.open_config=true`（或环境变量
  `SMILE_TOOLB_SELFTEST_OPEN_CONFIG=1`）—— 启动时自动打开配置界面；
  `runClient` 会透传该属性。
- `-Dsmile_toolb.selftest.chat_draft=1` / `-Dsmile_toolb.selftest.dummy=1` ——
  启动时跑草稿存储 / 假人记录的纯 Java 自检。
- `-Dsmile_toolb.dummyIntervalTicks=N` —— 覆盖命令发送间隔。
- `-Dmixin.debug.verbose=true` / `-Dmixin.debug.export=true` —— 透传给开发客户端
  调 mixin（导出的类可反编译核对注入）。
- 启动日志值得 grep 的行：`Smile's toolb 已加载`、`讲述人已切换到系统语音引擎`、
  `系统语音讲述人已初始化（启用=…，在线音色=…）`、`Ui 后端：ready=…`、
  `状态条特性检测：…`、`聊天草稿：…`、`假人：…`。

## 4. 验证清单

每次发布前在真实客户端人工过一遍。任何一项失败：把 `logs/latest.log` 里
`smile_toolb` / `SmileTTS` 相关行发出来即可定位。

当前受测版本：**1.0.37**（前置库 **1.0.28**；Minecraft **1.21.1**）。

### 4.1 启动与注入

- [ ] 游戏能正常进主界面（没有 `Mixin apply for mod smile_toolb failed`）
- [ ] 日志出现 `Smile's toolb 已加载` 与 `讲述人已切换到系统语音引擎`
- [ ] 日志出现 `系统语音讲述人已初始化（启用=…，在线音色=…）`

### 4.2 配置界面

- [ ] 按 `F8` 能打开 **Smile's toolb 配置**；标题不能显示成 `smile_toolb.gui.title.configs`
- [ ] 顶部两个页签：**讲述人** / **杂项** 都在，当前页置灰；点另一页能换过去且不报错
- [ ] 控件行全是**原版材质**：开关是原版按钮、拖动条是原版滑条（悬停会变亮），
      右侧是原版 `重置` 按钮；界面里不应再出现纯色块画出来的控件
- [ ] 最右侧滚动条是**两层**：暗色轨道（背景）+ 带原版按钮贴图的滑块（前景）；
      完整可见，没有被控件或 `重置` 压住；427×240 与全屏各试一次
- [ ] 427×240 / 缩放 3：可视区 148px 应完整显示 **7 行**，最后一行下面只剩 ≤1px
      空隙，没有半截控件、也没有半截标签
- [ ] 滚轮一次走 2 整行，拖滑块 / 点轨道都吸附到整行，停下来后列表里全是完整行
- [ ] 两页切来切去：行高、列边界、滚动条长度都不变
- [ ] 窗口缩放、切全屏、切页签来回几次，行宽跟着变且不错位
- [ ] 拖语速滑条后 `config/smile_toolb/tts.json` 立即变化，下一条朗读就用新语速
- [ ] 滑条右侧的小按钮（占位字形 `T`）点一下 → 滑条变成数字输入框并自动聚焦；
      输入 `137` 回车 → 值变成 137、滑条回来、`tts.json` 同步；再点一次按钮应显示 `≡`
- [ ] 数字输入框按 `Esc` 应只丢弃输入、**不关界面**
- [ ] **点别处不会变回滑条**：点页签以外的空白、点别的行、点滚动条，输入框与已
      键入的内容都应留着（只失焦）；点回来能继续改。只有回车 / 再点 `≡` / `Esc`
      才结束
- [ ] 实时校验：键入 `abc` → 文字立刻**变红**；**鼠标移到输入框上**才弹红字
      tooltip，且只有一行「不合法的字符串！仅支持整数」；键入 `9999` → 红字 +
      「不合法的数字！仅支持1~50之间的数据」；清空 → 「不合法的字符串！仅支持
      整数」。**合法时不弹 tooltip**（否则挡住输入），鼠标移开则红字 tooltip
      消失、输入框里的红字保留
- [ ] **前置项联动**：关掉「保留经验条」→「高级状态条控制」整行变灰、点不动，
      悬停它第一行是该项说明、最后一行红字「要启用此项，你需要开启『保留经验
      条』」；重新开启前置项后立刻恢复。同类联动：关「启用系统语音」→
      语速/音量/单条最大字符数/进游戏自动开启讲述人一起禁用；关「保留聊天框内
      容」→ 草稿保留时长禁用；关「启用退出按键」→ 退出按键列表按钮禁用
- [ ] 非法值按回车：不写回配置、仍停在输入框；再点 `≡` 或关界面则丢弃这次输入
- [ ] 合法值（如 `7`）回车：红字消失、值写回、滑条回来、`tts.json` 同步
- [ ] **只要输入框的行**：「单条最大字符数」（讲述人页，0~1000）与「草稿保留
      时长」（杂项页，60~3600）**没有滑条、也没有右侧 `T`/`≡`**，控件列整条就是
      一个输入框，右边直接接 `重置`
- [ ] 这两行键入合法数字（如 `450`）后回车 → 值写回 `tts.json`；不按回车、直接
      点「完成」或按 Esc 关界面同样会写回（关界面就是保存点）
- [ ] 这两行键入越界值（如 `5000`）→ 立刻变红且不写回；此时直接关界面 → 这次
      输入被丢弃，显示恢复成原值，`tts.json` 不变
- [ ] **tooltip 是原版样式**：黑底 + 原版边框贴图（不是自绘边），跟随鼠标移动，
      靠近屏幕右/下边缘时自动翻到另一侧，长文本自动换行
- [ ] **配置项说明**：鼠标停在任意一行的**文字区**（不是滑条、不是重置键）应
      弹出该行说明；移到别行就换成别行的；移到控件区不弹；鼠标位置离文字区远
      了就消失
- [ ] `重置` 键在「值等于默认值」时是灰的，改过之后变可点；点它能把这一行恢复
      默认值
- [ ] 底部「全部重置」把所有行恢复默认值，并同步落盘
- [ ] 「音色：<当前音色>」按钮显示当前音色名；点进去是独立列表，不是长长的下拉

### 4.3 音色选择界面

- [ ] 列表能正常渲染、能滚动（滚轮）
- [ ] 点一行：立即切换 + 立即试听 + 按钮文字变化
- [ ] 搜索框能输入文字（输入事件直接对着 1.21.1 的 `EditBox` 签名写，出问题先
      看这里）
- [ ] `↑` / `↓` / 回车 有效，`Esc` 返回

### 4.4 退出按键映射（杂项）

- [ ] 「退出按键映射」开关默认开；关掉后侧键不再关界面
- [ ] 任意界面按鼠标侧后键 == 按 Esc（关闭当前界面）
- [ ] 录制过程中按侧键不会把设置界面自己关掉
- [ ] 退出按键那一行的按钮文字随条目数变化（`编辑（N 个）`），点进去是独立的
      按键列表界面
- [ ] 手改 `tts.json` 里的 `exitKeys` 后重启，效果与界面改一致

### 4.5 状态条控制（VanillaBackport，杂项）

通用：

- [ ] **坐在交互物体上不崩**（关键回归）：分别在**家具座椅**（mcwfurnitures 的
      椅子）、**船**、**矿车**上坐至少 3 秒，Render Frame 不应有任何异常。这三类
      都是「有载具但不可跳跃」，`LocalPlayer.jumpableVehicle()` 为 `null`；旧实现
      会因此崩掉
- [ ] 坐着椅子/船/矿车时快捷栏上方显示的是**经验条**（或定位条），**不是**空的
      跳跃蓄力条
- [ ] 同一场景下按住 Tab / 松开，切定位条与回经验条都正常，不崩
- [ ] 真正骑**马 / 骆驼**按空格：蓄力条照常出现，松开约 2.5 秒回经验条（说明修
      崩溃没把正常路径改坏）
- [ ] 「杂项」里能看到「使用旧版经验条动作」（默认开）与「高级状态条控制」（默认
      关）；**没装定位条 backport 模组时两个都不显示**
- [ ] 装了别的定位条类模组（名字带 locator / waypoint，或 Wayfarer）时，两个开关
      仍会出现，下方多一行「仅接管原版与 VanillaBackport」的说明；日志里能搜到
      `检测到外部定位条特性`
- [ ] 混进模组名带 locator 的无关模组：开关会显示属预期（启发式检测），但不影响
      其它功能
- [ ] 关闭第一项并保存：完全回到 backport 自己的行为
- [ ] 旁观者模式下不会画出一条空的经验条

VanillaBackport 1.2.2（针对性适配）：

- [ ] 日志里能搜到 `检测到 VanillaBackport 定位条` 与 `VanillaBackport 定位条接口
      解析成功`
- [ ] 「杂项」里开关下方显示「已适配 VanillaBackport 1.2.2：两个开关可直接控制
      定位条。」
- [ ] 只开第一项：附近有路径点时经验条背景与等级数字完整可见，定位条背景和路径
      点图标都不出现
- [ ] 两项都开：默认经验条；按住 Tab 时定位条背景 + 路径点图标一起出现，松开
      立即恢复经验条
- [ ] 两项都开：没有路径点时按 Tab 不会出现一条空的定位条背景
- [ ] 若 backport 的 `locator_display_info_bar` 被打开，界面出现一行提示；关掉后
      Tab 能显示完整定位条
- [ ] 骑乘但不按跳跃时是空的跳跃条（原版限制，不是回归）；按住跳跃时定位条不
      盖住蓄力条
- [ ] `F1` 隐藏界面时不会画出定位条

### 4.6 发声

- [ ] `Ctrl + B` 开启讲述人后，聊天/界面能听到系统语音（不是原版 SAPI 的机械音）
- [ ] `F9` 试听当前音色
- [ ] 切到在线音色（Edge）能出声；断网后自动退回本地音色而不是静默

### 4.7 保留聊天框内容（杂项）

配置位置：**杂项 → 保留聊天框内容**（默认开）、**草稿保留时长**（默认 600 秒）。
草稿文件在 `用户主目录/.smile_toolb/chat-drafts.json`，不同客户端实例（不同游戏
目录 / 不同启动器）读的是同一份，这就是「换客户端顶号重启」的实现方式；key 是
玩家填写的连接地址（大小写不敏感，带不带默认端口 `:25565` 视为同一台服务器）。
草稿清空后文件自动删除。两个客户端同时在线时每次读写都重新读盘合并，但仍不建
议并发编辑同一地址。**边界**：文本在 `ChatScreen#onClose` / `#removed()`（关闭
界面 / 断开 / 被踢）时落盘、提交消息时作废；直接强杀进程两个都走不到，最后一次
编辑会丢失。两个客户端若使用不同的系统账户，`user.home` 不同，也读不到同一份
文件。

- [ ] 进服务器，按 `T` 输入一段**未发送**的文字，Esc 关闭，再按 `T` —— 内容还在
- [ ] 保持上一条状态退出服务器，10 分钟内重进同一地址，按 `T` —— 内容还在
- [ ] 换一个客户端 / 启动器用同一账号顶号，进同一地址按 `T` —— 内容还在
- [ ] 把保留时长调到 60 秒，超时后再进，草稿应已丢弃
- [ ] 按 Enter 发送消息后重新打开聊天框，内容应为空（不会重复出现）
- [ ] 在两个不同地址的服务器各留一份草稿，互相不串
- [ ] 关掉「保留聊天框内容」后，不再写入也不再回填

### 4.8 快速召唤 / 删除假人（杂项）

配置位置：**杂项 → 召唤数量**（滑块，1~50，默认 20）、**假人发送间隔**（滑块，
1~100 tick，默认 10）、**快速召唤假人**、**删除假人**。需要服务端安装 Carpet、
`commandPlayer` 未关闭、当前玩家有权限；否则杂项里只显示一行「未检测到 Carpet
的 /player 命令」，按钮不出现。记录文件在 `用户主目录/.smile_toolb/dummies.json`，
按连接地址分组，全部删完自动删除。

- [ ] 进有 Carpet 的服务器，打开配置界面，确认能看到两个滑块与两个按钮
- [ ] **底部不随滚动**：把中间列表滚到底 / 滚到顶，两颗按钮与红字位置一动不动
- [ ] 按钮文字是「召唤假人」（不再带数量）；删除按钮带实时记录数「删除假人（N）」
- [ ] 拖滑条到 7，召唤按钮文字**不变**（数量只在上面的滑块里）
- [ ] **批量进行中两颗按钮一起变灰**：点「召唤假人」后立刻看底部 —— 两个按钮都
      点不动，同一行右侧出现红字「有进行中的批量执行任务」；队列发完（默认间隔
      约 10 秒）后自动恢复，红字消失
- [ ] 灰着的按钮悬停应有一行 tooltip；没有特别配原因时是「该选项暂不可用」
- [ ] 按住滑条左右拖动，数值应连续变化；松开后停止
- [ ] **间隔可调并立即生效**：把「假人发送间隔」调到 20 tick，点召唤后观察
      聊天/日志的发包节奏明显变慢（约 1 条/秒）；调到 1 tick 再试，应明显变快
      （也更容易被踢，只做短测）
- [ ] 点「召唤」，20 个假人在默认 10 tick 下约 10 秒建完，服务器出现 `bot_xxxx`
      （按名字在 Tab 列表里能认出来）；全程不应被「由于滥发消息而被踢出游戏」踢掉
- [ ] 再点一次召唤，应新增一批且名字不与上一批重复
- [ ] 让假人捡/穿几件物品后点「删除」，物品应先掉在地上，随后假人消失
- [ ] 删除后按钮变成「删除假人（0）」，`dummies.json` 应被删除
- [ ] 换客户端顶号重启，进同一地址，按钮应显示上一轮记录的数量（未删完时）
- [ ] **进服自动校准**：召唤几个假人 → 退出服务器 → 用 `/player <name> kill` 在
      服务端手动清掉其中 2 个（或直接重启服务器让假人消失）→ 重新进服，等约
      5 秒，日志应出现「假人：进服校准，移除 N 个已不存在的记录 [...]」，按钮上
      的数量随之减少
- [ ] 校准不应误删：刚进服时（5 秒内）不要把还在线的假人清掉；如果服务器没下发
      完 Tab 列表，日志应是「在线名单为空……本次跳过校准」，记录保持不变
- [ ] 在没有 Carpet 的服务器（或关掉 `commandPlayer`）打开界面：两颗按钮应灰着
      点不动，悬停提示「该选项暂不可用」

## 5. 已知边界与坑

- **聊天草稿**：强杀进程走不到 `onClose` / `removed()`，最后一次编辑会丢。
  不同系统账户 → 不同 `user.home` → 不同草稿文件。两个客户端对同一地址并发
  编辑靠每次读写重读盘合并，仍不建议。
- **假人**：原版 `disconnect.spam` 令牌桶约 20 条/秒；客户端与服务端 tick 错开时
  「每 tick 一条」就会抽干 —— 间隔保持 10 tick 及以上。召唤中途断线会作废剩余
  命令，已发出的假人仍留在服务器（下次进服校准会依在线名单修正记录）。假人名字
  随机，理论上可能与真实玩家重名，概率极低；重名时 Carpet 拒绝该条并有 warn。
  校准刻意等 5 秒、在线名单为空时跳过，避免误删记录。
- **状态条**：骑乘但不按跳跃时是空的跳跃条（原版限制，不是回归）。外部定位条
  检测是按名字的启发式，可能误报；此时开关显示但不起作用。backport 的
  `locator_display_info_bar` 要关掉，Tab 才能显示完整定位条。
- **TTS**：系统语音仅 Windows 10+；其他平台一律原版讲述人。Edge read-aloud 是
  非公开接口，随时可能变 —— 失败自动退回本地音色。PowerShell 辅助脚本每次启动
  重新释放，手改 `narrator_helper.ps1` 会丢。引擎连续失败 3 次标记不可用，直到
  某次重试成功（保存配置 / 打开配置界面会强制重试一次）。
- **配置**：`SmileConfig.get()` 会在 `Minecraft` 构造期间被访问（经讲述人工厂），
  早于入口点 —— 不要把配置加载挪到 client 入口。配置界面自检也不能在 client
  入口里构造完整 `ConfigSpec`（`Ui.narratorOff()` 会碰 `Minecraft.options`，那一
  阶段还是 null）；自检放在运行时做。
- **库就绪时机**：模组 client 入口的全部注册都经 `Ui.whenReady(...)` 推迟 ——
  直接注册曾被实测出「键位与 tick 回调被静默丢掉」，取决于入口点执行顺序。

## License

MIT，见 [LICENSE](LICENSE)。
