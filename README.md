**简体中文** · [English](README_EN.md)

<p align="center">
  <img src="docs/assets/atomchat-banner.png" width="480" alt="AtomChat 头图">
</p>

<h1 align="center">AtomChat</h1>
<p align="center"><em>基于 Skija，为 Minecraft 带来手机应用风格的聊天体验。</em></p>

<p align="center">
  <a href="https://github.com/NoWordz/AtomChat-Mod/releases"><strong>下载</strong></a> ·
  <a href="https://github.com/NoWordz/AtomChat-Mod/wiki/快速上手">快速上手</a> ·
  <a href="https://github.com/NoWordz/AtomChat-Mod/wiki">使用文档</a> ·
  <a href="CHANGELOG.md">更新日志</a>
</p>

## 这是什么

AtomChat 为 Minecraft 加入手机风格的聊天面板和可自定义的聊天 HUD。客户端配合 AtomLib 即可使用。多人服也可以安装 AtomChat，为玩家托管图片、同步档案，并下发表情包和常用语。

## 主要功能

- **公聊与私聊**：用气泡、头像和会话查看消息，引用回复或提及玩家，接收通知横幅。进游戏按 `T` 输入消息，按 `Y` 打开面板。快捷键可在 Minecraft 的按键绑定中修改。
- **图片、表情与分享卡片**：粘贴或拖入图片，发送 GIF 和表情包，也能用卡片分享坐标和物品。服务器也装 AtomChat 时可同步表情反应。 [图片消息与传输路线](docs/wiki/图片消息与传输路线.md)
- **聊天 HUD**：在游戏画面中查看最近的消息、头像和图片预览。可保留最多十条、设置自动消失时间，或切回原版聊天。
- **外观、布局与动效**：混搭主题、气泡和壁纸预设，使用自定义壁纸，调整配色、模糊和不透明度，也可以移动和缩放面板、调整通知横幅位置及转场。 [外观与配置](docs/wiki/外观与配置.md)

## 兼容性

| Minecraft | 加载器 | Java | 安装侧 | 必需前置 |
| --- | --- | --- | --- | --- |
| 26.3 | Fabric Loader 0.19.3+ | 25 | 客户端，服务端可选 | Fabric API 0.160.5+，客户端需 AtomLib |
| 26.2 | Fabric Loader 0.18.4+ | 25 | 客户端，服务端可选 | Fabric API 0.152.1+，客户端需 AtomLib |
| 26.1.2 | Fabric Loader 0.18.4+ | 25 | 客户端，服务端可选 | Fabric API 0.145.4+，客户端需 AtomLib |
| 1.21.11 | Fabric Loader 0.17.3+ | 21 | 客户端，服务端可选 | Fabric API 0.139.4+，客户端需 AtomLib |
| 1.21.1 | Fabric Loader 0.16.9+ | 21 | 客户端，服务端可选 | Fabric API，客户端需 AtomLib |
| 1.21.1 | NeoForge 21.1+ | 21 | 客户端，服务端可选 | 客户端需 AtomLib |
| 1.20.1 | Fabric Loader 0.16.10+ | 17 | 客户端，服务端可选 | Fabric API 0.92.6+，客户端需 AtomLib |
| 1.20.1 | Forge 47+ | 17 | 客户端，服务端可选 | 客户端需 AtomLib |

表中依赖下限适用于主线构建。现有 GitHub Releases 附件仍使用打包时的依赖要求。

1. 从 [AtomChat 预览版](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview.r1) 和 [配套 AtomLib](https://github.com/NoWordz/AtomLib-Mod/releases/tag/v0.8.0) 下载与游戏版本、加载器匹配的 JAR。若使用 [AtomChat 稳定版](https://github.com/NoWordz/AtomChat-Mod/releases/latest)，请使用该发行页提供的 AtomLib。
2. 把两份 JAR 放进客户端实例的 `mods/`。Fabric 还需要安装对应 Minecraft 版本的 Fabric API。
3. 如需启用服务器功能，在服务器的 `mods/` 里放入匹配的 AtomChat JAR 并重启。Fabric 服务端也需要 Fabric API。 [服主手册](docs/wiki/服主手册.md)

### 可选联动

- **TrChat 2.5.2** 可通过服务端桥接在 AtomChat 中显示只读频道，发言和切换频道继续使用服务器原有命令。 [TrChat](https://github.com/TrPlugins/TrChat/releases/tag/v2.5.2) · [频道桥接](docs/TRCHAT_CHANNEL_BRIDGE.md)
- [E33Chat](https://github.com/NoWordz/Chat-Mod-E) 和 [ChatImage](https://github.com/kitUIN/ChatImage) 与 AtomChat 使用相同的 `[[CICode]]` 图片消息协议。

替换聊天界面的模组或部分服务器聊天格式可能需要额外配置。Fabric 1.21.11 和 26.x 上，No Chat Reports 与第三方聊天插件同时使用的场景仍待联测。 [常见问题排查](docs/wiki/常见问题排查.md)

## 开发与构建

从仓库根目录运行以下命令，使用 Python 和表中对应的 JDK。示例为 Windows 上的 Fabric 26.3 构建，其他三个新增 Fabric 目标可替换 `platforms/` 下的目录名。

```powershell
python tools/fetch_atomlib_input.py --lock versions/atomlib-fabric-ports.json --output build/fabric-ports/atomlib-input-path
python tools/frontend_contract_ci.py build platforms/26.3-fabric build/fabric-ports/maven --mode fabric-port
```

JAR 位于所选目标的 `build/atomlib-consumer/libs/`。Fabric 1.21.1、NeoForge 和 Forge 的构建输入与命令见 [构建工作流](.github/workflows/build.yml)。 [项目状态](docs/STATUS.md)

## 第三方组件与致谢

| 项目或贡献者 | 用途或贡献 |
| --- | --- |
| [AtomLib](https://github.com/NoWordz/AtomLib-Mod) | 界面渲染、布局和原生库加载 |
| [Skija](https://github.com/HumbleUI/Skija)、[HumbleUI Types](https://github.com/HumbleUI/Types) | 通过 AtomLib 提供 Skia 绘制与几何类型 |
| [Yoga](https://www.yogalayout.dev/) 与 [LWJGL](https://www.lwjgl.org/) | 通过 AtomLib 提供布局引擎和 Java 绑定 |
| [FlatLaf](https://github.com/JFormDesigner/FlatLaf)、[Native File Dialog Extended](https://github.com/btzy/nativefiledialog-extended) | 文件选择界面与 Windows 原生文件对话框 |
| [Tabler Icons](https://tabler.io/icons)、[Lucide](https://lucide.dev/)、[Feather](https://feathericons.com/) | 聊天与设置界面的图标 |
| [Android 开源项目 Rhea](https://android.googlesource.com/platform/frameworks/base/+/25e0813/data/sounds/notifications/material/ogg/Rhea_48k.ogg)、[GallerShades](https://freesound.org/people/GallerShades/sounds/83704/) | 通知音与振动音效素材 |
| [ChatMiaoPT-Meow](https://github.com/ChatMiaoPT-Meow) | 分享卡片 API，以及位置、物品、红包和互动卡片在 Fabric、NeoForge、Forge 三端的初版实现。 [PR #3](https://github.com/NoWordz/AtomChat-Mod/pull/3) |

完整出处与许可见 [第三方声明](THIRD_PARTY_NOTICES.md)。

## 许可证

AtomChat 采用 [MIT 许可证](LICENSE)。Copyright © 2026 E33EPUS（扭曲）。
