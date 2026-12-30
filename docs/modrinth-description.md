<p align="center">
<img width="400" height="250" alt="logo1" src="https://cdn.modrinth.com/data/cached_images/0f6be0260aa44df0c446028690b055f48f522590.jpeg" />
</p>
<div style="text-align:center;">
  <h1>AtomChat</h1>
  <p align="center">
    <em>A phone-app style chat experience for Minecraft, powered by Skija.</em>
  </p>

  <p align="center">
    <img alt="MC" src="https://img.shields.io/badge/MC-1.21.1%20%7C%201.20.1-green" />
    <img alt="Loaders" src="https://img.shields.io/badge/Loaders-Forge%20%7C%20Fabric%20%7C%20NeoForge-orange" />
    <img alt="Side" src="https://img.shields.io/badge/Side-Client%20required%20%7C%20Server%20optional-blue" />
    <img alt="OS" src="https://img.shields.io/badge/OS-Windows%20%2F%20Linux%20x64-lightgrey" />
    <img alt="Java" src="https://img.shields.io/badge/Java-17%2B%20%7C%2021%2B-yellow" />
    <img alt="License" src="https://img.shields.io/badge/License-MIT-brightgreen" />
  </p>
</div>

AtomChat replaces the vanilla chat screen with a phone-style panel for public chat, private conversations and rich media. Its interface is vector-drawn with Skija and does not depend on vanilla chat textures.

**Client required · Server optional.** A server install adds hosted media, shared reactions, profile sync and server-provided content. Windows x64 and Linux x64 use separate JARs. The Linux package passed a WSL Skija native-load and CPU-raster smoke test; full Minecraft UI/GPU verification is pending.

---

<table>
<tr>
<td width="65%" valign="top">

<h2>💬 Chat & Private Conversations</h2>

- Public and private chats share one panel, with rounded bubbles, real player names and skin avatars.
- Unread markers, per-conversation drafts and optional per-server or per-world history keep conversations organized.
- Quote replies, rich text, chat filters, blocking and a multi-line composer are built in.

</td>

<td width="35%" valign="top" align="center">

<img alt="Chat"
src="https://cdn.modrinth.com/data/cached_images/b0a054356a5557f830c7dcac0b67b57cf15ffec3_0.webp"
width="250">

</td>
</tr>
</table>

<br>

<table>
<tr>
<td width="65%" valign="top">

<h2>🖼️ Media & Reactions</h2>

- Send images and looping GIFs; browse emoji, kaomoji and stickers; react to messages with standard emoji.
- Pick, paste or drag images into chat. Messages use the `[[CICode]]` protocol shared by the E33Chat / ChatImage family.
- Images use server hosting when available and enabled. Since 1.2.6, a failed hosted upload reports the reason without automatically sending the file to a public image host. External hosting remains available when server hosting is confirmed unavailable or disabled. Shared reactions require AtomChat on the server.

</td>

<td width="35%" valign="top" align="center">

<img alt="Media"
src="https://cdn.modrinth.com/data/cached_images/f8c81b86b1e5d91bd47751d3fa90e6a008ab7563_0.webp"
width="250">

</td>
</tr>
</table>

<table>
<tr>
<td width="65%" valign="top">

<h2>👤 Profiles & Personalization</h2>

- Customize your profile signature and banner. Saved custom avatars still appear in AtomChat style; E33Chat style uses player skins. On AtomChat servers, profile details sync to other AtomChat players, and profile images are stored per world.
- Choose a theme, adjust interface colors live and use a custom wallpaper.

</td>

<td width="35%" valign="top" align="center">

<img alt="Profiles"
src="https://cdn.modrinth.com/data/cached_images/cbd44e62eb41a2365c9f0f8db2642497b96384ed_0.webp"
width="250">

</td>
</tr>
</table>

<br>

<table width="100%">
<tr>

<td width="100%" valign="top">

<h2>✨ Effects &amp; Sounds</h2>

<ul>
<li>Notification banners highlight mentions, quotes and whispers.</li>
<li>Optional phrase-triggered effects add hearts, birthday cakes or fireworks.</li>
<li>Notification and interface sounds have separate controls.</li>
</ul>

</td>

</tr>
</table>

---

<h2>✅ Compatibility</h2>

