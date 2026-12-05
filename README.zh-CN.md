# Smile's toolb

[English](README.md)

Fabric 模组（Minecraft 1.20.1 ~ 26.2，**一个 jar 通用**），只依赖前置库 `Smile's Lib Box`。当前功能：把 Minecraft 自带讲述人的音色替换为系统语音。

## 功能

- **讲述人** —— 本地 OneCore / SAPI5 音色（纯离线）与 Edge 神经语音（联网），配置界面可切换；引擎失败一律回退原版讲述人，不会静默。
- **状态条控制**（1.21.9+ / VanillaBackport）—— 固定使用旧版经验条，或按场景在经验条 / 定位条 / 蓄力条之间自动切换。
- **保留聊天框内容** —— 关闭后重开、退服重进、换客户端顶号都会回填未发送的输入；判定只按连接地址。
- **战斗辅助** —— 护甲锁与地形守卫、按延迟自动算提前量的重锤猛击、砸完被弹飞后恢复飞行。
- **快速召唤假人** —— 批量召唤 / 删除 Carpet 假人，数量与发送间隔可调。
- **退出按键映射** —— 把任意键盘 / 鼠标键映射成 Esc。
- **配置界面** —— 声明式页面由前置库用原版 widget 渲染，不需要第三方 GUI 库。

## 使用

1. 安装本模组 jar + **Smile's Lib Box**（与目标游戏版本匹配的那个 jar）。Mod Menu 可选，只多一个「配置」按钮。
2. 游戏内按 **F8** 打开配置界面，**F9** 试听当前音色，或在「按键设置 → Smile's toolb」中改键。
3. 原版讲述人默认关闭，按 **Ctrl + B** 切换，或开启「启动时自动开启讲述人」。
4. 配置界面两页：**讲述人**（总开关、语速、音量、字符上限、音色选择、试听）与**杂项**（状态条、聊天草稿、假人、退出键）。保存即生效，不用重启。
5. 文件在 `.minecraft/config/smile_toolb/`：`tts.json`（配置）、`voices.json`（音色缓存）、`cache/edge_*.mp3`（临时音频）、`narrator_helper.ps1`（辅助脚本，每次启动重建）。

系统语音需要 Windows 10 及以上，其他平台自动回退原版讲述人；在线音色需要联网。

## 前置库

`Smile's Lib Box` 按游戏版本出 jar，其 `smile_libbox.api` 是纯 Java 层，因此本模组保持单 jar、常量池零 `net/minecraft` 引用。依赖写法：`modImplementation "smile_libbox:smile_libbox:1.0.26+1.20.1"`，并在 `fabric.mod.json` 声明 `"depends": { "smile_libbox": "*" }`。版本判断与适配代码都在库里，详见其 README。

验证记录与逐版本检查清单见 [`VERIFY.zh-CN.md`](VERIFY.zh-CN.md)。

## 构建

先构建并发布前置库，再构建本模组（Gradle 配置期会解析依赖坐标）：

```bash
cd "../Smile's Lib Box" && ./gradlew build publishToMavenLocal
cd "../Smile's toolb" && ./gradlew build
cd "../Smile's toolb" && python tools/build_release.py   # 收敛成一个 jar
```

本机 JDK 21+ 即可（两个节点分别按 17 / 21 编译）；只有库的 26.2 包另需 JDK 26 的 `javac`。启动开发客户端：`./gradlew :1.20.1:runClient`。

## License

MIT，见 [LICENSE](LICENSE)。
