# 资产与依赖记录

[English](#english)

© 2026 HikaQ。除另有标注外，本次修订中 HikaQ 有权授权的代码、文档和随附资源（包括模型和贴图）采用 [CC BY-NC 4.0](LICENSE)。分享原作或改编作品时，请署名 HikaQ，附上[许可链接](https://creativecommons.org/licenses/by-nc/4.0/deed.zh-hans)并标明所做的修改。商业使用须另获授权。

第三方素材、依赖及工具沿用各自的许可。项目使用的 [Fabric 示例骨架](https://github.com/FabricMC/fabric-example-mod/blob/1.20/LICENSE) 原有的 CC0 声明仍然有效。旧版保留发布时的许可，包括已按 [MIT 许可证](https://github.com/HikaQ/HikaQ-Vehicles/blob/a31fd0458d8c8152961b2b6b1b26eea1dad1955a/LICENSE) 发布的 filming.143。

| 内容 | 制作 / 来源 | 交付范围 |
|---|---|---|
| H 标志与歼-35A 物品图标 | 使用 OpenAI 图像生成工具创作，原图位于 `assets-source/branding/`，用 `java tools/BuildIcons.java` 编译为游戏贴图 | JAR 包含 256×256 标志和 32×32 物品贴图 |
| 项目封面 | 使用 OpenAI 图像生成工具，参考本项目游戏截图与 H 标志创作的宣传插画 | `docs/branding/cover.png`，仅随源码提供 |
| README 游戏截图 | 项目开发版实拍，跑道、座舱、机动分别来自 filming.139、140、129 | `docs/screenshots/`，仅随源码提供。图片中的游戏及第三方内容归相应权利人所有 |
| 飞机网格、座舱、飞行员、起落架与喷口 | `tools/aircraft_surfaces.py` 与 `tools/build_aircraft.py` 原创曲面及结构，保存 Blender 工程 | 包含源工程及游戏资源 |
| 面板、灰色涂装、低可视标记、玻璃、尾焰和烟雾纹理 | `tools/aircraft_materials.py`、`tools/aircraft_paint.py` 和 `tools/build_smoke.py` 原创程序绘制 | 包含 |
| 舱盖水珠、滑动水痕与轮胎水雾 | 原创 `canopy_rain` 着色器和 `RainEffects` 动画，复用模组已有的透明粒子纹理 | 包含 |
| 机尾热浪 | 原创 `heat_haze` 着色器和 `HeatHaze` 动画，运行时采样局部游戏画面 | 包含代码，无额外贴图 |
| 动态尾焰、白色凝结尾迹、翼面薄雾 | 本项目运行时绘制；`tools/build_flight_effect_textures.py` 原创解析柔边遮罩 | 包含代码与纹理 |
| 主轮触地烟 | `tools/TouchdownMask.java` 生成原创噪声遮罩，游戏按落点与经过时间绘制 | 包含代码与纹理 |
| 代码 | 本项目实现，基于原有 Fabric 骨架迭代 | 包含源码 |
| 参考照片、三视图及新闻页面 | 仅作外形参考 | 未随项目分发 |
| Gradle Wrapper | Gradle 项目，Apache License 2.0，许可文本位于 `gradle/wrapper/gradle-wrapper.jar` 内的 `META-INF/LICENSE` | 随源码提供 |
| Fabric Loader / API | Fabric 项目 | 运行依赖，通过官方渠道安装 |
| Iris / Sodium / Flashback | 对应项目 | 可选组件，单独安装 |
| Complementary Reimagined r5.10 | [Complementary](https://www.complementary.dev/reimagined/) | 用于实机预览，不重新打包 shader ZIP |
| Minecraft 游戏资源与运行库 | Mojang/Microsoft 及对应第三方 | 仅本地缓存，不收入发布包 |

模型从空网格构建，未提取 DCS、战争雷霆、其他模组或付费商城的飞机模型、座舱或贴图。涂装标记与机型名称用于非官方游戏表现，不表示相关单位授权或背书。

## English

© 2026 HikaQ. Unless otherwise noted, [CC BY-NC 4.0](LICENSE) applies to the code, documentation and bundled assets, including models and textures, that HikaQ has the right to license in this revision. When sharing the work or an adaptation, credit HikaQ, link to the [license](https://creativecommons.org/licenses/by-nc/4.0/) and indicate any changes. Commercial use requires separate permission.

Earlier releases retain their original terms, including the [MIT License](https://github.com/HikaQ/HikaQ-Vehicles/blob/a31fd0458d8c8152961b2b6b1b26eea1dad1955a/LICENSE) for the published filming.143 release. Third-party materials, dependencies and tools retain their own licenses.

- The aircraft mesh, cockpit, pilot, animations, textures and visual effects were created for this project. The source distribution includes an editable Blender scene and asset scripts. Reference photos, drawings and news material are excluded.
- The logo, inventory artwork and illustrated cover were created using OpenAI image generation tools. The cover is based on the mod's in-game screenshots and logo. The three screenshots in the repository show development builds filming.139, filming.140 and filming.129. Rights in the game and third-party content shown remain with their respective owners.
- The original [Fabric example project](https://github.com/FabricMC/fabric-example-mod/blob/1.20/LICENSE) retains its CC0 dedication. The Gradle Wrapper uses Apache License 2.0, included in the wrapper JAR at `META-INF/LICENSE`.
- Minecraft, Fabric Loader, Fabric API, Iris, Sodium, Flashback and shader packs are distributed separately under their own terms. No affiliation or endorsement by their respective owners is implied.
