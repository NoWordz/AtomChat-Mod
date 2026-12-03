[简体中文](README.md) · **English**

<p align="center">
  <img src="docs/assets/atomchat-banner.png" width="480" alt="AtomChat banner">
</p>

<h1 align="center">AtomChat</h1>
<p align="center"><em>A phone-app style chat experience for Minecraft, powered by Skija.</em></p>

<p align="center">
  <a href="https://github.com/NoWordz/AtomChat-Mod/releases"><strong>Download</strong></a> ·
  <a href="https://github.com/NoWordz/AtomChat-Mod/wiki/Getting-Started">Getting started</a> ·
  <a href="https://github.com/NoWordz/AtomChat-Mod/wiki/English">Documentation</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

## What it is

AtomChat adds a phone-style chat panel and a customizable chat HUD to Minecraft. Players can use it with AtomLib on the client. Multiplayer servers can also install AtomChat to host images, sync profiles, and share stickers and quick phrases.

## Features

- **Public and private chat.** Follow conversations with message bubbles and player avatars, quote messages, mention players, and receive notification banners. Press `T` to type or `Y` to open the panel. You can change the shortcuts in Minecraft's key bindings.
- **Pictures, stickers, and share cards.** Paste or drag in pictures, send GIFs and stickers, and share coordinates and items as cards. Install AtomChat on the server to sync emoji reactions. [Media and transfers](docs/wiki/Media-and-Transfers.md)
- **Chat HUD.** See recent messages, avatars, and image previews while playing. Keep up to ten messages on screen, set when they disappear, or switch back to vanilla chat.
- **Appearance, layout, and motion.** Mix theme, bubble, and wallpaper presets or use your own wallpaper. Adjust colors, blur, opacity, panel size and position, banner placement, and transitions. [Appearance and configuration](docs/wiki/Appearance-and-Config.md)

## Compatibility

| Minecraft | Loader | Java | Install on | Required dependencies |
| --- | --- | --- | --- | --- |
| 26.3 | Fabric Loader 0.19.3+ | 25 | Client, optional on server | Fabric API 0.160.5+, AtomLib on client |
| 26.2 | Fabric Loader 0.18.4+ | 25 | Client, optional on server | Fabric API 0.152.1+, AtomLib on client |
| 26.1.2 | Fabric Loader 0.18.4+ | 25 | Client, optional on server | Fabric API 0.145.4+, AtomLib on client |
| 1.21.11 | Fabric Loader 0.17.3+ | 21 | Client, optional on server | Fabric API 0.139.4+, AtomLib on client |
| 1.21.1 | Fabric Loader 0.16.9+ | 21 | Client, optional on server | Fabric API, AtomLib on client |
| 1.21.1 | NeoForge 21.1+ | 21 | Client, optional on server | AtomLib on client |
| 1.20.1 | Fabric Loader 0.16.10+ | 17 | Client, optional on server | Fabric API 0.92.6+, AtomLib on client |
| 1.20.1 | Forge 47+ | 17 | Client, optional on server | AtomLib on client |

The table lists dependency minimums for main-branch builds. Existing GitHub Releases files retain their original dependency requirements.

1. Download the JARs for your Minecraft version and loader from the [AtomChat preview](https://github.com/NoWordz/AtomChat-Mod/releases/tag/v1.0.0-Preview.r1) and the [matching AtomLib release](https://github.com/NoWordz/AtomLib-Mod/releases/tag/v0.8.0). If you use a [stable AtomChat release](https://github.com/NoWordz/AtomChat-Mod/releases/latest), use the AtomLib JAR listed on that release page.
2. Put both JARs in your client instance's `mods/` folder. On Fabric, also install Fabric API for your Minecraft version.
3. To enable server features, add the matching AtomChat JAR to the server's `mods/` folder and restart. Fabric servers also need Fabric API. [Server owner guide](docs/wiki/Server-Owner-Guide.md)

### Optional integrations

- **TrChat 2.5.2** can show read-only channels in AtomChat through a server bridge. Players use the server's existing commands to talk and switch channels. [TrChat](https://github.com/TrPlugins/TrChat/releases/tag/v2.5.2) · [Channel bridge](docs/TRCHAT_CHANNEL_BRIDGE.md)
- [E33Chat](https://github.com/NoWordz/Chat-Mod-E) and [ChatImage](https://github.com/kitUIN/ChatImage) use the same `[[CICode]]` image message protocol as AtomChat.

Chat screen replacements and some server chat formats may need extra configuration. No Chat Reports paired with third-party chat plugins still needs integration testing on Fabric 1.21.11 and 26.x. [Troubleshooting](docs/wiki/Troubleshooting.md)

## Development

Run these commands from the repository root with Python and the JDK listed in the table. This example builds Fabric 26.3 on Windows. For the other three newer Fabric targets, change the project directory under `platforms/`.

```powershell
python tools/fetch_atomlib_input.py --lock versions/atomlib-fabric-ports.json --output build/fabric-ports/atomlib-input-path
python tools/frontend_contract_ci.py build platforms/26.3-fabric build/fabric-ports/maven --mode fabric-port
```

The JAR goes to `build/atomlib-consumer/libs/` under the selected target. See the [build workflow](.github/workflows/build.yml) for the Fabric 1.21.1, NeoForge, and Forge inputs and commands. [Project status](docs/STATUS.md)

## Third-party components and acknowledgements

| Project or contributor | Use or contribution |
| --- | --- |
| [AtomLib](https://github.com/NoWordz/AtomLib-Mod) | UI rendering, layout, and native library loading |
| [Skija](https://github.com/HumbleUI/Skija), [HumbleUI Types](https://github.com/HumbleUI/Types) | Skia drawing and geometry types provided by AtomLib |
| [Yoga](https://www.yogalayout.dev/) and [LWJGL](https://www.lwjgl.org/) | Layout engine and Java bindings provided by AtomLib |
| [FlatLaf](https://github.com/JFormDesigner/FlatLaf), [Native File Dialog Extended](https://github.com/btzy/nativefiledialog-extended) | File picker styling and native Windows file dialogs |
| [Tabler Icons](https://tabler.io/icons), [Lucide](https://lucide.dev/), [Feather](https://feathericons.com/) | Icons in chat and settings |
| [Android Open Source Project Rhea](https://android.googlesource.com/platform/frameworks/base/+/25e0813/data/sounds/notifications/material/ogg/Rhea_48k.ogg), [GallerShades](https://freesound.org/people/GallerShades/sounds/83704/) | Audio sources for notifications and vibration |
| [ChatMiaoPT-Meow](https://github.com/ChatMiaoPT-Meow) | Share Card API and the first implementations of location, item, red packet, and interactive cards for Fabric, NeoForge, and Forge. [PR #3](https://github.com/NoWordz/AtomChat-Mod/pull/3) |

See the [third-party notices](THIRD_PARTY_NOTICES.md) for full attribution and licenses.

## License

AtomChat is [MIT-licensed](LICENSE). Copyright © 2026 E33EPUS (扭曲).
