# DokiMobs

## Flywheel-AIC · Minecraft 26.1.2

这个开发分支在 NeoForge 26.1.2.126 两端使用一个 DokiMobs JAR，提供 `dokimobs` 和 `dokimobs_aic`。请另装 Eyelib 21.1.42 和 [Flywheel-AIC](https://github.com/dalizi2333/Flywheel-AIC/tree/26.1.2/gpu-item-vertices)（`flywheel_aic` 版本范围 `[1.0.7.5,1.1)`）。不要重复安装原版 DokiMobs 或官方 Flywheel。原版的数据附件、资源名、变体、交互和包的授权条件保留。代码改动不改变已有美术的许可。

DokiMobs 仍决定哪些生物切换外观。Eyelib 继续载入资产、运行 Molang、计算骨骼、处理可见性和材质。适配器只接管世界里受支持的几何提交，把常驻网格、每帧姿态和材质交给 Flywheel。着色包启用时、非世界预览、隐身或描边等特殊情形沿用宿主路径。开发时可用 JVM 参数 `-Ddokimobs.aic.host=true` 强制对照。两端仍必须安装 AIC，专服不会创建渲染器。原有资源包保持原样。

服务端可通过 [Flywheel-AIC 的会话外观](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/gpu-item-vertices/docs/protected-actors.md) 将自制 FWS1/FWS2 模型绑定到 `dokimobs:body` 和目标实体 UUID。只向具有授权且正在跟踪该实体的观察者传输。服务端检查生物的 Doki 标记，客户端仍由 DokiMobs 判断本地变体能否显示。分组按公开骨架名匹配，骨架不合或授权失效时使用原有绘制。该功能不处理 `pack.cospack`。

### 构建与检查

使用 Java 25。先在 Flywheel-AIC 构建 `:flywheel-neoforge:jar`，再在本仓库执行以下命令。用绝对路径替换 `$fw`。Gradle 需要能够解析上游 Eyelib 和它依赖的 clientsmoke。

```powershell
./gradlew.bat :26.1.2:jar :26.1.2:molangCheck "-PflywheelJar=$fw"
```

[实机验收方法与边界](https://github.com/dalizi2333/Flywheel-AIC/blob/26.1.2/gpu-item-vertices/docs/actor-rendering.md)包含同场景对照。光影测试随主线的 `actors/run.ps1` 运行，使用 `-Mode host -ClientMods $iris,$sodium,$colorwheel -ShaderPack $pack`。不要同时指定强制宿主开关。探针单独统计主画面和阴影事件，并在资源重载前后核实实际后端。这里的 `verification` 只供本机开发运行，不进入发布 JAR。以下为上游项目介绍。

**Breathe new charm into your blocky companions!**

[![Join our Discord](https://badgen.net/discord/members/GTGGduKNhs?icon=discord&color=7289DA)](https://discord.gg/GTGGduKNhs)

DokiMobs is a Minecraft visual refresh mod powered by `eyelib`, bringing stylized 3D models, textures, and expressive animations to classic Minecraft creatures across Forge (`1.20.1`) and NeoForge (`1.21.1`, `26.1.2`).

## License / 协议说明

This project separates licensing between **source code** and **art/visual assets** (本项目对**代码**与**美术资产**采用分离授权)：

| Scope / 范围 | License / 协议 | Details / 说明 |
| --- | --- | --- |
| **Source Code / 代码** | [MIT License](LICENSE) | `src/main/java/**`, build scripts, templates, mixin configs, `data/**`, `lang/**` |
| **Art & Visual Assets / 美术资产** | [CC BY-SA 4.0](LICENSE-ASSETS) | `src/main/resources/pack.png`, `bbmodels/**`, `dokimobs/cospack/**`, `textures/**`, `animations/**`, `models/**`, `items/**`, `eyelib/**` |

- **Code (`MIT`)**: You may freely use, modify, and distribute the source code under the terms of the [MIT License](LICENSE).
- **Art Assets (`CC BY-SA 4.0`)**: All models, textures, animations, icons, and `.bbmodel` / `.cospack` assets are licensed under [Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)](https://creativecommons.org/licenses/by-sa/4.0/) — attribution is required and adaptations must be shared under the same (or a compatible) license. See [LICENSE-ASSETS](LICENSE-ASSETS) for the full legal text.
