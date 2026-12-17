# 开发说明 · Development notes

[中文首页](../README.md) · [English](#english) · [English README](../README_EN.md)

## 构建与检查

用 JDK 25 运行仓库里的 Gradle Wrapper。`.\gradlew.bat --version` 可以查看实际 JVM。Loom 1.19.7 需要 JDK 25，Java 编译目标是 21。首次构建会下载 Gradle、Minecraft 和 Fabric 依赖。

| 任务 | Windows PowerShell | macOS / Linux |
| --- | --- | --- |
| 构建并运行检查 | `.\gradlew.bat clean build` | `./gradlew clean build` |
| 运行全部检查 | `.\gradlew.bat check` | `./gradlew check` |
| 只测飞行控制 | `.\gradlew.bat flightChecks` | `./gradlew flightChecks` |
| 启动开发客户端 | `.\gradlew.bat runClient` | `./gradlew runClient` |

[测试](../tests) 通过 [Gradle](../build.gradle) 注册为独立检查任务。只跑 `test` 会漏掉这些检查。开发客户端的工作目录为 `run-1.21.1/`。

## 修改资源

- 运行时读取 [OBJ、材质与座舱配置](../src/main/resources/assets/j35a/models/entity)。只改 Java 时直接构建即可。请保留 OBJ 原文件，避免上传指向其他存储服务的占位文件。
- [Blender 工程](../assets-source/j35a.blend) 用 Blender 5.2 保存，已嵌入贴图。编辑工程后，游戏仍会读取仓库里的 OBJ。导出时请保留分组名和材质名，检查动画部件与座舱位置。
- [模型生成脚本](../tools/build_aircraft.py) 从代码重新生成模型、贴图和工程，会覆盖输出目录里的同名文件。请在单独的工作副本中运行。外部 Python 依赖见 [requirements-assets.txt](../tools/requirements-assets.txt)。可用 `J35A_ASSET_PYTHON` 指定安装依赖的 Python 可执行文件。
- [原始图标](../assets-source/branding) 可用 `java tools/BuildIcons.java` 转换为模组标志和物品贴图。
- [弹舱内壁和弹体贴图](../tools/BayFinishAtlas.java) 用 `java tools/BayFinishAtlas.java` 生成。挂架和弹体网格在 `WeaponBayRenderer` 里构建。编辑贴图时请保留右下角白色区域，五金件和尾焰在这里采样。

运行 `java tools/TouchdownMask.java` 生成接地烟雾和导弹烟迹的透明度贴图。烟迹沿长度方向平铺，位置来自游戏或 Flashback 的移动记录。

### 更新音效

提交的 Ogg 可直接用于构建。重新合成时需要 NumPy 和带 libvorbis 的 FFmpeg。运行 `python tools/aircraft_audio.py` 后，用 `./gradlew jetAudioChecks` 检查资源和混音状态。弹舱锁止、挂架释放和点火读取已同步的舱门行程、释放进度与余弹数。机内外的音量、音高和触发条件由 `JetMix` 控制。模型生成器在导出前用 `aircraft_highlights.py` 修整前机身和翼根受光。

## 整理发布包

GitHub Release 只上传模组 JAR。下述 ZIP 和校验文件用于本地归档。

在 [gradle.properties](../gradle.properties) 和两份玩家指南中同步版本，构建成功后从根目录运行 `python tools/package_github.py`。此步骤只用 Python 标准库。脚本把独立 JAR、中英文玩家包、源码包和 `SHA256SUMS` 写到 `release/github/downloads/`。源码清单在[打包脚本](../tools/package_github.py)中维护。添加新的文件类型、工具或文档后，记得检查源码包是否包含它们。发布前请检查新保存的 Blender 工程中是否包含本地路径。

## English

Run the Gradle Wrapper with **JDK 25**. Check the selected JVM with `./gradlew --version`. Loom 1.19.7 requires JDK 25 and the mod targets Java 21. The first build downloads Gradle, Minecraft and Fabric dependencies.

Run `./gradlew clean build` for a full build, `./gradlew check` for all checks, or `./gradlew flightChecks` for flight controls only. Use `.\gradlew.bat` instead of `./gradlew` in PowerShell. The [checks](../tests) are separate Gradle tasks wired into `check`. Running `test` alone skips them. The `runClient` task uses `run-1.21.1/` as its working directory.

### Editing assets

- The renderer loads the [OBJ, materials and cockpit configuration](../src/main/resources/assets/j35a/models/entity). Keep the actual OBJ in the checkout. Java changes do not require regenerating art.
- The [editable scene](../assets-source/j35a.blend) was saved in Blender 5.2 with packed textures. Changes to the scene only appear in-game after export. Preserve group and material names, then check animations and cockpit alignment.
- The [asset generator](../tools/build_aircraft.py) rebuilds the scene from code and can overwrite the model, textures and Blender file. Use a separate working copy. Install the [asset dependencies](../tools/requirements-assets.txt) in an external Python environment and set `J35A_ASSET_PYTHON` to its interpreter if needed.
- Run `java tools/BuildIcons.java` to generate the mod logo and inventory texture from the [icon artwork](../assets-source/branding).
- Run `java tools/BayFinishAtlas.java` to regenerate the [bay and projectile atlas](../tools/BayFinishAtlas.java). The rack and projectile meshes live in `WeaponBayRenderer`. Keep the lower right tile white for tinted fittings and the exhaust.

Run `java tools/TouchdownMask.java` to generate the touchdown and missile smoke masks. The latter tiles along the path sampled from live or recorded motion.

### Sound design

The checked-in Ogg files are ready to build. To regenerate them, install NumPy and FFmpeg with libvorbis, run `python tools/aircraft_audio.py`, then `./gradlew jetAudioChecks`. The `JetMix` class controls gain, pitch and transitions. Bay locks, rack release and ignition use synchronized door travel, release progress and store count. The model generator runs `aircraft_highlights.py` to finish the forebody and wing roots before export.

### Packaging

Upload only the mod JAR to the GitHub release. The ZIP files and checksums below are for local archiving.

Update [gradle.properties](../gradle.properties) and both player guides together. After a successful build, run `python tools/package_github.py` from the repository root with Python 3.10 or later. It uses the standard library and writes a standalone JAR, bilingual player bundle, source archive and `SHA256SUMS` to `release/github/downloads/`. Update the [packaging list](../tools/package_github.py) when adding new file types, tools or documentation. Check newly saved Blender scenes for local paths before publishing.
