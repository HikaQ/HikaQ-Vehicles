# 希克的载具 · HikaQ's Vehicles

**简体中文** · [English](README_EN.md)　|　[下载预览版](https://github.com/HikaQ/HikaQ-Vehicles/releases) · [玩家指南](docs/player-guide.md) · [源码构建](#从源码构建) · [CC BY-NC 4.0 · 仅限非商用](LICENSE)

> **目前所有版本均为预览版，尚未发布正式版。** 功能和操作方式仍可能调整，欢迎在 [Issues](https://github.com/HikaQ/HikaQ-Vehicles/issues) 反馈问题。

在 Minecraft Java 版里驾驶歼-35A。坐进座舱，看仪表随飞行状态变化，也可以切到机外视角，和朋友一起飞编队、拉彩烟、拍航展。

![希克的载具宣传插画，歼-35A 飞越日落时的方块山谷](docs/branding/cover.png)

## 游戏实拍

| 跑道上的歼-35A | 第一人称座舱 | 空中机动 |
| :---: | :---: | :---: |
| [![跑道上的飞机](docs/screenshots/runway.png)](docs/screenshots/runway.png) | [![座舱仪表与抬头显示](docs/screenshots/cockpit.png)](docs/screenshots/cockpit.png) | [![从机尾看空中机动](docs/screenshots/loop.png)](docs/screenshots/loop.png) |

点击图片看原图。这三张图来自开发期间的游戏实拍，部分开启了光影。上方封面是宣传插画。

- **驾驶**　从地面滑行、起飞到着陆，座舱仪表和抬头显示会实时更新。机外能看到穿着当前原版皮肤的驾驶员。
- **声音**　从机头绕到机尾，可以听到进气啸声逐渐让位于喷流轰鸣。关上舱盖后，能听见风噪、起落架锁定和雨点声。在「音乐和声音」里调节「友好生物」音量。
- **弹舱**　按 **J** 打开机腹弹舱，飞行中按 **M** 逐枚发射。挂架释放、点火声和尾焰跟随发射动作。默认保护地形。
- **航展**　切换彩烟，观察加力尾焰、翼尖凝结尾迹和轮胎触地烟。下雨时，舱盖上会出现水珠。
- **拍摄**　内置座舱、追尾和环绕视角。另装 Flashback 后，还可以在回放里把镜头固定在机翼、机腹或机尾，让画面随飞机一起滚转。

## 安装

| 组件 | 版本 |
| --- | --- |
| Minecraft Java 版 | `1.21.1` |
| Java | 21 |
| [Fabric Loader](https://fabricmc.net/use/installer/) | 0.20.1 或更高 |
| [Fabric API](https://modrinth.com/mod/fabric-api) | 选 1.21.1 对应版本，测试使用 `0.116.18+1.21.1` |

1. 在 [Releases](https://github.com/HikaQ/HikaQ-Vehicles/releases) 页面找到最新的预览版（**Pre-release**），展开 **Assets**，下载 `HikaQ-Vehicles-*.jar`。安装模组只需下载这个文件，无需解压。
2. 把模组 JAR 和 Fabric API 的 JAR 放入当前游戏实例的 `mods` 文件夹，使用 Fabric 启动。更新时请移除旧版，旧文件名 `j35a` 与新版共用同一个模组 ID。
3. 联机时，服务器和每位玩家都要安装同版模组及对应的 Fabric API。普通游玩无需 Flashback、光影或专用地图。

## 第一次起飞

在创造模式搜索 **歼35A**，或在「工具与实用物品」里找鞘翅旁的小飞机。选中物品，在开阔平地上右键放置。换成空手，靠近机身中部，瞄准机身右键登机。

松开再按住 **W** 解除停放并加速。滑跑一段距离后，按 **↓** 抬头，离地后按 **G** 收起起落架。准备降落时再按一次 **G** 放下。

| 默认按键 | 操作 |
| --- | --- |
| **W / S** | 加大或减小油门，地面按 S 刹车 |
| **A / D** | 地面左右转向，空中左右偏航 |
| **↓ / ↑** | 抬头 / 低头 |
| **← / →** | 向左 / 向右滚转 |
| **空格** | 按住加力 |
| **G** | 收放起落架 |
| **P** | 在地面停放或在空中暂停，再按一次恢复 |
| **C / B** | 整体前掀舱盖 / 切换灯光 |
| **J / M** | 开关武器舱 / 飞行中发射一枚导弹 |
| **H / R** | 切换视角 / 镜头回正 |
| **= / -** | 拉近 / 拉远机外视角 |
| **N / I** | 显示或隐藏左侧提示 / 打开座舱菜单 |
| **V / U** | 切换彩烟 / 切换飞行特效 |
| **左 Shift** | 下机 |

按键可以在「选项 → 控制 → 按键绑定 → 希克的载具」调整。提示会跟随改键。若按 R 触发 Iris 重载光影，改绑其中一个功能即可。[查看联机交接说明](docs/player-guide.md#联机交接)

弹舱打开后可逐枚发射 4 枚霹雳-15。放轮落地、关舱并停放 3 秒即可补满。导弹爆炸默认保护方块，仍会伤害实体。[查看发射开关与地形保护指令](docs/player-guide.md#武器舱与地图保护)

## 从源码构建

用 **JDK 25** 运行 Gradle。当前 Fabric Loom 构建插件要求 JDK 25，编译目标仍为 Java 21。仓库已包含 Gradle Wrapper、游戏模型和贴图。首次构建需要联网下载依赖，普通构建无需安装 Blender 或 Python。

**Windows PowerShell**

```powershell
.\gradlew.bat clean build
```

**macOS / Linux**

```sh
chmod +x gradlew
./gradlew clean build
```

`build` 会运行项目检查。完成后，将 `build/libs/` 下的 `j35a-<版本>.jar` 放入游戏，文件名带 `-sources` 的包仅供阅读源码。

- [通用代码](src/main/java) 管理实体、飞行状态与网络同步。[客户端代码](src/client/java) 负责渲染、输入、仪表和回放兼容。
- [游戏资源](src/main/resources/assets/j35a) 包含运行时读取的 OBJ 和贴图。[美术源文件](assets-source) 包含可编辑的 Blender 工程和图标原稿。
- [测试](tests) 可用 `.\gradlew.bat check` 或 `./gradlew check` 单独运行。[工具](tools) 包含资源生成和发布脚本，详见[开发说明](docs/development.md)。

## 反馈与许可

遇到问题时，请在 Issues 里写明游戏、模组、Fabric Loader 和 Fabric API 的版本，附上复现步骤和预期效果。涉及画面或回放时，请注明是否使用光影或 Flashback。分享日志前请隐去用户名、服务器地址和令牌。

© 2026 HikaQ。本仓库采用 [CC BY-NC 4.0（署名－非商业性使用）](LICENSE)。允许非商业分享和改编。分享时请署名 HikaQ，附上[许可链接](https://creativecommons.org/licenses/by-nc/4.0/deed.zh-hans)并标明所做的修改。商业使用须另获授权。旧版及第三方内容的许可见[资源说明](ASSET-NOTICE.md)。

本项目是独立制作的 Minecraft 模组，与 Mojang 和 Microsoft 无关联，也未获其官方认可。
