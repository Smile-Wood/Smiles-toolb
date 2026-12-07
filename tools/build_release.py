#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把版本节点的产物收敛成**一个**发行 jar：build/libs/smile_toolb-<版本>.jar。

本模组锁定 Minecraft 1.21.1：
  聊天草稿 / 退出键 / 上下文条这些注入点要直接对着 MC 的方法签名写，
  所以不再维护「零 net.minecraft 引用、一个 jar 覆盖全部版本」那套前提，
  产物就是 1.21.1 这一个节点编出来的那一份。
  前置库 Smile's Lib Box 仍然是多版本产物（1.20.1 ~ 26.2）。

脚本做三件事：
  1. 找到版本节点的产物并复制到 build/libs/；
  2. 核对 fabric.mod.json 的 depends：minecraft 范围必须是 ~1.21.1、
     前置库版本门槛必须是 1.0.28，且不能残留 malilib；
  3. 报告 class 版本号（Java 21 起可加载）。

用法：先 ./gradlew :1.21.1:build，再 python tools/build_release.py
"""

import glob
import json
import re
import shutil
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TARGET_VERSION = "1.21.1"
EXPECTED_MINECRAFT = "~1.21.1"
MIN_LIBBOX = "1.0.28"
OUT = ROOT / "build" / "libs"


def mod_version():
    """当前 mod 版本，取自 gradle.properties（产物名就是 smile_toolb-<它>.jar）。"""
    for line in (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith("mod.version="):
            return line.split("=", 1)[1].strip()
    raise SystemExit("gradle.properties 里没有 mod.version")


def node_jar():
    """取版本节点的产物。build/libs 里常留着历次构建的旧 jar，
    优先要文件名等于当前版本号的那一个。"""
    wanted = "smile_toolb-%s.jar" % mod_version()
    candidates = sorted(glob.glob(str(ROOT / "versions" / TARGET_VERSION / "build" / "libs" / "smile_toolb-*.jar")))
    if not candidates:
        raise SystemExit("找不到 %s 节点的产物，先跑 ./gradlew :%s:build"
                         % (TARGET_VERSION, TARGET_VERSION))
    for path in candidates:
        if Path(path).name == wanted:
            return Path(path)
    print("注意：没有 %s，退回该节点最新的其它产物" % wanted)
    return Path(candidates[-1])


def main():
    source = node_jar()
    OUT.mkdir(parents=True, exist_ok=True)
    target = OUT / source.name
    shutil.copyfile(source, target)

    with zipfile.ZipFile(target) as z:
        names = z.namelist()
        meta = json.loads(z.read("fabric.mod.json").decode("utf-8"))
        sample = next(n for n in names if n.endswith(".class"))
        major = struct.unpack(">H", z.read(sample)[6:8])[0]
        entry_count = len([n for n in names if not n.endswith("/")])

    depends = meta.get("depends", {})
    problems = []
    if depends.get("minecraft") != EXPECTED_MINECRAFT:
        problems.append("minecraft 范围不是 %s：%r" % (EXPECTED_MINECRAFT, depends.get("minecraft")))
    if depends.get("smile_libbox") != ">=%s" % MIN_LIBBOX:
        problems.append("前置库门槛不是 >=%s：%r" % (MIN_LIBBOX, depends.get("smile_libbox")))
    if "malilib" in depends:
        problems.append("depends 里还留着 malilib")
    if problems:
        raise SystemExit("；".join(problems))

    print("已生成 %s" % target)
    print("  class 版本 %d（Java %d 起可加载）、%d 个条目"
          % (major, major - 44, entry_count))
    print("  depends: %s" % depends)
    print("  目标版本: Minecraft %s" % TARGET_VERSION)


if __name__ == "__main__":
    main()