| Mod / protocol | Compatibility |
| --- | --- |
| `[[CICode]]` — [E33Chat](https://www.curseforge.com/minecraft/mc-mods/e33chat) / [ChatImage](https://www.curseforge.com/minecraft/mc-mods/chatimage) | Image-message protocol interoperability |
| [ChatHeads](https://www.curseforge.com/minecraft/mc-mods/chat-heads) | Compatibility with Hud |
| [Chat Animation](https://www.curseforge.com/minecraft/mc-mods/chatanimation) | Compatibility with Hud |
| Nickname / display-name plugins | Best effort; unrecognized formats may appear as system messages |
| [EasyBot-MCDR](https://mcdreforged.com/en/plugin/easybot_mcdr/introduction) | Common QQ relay formats are recognized |
| [Quark](https://www.curseforge.com/minecraft/mc-mods/quark) | Known issue: the emote menu may not appear |

---

<h2>⚙️ Configuration & Storage</h2>

Expand for the client and server configuration paths and data locations.

<h3>📁 Client Configuration & Local Content</h3>

| Path | Contents |
| --- | --- |
| `config/atomchat/atomchat-client.json` | Client settings; created on first launch. |
| `atomchat/client/avatar/avatar.*` | Custom profile avatar (`png`, `jpg`, `jpeg` or `webp`). |
| `atomchat/client/banner/banner.*` | Custom profile banner (`png`, `jpg`, `jpeg` or `webp`); stored directly in `config/atomchat/`. |
| `atomchat/cache/debug/` | Avatar sampling images written in debug mode. |
| `atomchat/client/emotes/` | Your own stickers (`png`, `jpg`, `jpeg` or `gif`); unlimited by default, with an optional `emoteMax` cap. |
| `atomchat/client/history/` | Optional JSONL chat history, saved per server or world; off by default. |
| `atomchat/client/wallpaper/wallpaper.*` | Custom panel wallpaper (`png`, `jpg`, `jpeg` or `webp`). |


<h3>📦 Client Runtime Data</h3>

| Path | Contents |
| --- | --- |
| `atomchat/cache/images/` | Chat image cache, capped at 500 files / 100 MB; files unused for 7 days are removed. View or clear it under Settings → About. |
| `atomchat-data/packs/<server-key>/` | Sticker packs downloaded from servers. |
| `atomchat-data/avatars/` | Player avatars received from servers. |


<h3>🖥️ Server Configuration & Data</h3>

| Path (relative to the server game directory) | Contents |
| --- | --- |
| `config/atomchat/atomchat-server.json` | Server hosting, capacity and server-pack settings. |
| `atomchat/server/emotes/` | Sticker source offered to players; separate from a player's own `emotes/` folder. |
| `atomchat-data/media/` | Chat images and GIFs hosted by the server. |
| `atomchat-data/avatars/` | Player avatars uploaded to the server. |
| `<world save>/atomchat/profiles/documents/` | Synced profile records, one per player UUID. |
| `<world save>/atomchat/profiles/images/` | World-scoped copies of synced profile images. |

---

<h2>🖥️ For Server</h2>

A server install enables hosted media and profiles, shared message reactions, and server-provided stickers and quick phrases.

<div class="spoiler" data-title="Hosting, profiles & server packs">

<h3>⚙️ Configuration</h3>

The server creates `config/atomchat/atomchat-server.json` on first launch. Edit it directly or use `/atomchat gui` in-game (permission level 2).

<h3>🗂️ Media & Profile Hosting</h3>

- `hostingEnabled` is on by default.
- New server configurations since 1.2.6 default to 8 MiB per hosted image, with a hard limit of 16 MiB. Existing configured limits are preserved; set `maxFileKb` to `8192` to use the new default. Media storage defaults to 512 MB and retention to 7 days. Set `retentionDays` to `0` to keep hosted media indefinitely.
- Custom profile images have a separate 64 MB per-world limit and are not removed by temporary media cleanup.
- Hosted files travel over the Minecraft connection; AtomChat opens no HTTP port.

<h3>🎁 Server Packs</h3>

- `packEnabled` is on by default.
- The server can offer up to 32 sticker files / 8 MB and up to 20 quick phrases of 200 characters each.
- Put server stickers in `atomchat/server/emotes/`. The server icon and MOTD can provide the server identity shown in the client.

</div>

---

<h2>❓ FAQ</h2>

<div class="spoiler" data-title="Frequently asked questions">

- **Is the server mod required?** No. The client mod works on its own. A server install enables hosted media, profile sync, shared reactions and server packs.

- **Where do images go?** With server hosting enabled, images are stored on that server and kept according to its retention settings. Since 1.2.6, failed hosted uploads report the reason instead of automatically uploading to a public image host. When server hosting is confirmed unavailable or disabled, uploads use uguu.se; those links expire after roughly three hours. Images upload only when you choose, paste or drag a file, but recipients may save or forward them. Chat history may also be saved locally by players who enable it. Do not send sensitive content.

- **Can I include AtomChat in a modpack?** Yes, under the MIT license. Keep the [third-party notices](https://github.com/NoWordz/AtomChat-Mod/blob/main/THIRD_PARTY_NOTICES.md) with the distributed files.

</div>


<h2>📱 Feedback</h2>

- Issues and suggestions: [Issues](https://github.com/NoWordz/AtomChat-Mod/issues)
- Full documentation: [Wiki](https://github.com/NoWordz/AtomChat-Mod/wiki)