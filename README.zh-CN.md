# Smile's toolb

[English](README.md) · [开发者交接 / Developer handover](HANDOVER.zh-CN.md)

Fabric **客户端**模组，面向 **Minecraft 1.21.1**（当前版本 1.0.37），依赖前置库
`Smile's Lib Box`。最初的功能是把原版讲述人的音色替换为系统语音，现在还带了几个
提升体验的客户端小工具。

## 功能

- **讲述人** —— 本地 OneCore / SAPI5 音色（纯离线）与 Edge 神经语音（联网），配置界面
  可切换；引擎失败一律回退原版讲述人，不会静默。
- **状态条控制**（VanillaBackport）—— 固定使用旧版经验条，或按场景在经验条 /
  定位条 / 蓄力条之间自动切换。
- **保留聊天框内容** —— 关闭后重开、退服重进、换客户端顶号都会回填未发送的输入；
  判定只按连接地址。
- **快速召唤假人** —— 批量召唤 / 删除 Carpet 假人，数量与发送间隔可调。
- **退出按键映射** —— 把任意键盘 / 鼠标键映射成 Esc。
- **配置界面** —— 声明式页面由前置库用原版 widget 渲染，不需要第三方 GUI 库。

## 使用

1. 安装本模组 jar + **Smile's Lib Box**（与目标游戏版本匹配的那个 jar）。Mod Menu 可选，
   只多一个「配置」按钮。
2. 游戏内按 **F8** 打开配置界面，**F9** 试听当前音色，或在「按键设置 → Smile's toolb」
   中改键。
3. 原版讲述人默认关闭，按 **Ctrl + B** 切换，或开启「启动时自动开启讲述人」。
4. 配置界面两页：**讲述人**（总开关、语速、音量、字符上限、音色选择、试听）与
   **杂项**（状态条、聊天草稿、假人、退出键）。保存即生效，不用重启。
5. 文件在 `.minecraft/config/smile_toolb/`：`tts.json`（配置）、`voices.json`（音色缓存）、
   `cache/edge_*.mp3`（临时音频）、`narrator_helper.ps1`（辅助脚本，每次启动重建）。
   聊天草稿与假人记录放在用户主目录 `~/.smile_toolb/`（`chat-drafts.json`、
   `dummies.json`），不同启动器共用。

系统语音需要 Windows 10 及以上，其他平台自动回退原版讲述人；在线音色需要联网。

## 前置库

`Smile's Lib Box` 按游戏版本出 jar，其 `smile_libbox.api` 是纯 Java 层。依赖写法：
`modImplementation "smile_libbox:smile_libbox:1.0.28+1.21.1"`，并在 `fabric.mod.json`
声明 `"depends": { "smile_libbox": "*" }`（本模组要求 `>=1.0.28`）。库覆盖
Minecraft 1.20.1 ~ 26.2，配置界面的版本绑定适配都在库里；本模组锁定 1.21.1 ——
聊天草稿、退出键、讲述人工厂这些注入点要直接对着该版本的方法签名写。

## 构建

先构建并发布前置库，再构建本模组（Gradle 配置期会解析依赖坐标）：

```bash
cd "../Smile's Lib Box" && ./gradlew :1.21.1:publishToMavenLocal
cd "../Smile's toolb" && ./gradlew :1.21.1:build
cd "../Smile's toolb" && python tools/build_release.py   # 收敛成单 jar
```

本机 JDK 21+ 即可（Minecraft 1.21.1 面向 Java 21）。启动开发客户端：
`./gradlew :1.21.1:runClient`。

构建记录、架构说明与完整的游戏内验证清单见 [`HANDOVER.zh-CN.md`](HANDOVER.zh-CN.md)。

## License

MIT，见 [LICENSE](LICENSE)。
