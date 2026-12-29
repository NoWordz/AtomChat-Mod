# Release Notes

## v1.2.6

- 修复原生玩家聊天正文被客户端格式化模组转换成纯文字后可能残留玩家名前缀的问题
- 新服务器默认单张图片托管上限提高至 8 MiB，保留 16 MiB 硬上限；托管失败时提示原因，不再自动上传到公共图床
- 增加文件选择器的窗口焦点、全屏状态及后端诊断信息，完善 SDL 全屏焦点保护

----

- Fixed a duplicated player-name prefix when a client formatter flattens native player chat
- Raised the default hosted-image limit for new servers to 8 MiB, retaining the 16 MiB hard limit. Hosted upload failures now report the reason rather than automatically uploading to a public image host
- Added file-picker diagnostics for window focus, fullscreen state, and backend selection, and improved SDL fullscreen focus protection

## v1.2.5

- 仅个人档案保留默认头像描边，扩展头像框仍可使用。
- 内置字体的聊天气泡和消息胶囊正文改用 400 字重，玩家名和显式粗体保持原样。
- 修复自己的普通公聊已确认且仍在当前会话记录中时，相同签名和展示内容的重复回显可能多出气泡或误确认下一条同文消息的问题。

----

- Only profiles retain the default avatar outline. Custom avatar frames are still supported.
- Chat bubbles and message capsules now use the bundled font at weight 400. Player names and explicitly bold text retain their original weights.
- While your confirmed public message remains in the current session’s history, an identical signed replay no longer adds a second bubble or confirms your next identical send.

## v1.2.4

- 在 HUD 编辑器中拖动聊天框四角可等比缩放整个聊天 HUD，缩放比例随原版 GUI 缩放生效。
- 修复在线玩家名称仅含格式码时返回会话列表可能崩溃的问题。
- 使用 Tab、Shift+Tab 或方向键选择指令候选时，列表自动滚动到选中项。
- 聊天 HUD 会临时避开 MiniHUD 左下角的信息行。
- 修复与 Modern UI 同装时，部分文字和头像可能出现横向噪点的问题。

----

- Drag a corner of the chat HUD in the editor to scale it proportionally on top of the vanilla GUI scale.
- Fixed a crash when returning to the conversation list with formatting-only player names.
- Command suggestions scroll to the selected entry when using Tab, Shift+Tab or the arrow keys.
- The chat HUD moves temporarily to avoid MiniHUD info lines in the lower left.
- Fixed horizontal artifacts on text and avatars when using Modern UI.

## v1.2.3

- 修复折叠存储或清理分组后打开聊天历史时的崩溃。
- 支持附属模组转发实时消息和打开独立界面，使用 Voice 0.3.0 时请同步更新客户端与服务端的 AtomChat。

----

- Fixed a crash when opening chat history with the storage or cleanup group collapsed.
- Added live messaging and standalone screens for add-ons. Update AtomChat on clients and servers when using Voice 0.3.0.

## v1.2.2

- 减少公屏筛选、折叠重复消息和接收新消息时的重复计算。
- 图片加载时显示环形图标，开启动画时均衡和极致档旋转，性能档保持静止。

----

- Reduced repeated work when filtering public chat, grouping repeated messages and receiving new messages.
- Images now show a loading ring. With animations enabled, it spins on Balanced and Ultra and stays still on Performance.

## v1.2.1

- 修复与 Diorama 同装时的启动崩溃，保留路标点击操作。
- 私聊保留附加按钮，第三方聊天控件可接收滚轮操作。
- 使用 IMBlocker 时，长文本换行和恢复长草稿后预编辑框跟随光标。
- Java 附属可为文字气泡添加右键动作，读取该条消息的展示正文。
- 按住聊天链接时打开菜单或图片预览，松开鼠标不再误触链接。
- 修复加载字体许可文件时的资源路径报错。

----

- Fixed a startup crash with Diorama and preserved waypoint clicks.
- Whispers retain attached buttons, and third-party chat widgets receive scroll events.
- With IMBlocker, the composition window follows the caret after wrapping or restoring a long draft.
- Java add-ons can register context menu actions for text bubbles and read the selected message’s displayed text.
- Releasing the mouse after a menu or image preview takes over no longer activates the chat link underneath.
- Fixed a resource path error when loading the font license.

## v1.2.0

- 游戏运行时添加或修改预设，设置页会自动刷新，导入失败时会提示原因。
- 客户端和服务端配置支持热重载，编辑冲突时可以重新加载或确认覆盖。
- 新主题从选中的卡片向外展开，壁纸和面板尺寸一起过渡，关闭动效即可直接切换。
- 内置壁纸选中即显示，自定义预设在后台并行准备壁纸和文件。
- 在「高级」的实验性内容中可开启系统字体，默认仍使用内置 Noto。
- 桌面端优先使用系统文件选取器，并改善 Sway 全屏下的键盘焦点。
- 修复自定义预设壁纸可能导致的启动崩溃。
- 减少重复绘制以及图片缓存、表情预览和服务端图片清理的磁盘访问。 [@rianfalltwilight-lab · PR #6](https://github.com/NoWordz/AtomChat-Mod/pull/6)

----

- Add or edit presets while playing to refresh the list automatically and see why an import failed.
- Client and server settings reload automatically, with a choice to reload or overwrite conflicting edits.
- Themes spread out from the selected card as the wallpaper and panel size change together, or switch instantly with animations off.
- Built-in wallpapers appear immediately, and custom presets prepare wallpaper pixels and files in parallel.
- Enable system fonts in the experimental section under Advanced, or keep the default bundled Noto.
- Desktop file pickers prefer native dialogs with improved keyboard focus on full-screen Sway.
- Fixed a startup crash involving custom preset wallpapers.
- Reduced repeated drawing and disk access for image caching, emote previews and server media cleanup. [@rianfalltwilight-lab · PR #6](https://github.com/NoWordz/AtomChat-Mod/pull/6)

## v1.1.0

- 改善公聊、私聊、昵称、头像和本机回显的识别，兼容 No Chat Reports、No Chat Restrictions、Chat Heads 与受测的 TrChat 格式。修复 Paper 自定义公聊回显重复。
- 管理员可从粘贴的样例标记字段来生成聊天模板。修复含空格的装饰名和重启后的私聊历史归属。
- 修复 IMBlocker 中文输入焦点、OpenGL 闪烁和仅允许 Windows 启动的问题。安装 Emojiful 时会提示冲突。
- 客户端需要与 Minecraft 版本及加载器匹配的 AtomLib。Android 推荐 AtomLib 0.8.4 或更新版本，部分渲染器的进世界崩溃仍待复验。 [AtomLib 下载](https://github.com/NoWordz/AtomLib-Mod/releases)

----

- Improved public and private chat attribution, display names, avatars, and outgoing echo handling with No Chat Reports, No Chat Restrictions, Chat Heads, and the tested TrChat formats. Fixed duplicate outgoing echoes from Paper’s custom public chat renderer.
- Admins can mark fields in a pasted sample to create a chat template. Fixed display names containing spaces and private history attribution after restarting.
- Fixed Chinese input focus with IMBlocker, OpenGL flickering, and the Windows-only startup restriction. An in-game notice reports the Emojiful conflict.
- Clients need AtomLib for the same Minecraft version and loader. Use AtomLib 0.8.4 or later on Android. World rendering crashes on some Android renderers still need retesting. [AtomLib downloads](https://github.com/NoWordz/AtomLib-Mod/releases)

## v1.0.0-Preview.r4

> Android 模拟器中自动下载和失败重试已通过，但 Krypton Wrapper 下进入世界仍会发生原生渲染崩溃；Android 渲染兼容尚未通过验收。

- 修复非 Windows 客户端被启动检查直接拒绝的问题。
- 原生库自动下载中或下载失败时可继续使用原版聊天，下载成功后无需重启即可启用 AtomChat。
- 打开面板或服务端设置时可查看下载状态并重试，等待期间保留最新服务端设置。
- 修复进入世界提前加载原生图标，以及 Windows 加载失败后快捷键没有提示的问题。
- 修复原生库尚未就绪时，资源重载清理提前创建绘图对象导致启动卡住的问题。
- Android 客户端请使用同 Minecraft 版本、同加载器的 AtomLib 0.8.4 或更新版本。

----

> Automatic downloads and failure retries passed on an Android emulator, but entering a world with Krypton Wrapper still causes a native rendering crash; Android rendering compatibility remains unverified.

- Fixed the startup check rejecting non-Windows clients.
- Keep using vanilla chat while native libraries download or a download fails; AtomChat becomes available after successful preparation without restarting.
- View native preparation status and retry when opening the panel or server settings, retaining the latest server settings while waiting.
- Fixed early native icon loading on world join and missing feedback after Windows native loading failures.
- Fixed startup getting stuck when resource reload cleanup created drawing objects before native preparation completed.
- Android clients should use AtomLib 0.8.4 or later for the matching Minecraft version and loader.

## v1.0.0-Preview.r3

- 保存外观预设时可以命名，预设缩略图会显示对应的壁纸。
- 壁纸可从同一张图分别保存横屏和竖屏构图，拖动边角可调整选区，头像与壁纸都可用右侧拖动块微调缩放。
- 壁纸裁切顶部的横屏和竖屏按钮居中，并使用统一的悬停和按压动效。
- 表情和常用语每格滚轮平滑滚动一行。
- 「聊天与通知」的「特效」页更名为「高级」，在其中的「实验性内容」可开启 Markdown 模式，聊天面板、历史和聊天 HUD 均支持。
- 自定义壁纸在背景不透明度为 100% 时显示原图色彩，降低数值时逐渐变暗。
- 点击面板空白收起指令补全后，可以继续输入。
- 优化 Vulkan 和 OpenGL 的面板模糊处理。
- 客户端需安装同 Minecraft 版本、同加载器的 AtomLib 0.8.0 或更新版本。 Forge 和 NeoForge 建议使用 AtomLib 0.8.3，以获得专用服务端的 Yoga 模块加载修复。

----

- Name new appearance presets and see their saved wallpapers in the thumbnails.
- Save portrait and landscape wallpaper crops from one image, resize the selection with its handles, and fine-tune avatar or wallpaper zoom from the right side.
- The portrait and landscape buttons at the top of the wallpaper cropper are centered and use matching hover and press animations.
- Emoji and quick phrases scroll one row per wheel step with the chat page's smooth animation.
- The Effects tab is now Advanced. Enable Markdown Mode under Experimental Content to format messages in the chat panel, history, and HUD.
- Custom wallpapers show their original colors at 100% background opacity and darken as the setting is lowered.
- Keep typing after clicking blank space to dismiss slash command suggestions.
- Streamlined panel blur rendering on Vulkan and OpenGL.
- Clients require AtomLib 0.8.0 or later for the matching Minecraft version and loader. Use AtomLib 0.8.3 on Forge and NeoForge for the dedicated-server Yoga module loading fix.

## v1.0.0-Preview.r2

- 聊天框和通知横幅共用 HUD 布局编辑器。两个组件可独立拖动，聊天框移到右半屏时会自动镜像。
- 改善会话卡片高亮过渡。滑动模式下，常规面板由下向上滑入。在面板外按下并松开才关闭。
- 传送复用坐标定位针，关于页改用外链图标，网页链接随强调色。
- 启用服务器扩展后，可以通过加密连接使用登录、注册和账号绑定弹窗。
- 减少聊天 HUD 和面板的 OpenGL 绘制开销。
- 八端客户端需安装同 Minecraft 版本、同加载器的 AtomLib 0.8.0 或更新版本。

----

- Chat HUD and notification banners share a layout editor, with independent dragging and automatic mirroring for the chat HUD on the right side.
- Conversation cards have smoother hover highlights. In slide mode, the regular panel enters from the bottom. A press and release outside closes the panel.
- Teleport uses the coordinate pin. The About page uses external-link icons and accent-colored links.
- Server extensions can enable encrypted sign-in, registration, and account-linking dialogs.
- Reduced OpenGL rendering overhead in the chat HUD and panel.
- All eight client builds require AtomLib 0.8.0 or later for the matching Minecraft version and loader.

## v1.0.0-Preview.r1

**新增**

- 附属模组可以在聊天列表添加频道和折叠组，并扩展个人资料、设置等界面。
- 支持 Minecraft 1.20.1 Fabric，客户端需安装 Fabric API 和同版本的 AtomLib 0.8.0 或更新版本。

**更改**

- 私聊标题和设置页共用边距、点阵及折叠交互。

**修复**

- 修复 Fabric 1.20.1 上 WATUT 截图重绘时 HUD 布局编辑器的背景闪烁。
- 改进 Fabric 1.20.1 全屏选取文件及返回游戏时的焦点和输入恢复。
- 恢复四个新版 Fabric 目标的防刷屏与调试命令。
- 搜索消息时向上滚动查看更早的结果，向下查看更新的结果。
- 修复旧 1.21.1 端私聊反应只回给一方及 Fabric 头像更新范围的问题。
- 修复频道撤权后留在空白页、退场菜单重复触发和附属绘制干扰 HUD 的问题。

----

**Added**

- Add-ons can create channels and foldable groups and extend profiles, settings, and other screens.
- Added Fabric support for Minecraft 1.20.1, with Fabric API and a matching AtomLib 0.8.0 or later required on the client.

**Changed**

- The Private Chats header now uses the same spacing, dots, and folding interaction as Settings.

**Fixed**

- Fixed background flicker in the HUD layout editor during WATUT screenshot capture on Fabric 1.20.1.
- Improved focus and input recovery when returning to the fullscreen game from the file picker on Fabric 1.20.1.
- Restored duplicate-message folding and the debug command on the four newer Fabric targets.
- Scroll up to find older search matches and down to find newer ones.
- Fixed one-sided private-chat reactions on 1.21.1 and restricted Fabric avatar updates to compatible clients.
- Fixed blank pages after channel access is revoked, repeat actions on closing menus, and add-on drawing failures affecting the HUD.

## v1.0.0-Preview

**安装**

- Fabric、Forge、NeoForge 客户端需要同加载器的 AtomLib 0.8.0 或更新版本。

**变更**

- 修复部分服务器的位置分享双卡片及物品分享附带多余文字。
- 新的联机聊天历史按地址区分，保留以前的历史文件。
- 修复 NeoForge 组合服务端的 TrChat 频道注册冲突。
- 更新八套预设配色，移除澄蓝和暮紫，统一半透明主题的面板和卡片不透明度。
- 蓝、青柠等不透明主题的面板、卡片和胶囊更易区分，重选主题即可应用。
- 滚动卡片和消息在边缘渐隐，滚到头时完整显示。
- 外观附属自行添加设置项。
- 减少面板、历史和物品图标的重复工作，复用外观预设的行布局。
- 简中和英文内置界面文案省略末尾句号。
- 诊断日志分类型异步写入，默认省略聊天原文和精确坐标。

**Fabric 补发**

- 增补 Fabric 1.21.11、26.1.2、26.2 和 26.3 安装包，客户端搭配同一 Minecraft 版本的 AtomLib 0.8.0。
- 真实聊天插件与 No Chat Reports 的组合仍待联测。

----

- Fabric, Forge, and NeoForge clients require AtomLib 0.8.0 or newer for the matching loader.
- Fixed duplicate location cards and extra text from item shares on some servers.
- New multiplayer history uses the server address while preserving older history files.
- Fixed a TrChat channel registration conflict on hybrid NeoForge servers.
- Updated eight theme palettes, retired Clear Blue and Dusk Purple, and standardized panel and card opacity for translucent presets.
- Opaque themes such as Blue and Lime have clearer panel, card, and capsule colors. Reselect a preset to apply its updated palette.
- Scrollable cards and messages fade near the edges and appear in full at the ends of the list.
- Appearance add-ons add their own settings.
- Reduced repeated work in panels, history, and item icons, and reused row layouts on the appearance preset page.
- Built-in English and Simplified Chinese UI copy omits final periods.
- Diagnostic logs are categorized and written asynchronously, omitting chat bodies and exact coordinates by default.

**Fabric distribution update**

- Added Fabric JARs for 1.21.11, 26.1.2, 26.2, and 26.3. Clients use the AtomLib 0.8.0 JAR for the same Minecraft version.
- Combinations of No Chat Reports and third-party chat plugins are pending integration testing.

## v0.9.8

**新增**

- 附属 Mod 可用 Java 预览接口扩展输入栏、菜单、导航和设置，JEI 示例提供物品卡片查配方。
- 管理员可在服务端设置上传并裁切公屏头像。

**更改**

- HUD 缩小展示特殊卡片，打开 AtomChat 面板即可操作。
- 传送卡片将接受和拒绝绑定到具体请求者，公屏头像跟随全局圆角。

**修复**

- 修复字体测宽结果串用，以及面板变化后偶尔复用旧模糊底图的问题。

**性能**

- 均衡档降低高强度背景模糊和大面板阴影的内部采样。

----

**Added**

- Add-ons can use the Java preview API to extend the composer, menus, navigation, and settings, with a JEI example for item card recipe lookups.
- Server administrators can upload and crop the public chat avatar.

**Changed**

- The HUD displays compact special cards, with actions available inside the AtomChat panel.
- Teleport actions target the named requester, and the public chat avatar follows the global corner radius.

**Fixed**

- Fixed mixed font measurements and stale background blur after panel changes.

**Performance**

- Reduced internal sampling for strong background blur and large panel shadows in Balanced quality.

## v0.9.7

**新增**

- 聊天支持位置、装备、红包和互动分享卡片，工具菜单可分享当前位置和主手物品。 [分享卡片贡献](https://github.com/NoWordz/AtomChat-Mod/pull/3)
- 在「外观与交互 → 预设」新增极致、均衡和性能三档画质，并在新手教程加入单独说明。
- 服务器安装 AtomChat 并启用托管后，管理员可在聊天工具的「玩家」菜单中用「@全体成员」提醒当前服的在线玩家。
- 配置了桥接的 TrChat 2.5.2 服务器支持只读频道卡片和未读数。 [桥接安装指南](https://github.com/NoWordz/AtomChat-Mod/blob/v0.9.7/docs/TRCHAT_CHANNEL_BRIDGE.md)

**更改**

- AtomChat 自有按钮在按下时执行，连续点击可打断正在播放的页面动画。
- 旧性能模式迁移到对应画质档，画质独立于主题预设。
- 背景和卡片模糊默认 200%、最高 300%，均衡档以较低渲染分辨率实现相同设置并减轻点阵和阴影。
- 为画质档和「关于」第三方组件图标增加独立悬停反馈。
- 移除普通设置说明末尾的句号。
- 聊天面板与 AtomChat HUD 均移除消息状态竖条，正文富文本继续支持悬停。
- 三档画质图标和选中描边采用全局圆角与连续曲率轮廓。
- 通知改用 Android Material 的 Rhea，并叠加一段短震动声。
- 戳一戳和操作 Toast 使用原来的通知音。

**修复**

- 修复取色等弹窗的遮罩在面板内缘漏出亮边。
- 分享卡片沿用聊天可见性和屏蔽设置，关闭图片时显示缩略图占位。
- 红包领取口令默认保密，传送卡片只接受对应的服务端状态更新。
- 减少位置卡在附近区块未就绪时重复采样。
- 按接收者语言显示坐标分享卡片，分享工具菜单按标签长度适应宽度。
- 修复延迟显示聊天时，主手物品的分享卡片可能退回纯文字的问题。
- 修复 No Chat Reports 转换聊天时，支持卡片配对的 AtomChat 两端分享位置或物品可能只显示文字的问题。
- 修复 @全体成员通知中缺少发送者头像的问题。
- 窄面板中的设置长文案会折行显示。
- 快速切换游戏语言后，设置详情页也会随之更新。
- 修复从聊天头像打开他人资料时，页面先闪现再播放入场的问题。

----

**Added**

- Added location, item, red packet, and interactive chat cards, with composer actions for sharing your location and held item. [Share card contribution](https://github.com/NoWordz/AtomChat-Mod/pull/3)
- Added Ultra, Balanced, and Performance graphics quality settings to Appearance & Interaction → Presets, with a dedicated tutorial step.
- Server operators can notify online players on the current server from the chat tools' Players menu when AtomChat is installed server-side and hosting is enabled.
- TrChat 2.5.2 servers with the bridge can show read-only channel cards and unread counts. [Bridge setup guide](https://github.com/NoWordz/AtomChat-Mod/blob/v0.9.7/docs/TRCHAT_CHANNEL_BRIDGE.md)

**Changed**

- AtomChat buttons act on mouse press so consecutive clicks can interrupt running page animations.
- Existing Performance Mode settings migrate to the corresponding graphics quality, which stays independent of themes.
- Panel and card blur default to 200% and reach 300%, with Balanced rendering the same settings at reduced resolution and simplifying dots and shadows.
- Added individual hover feedback to quality and About credit icons.
- Removed trailing periods from ordinary settings descriptions.
- Removed message status bars from the AtomChat panel and HUD, with rich chat tooltips still available.
- Applied the global continuous-corner contour to the three graphics quality icons and their selection outlines.
- Switched notifications to Android Material's Rhea with a short phone vibration.
- Pokes and action toasts use the classic notification pop.

**Fixed**

- Fixed a bright seam along the inner panel edge when opening the color picker and related overlays.
- Share cards respect chat visibility and blocking, and show thumbnail placeholders when images are disabled.
- Red packet access codes are private by default, and teleport cards only accept correlated server state updates.
- Reduced repeated location preview sampling while nearby chunks are unavailable.
- Localized location cards for the recipient and sized the share tools menu to fit its labels.
- Fixed held-item shares falling back to plain text when chat display is delayed.
- Fixed location and held-item shares appearing as plain text when No Chat Reports converts chat and both AtomChat endpoints support card pairing.
- Restored the sender's avatar on @Everyone notifications.
- Wrapped long settings copy in narrow panels.
- Settings detail pages now update after a fast language switch.
- Fixed player profiles briefly appearing before their entrance animation when opened through a chat avatar.

## v0.9.6

**更改**

- 紧凑消息的单尖气泡按首条、中间和末条衔接，圆角保持普通圆弧。
- 聊天历史保留最多 500 条原始消息，重复消息仅在显示时合并。

**修复**

- 聊天 HUD 的长消息随 GUI 缩放省略，为原版快捷栏和副手槽留出间隙。
- 聊天面板和 HUD 正确绘制粗体、斜体、删除线及混淆文字，并保留服务器指定的名字颜色与下划线。
- 聊天文字支持资源包字体和自定义称号字形，恢复插入内容的 Shift 点击，并保留原版消息标记与提示。
- 修复与 Modern UI 同用时聊天文字全部变为方框的问题。
- 原版撤回同步替换面板和本地历史记录，并清除对应正文、引用和交互缓存。

**性能**

- 减少文字装饰线绘制时的对象分配，保留现有视觉效果。
- 复用字体路由结果，并按实际待绘制消息准备原生字形。

**说明**

- Modern UI 接管的普通聊天使用 AC 字体，其特殊称号图标暂未完整适配。

**安装**

- 选择对应 Minecraft 版本和加载器的 AtomChat，以及本发布页配套的 AtomLib 0.7.1。

----

**Changed**

- Compact single-tip bubbles now connect according to their first, middle, and last positions while retaining circular corners.
- Chat history retains up to 500 original messages, merging duplicates only for display.

**Fixed**

- Long HUD messages now truncate at each GUI scale, leaving room for the vanilla hotbar and offhand slot.
- The panel and HUD render bold, italic, strikethrough, and obfuscated text while preserving server-defined name colors and underlines.
- Chat text supports resource-pack fonts and custom title glyphs, restores insertion Shift-clicks, and preserves vanilla message indicators and tooltips.
- Fixed all chat text turning into boxes when used with Modern UI.
- Vanilla message deletion replaces matching panel and local-history records and clears their original bodies, quotes, and interaction caches.

**Performance**

- Reduced allocations when drawing text decorations without changing their appearance.
- Reuse font-routing results and prepare native glyphs for the messages actually being painted.

**Notes**

- Ordinary chat uses AC fonts with Modern UI; its special title icons are not fully supported.
- Install the AtomChat JAR for your Minecraft version and loader together with the matching AtomLib 0.7.1 JAR from this release.

## v0.9.5

**更改**

- 面板上下栏恢复 0.9.3 的圆角和柔和阴影，底导航与设置页签的选中和悬停状态采用一致的圆角。
- 圆角边缘、图片和线框图标更平滑。
- 面板和聊天 HUD 的次级胶囊背景最低不透明度降至 70%。

**修复**

- 修复 NeoForge 上启用 Gnetum 时聊天 HUD 回退到原版并在开关面板时闪现的问题。

**安装**

- 下载与 Minecraft 版本和加载器对应的 AtomChat JAR，以及同一发布页上的 AtomLib 0.7.1 配套 JAR。

----

**Changed**

- The panel bars restore their 0.9.3 corners and soft shadows. Selected and hovered tabs in settings and bottom navigation now use matching corners.
- Smoother rounded edges, images, and outline icons.
- Secondary capsule backgrounds in the panel and chat HUD now have a minimum opacity of 70%.

**Fixed**

- Fixed the chat HUD reverting to vanilla with Gnetum on NeoForge and flickering when opening or closing the panel.

**Installation**

- Download the AtomChat JAR for your Minecraft version and loader, along with the matching AtomLib 0.7.1 JAR from this release.

## v0.9.4

**更改**

- 聊天面板换用更干净的短软影，聊天 HUD 恢复原来更清晰的立体感。
- 发送按钮加入与上下栏一致的细高光、暗边和短影。
- 更新界面图标和模组标志，关于页的组件致谢可横向滚动并打开项目链接。
- 圆角设置上限提高到 30 px，部分栏位和胶囊采用连续曲率。

**修复**

- 窄屏里发送按钮的可见范围和点击范围一致。
- 面板通知的阴影不会压暗半透明内容区域。
- 恢复面板和 HUD 的重复消息计数，以及 HUD 通知的背景模糊。
- 性能模式立即切换设置页签，并去掉 HUD 快捷图标的黑边。
- 底栏和设置页胶囊在高圆角档仍随滑块变化。

**性能**

- 复用已合成的面板阴影，减少重复绘制。
- 面板与设置标题按设备像素复用点阵。

**说明**

- 配套使用 AtomLib 0.7.1。

----

**Changed**

- The chat panel has shorter, softer shadows and the chat HUD restores its more distinct depth.
- The Send button picks up the panel bars' fine highlight, shaded lower edge, and short shadow.
- Updated the interface icons and mod logo, and made the About credits a scrollable strip of links.
- Raised the corner-radius limit to 30 px and used continuous corners on some bars and pills.

**Fixed**

- The Send button's visible area and hit area line up in narrow layouts.
- Panel notification shadows stay clear of the translucent content area.
- Restored repeated-message counts in the panel and HUD, and backdrop blur on HUD notifications.
- Performance mode switches settings tabs immediately and removes the black HUD shortcut outline.
- Navigation and settings pills keep responding at high corner-radius values.

**Performance**

- Panel surfaces reuse composited shadows to reduce repeated drawing.
- The panel and settings headers reuse dot patterns at device-pixel resolution.

**Notes**

- Pair this version with AtomLib 0.7.1.

## v0.9.3

**新增**

- 服务端消息模板页加入新手教程，提供规则格式、例句和解析结果。
- 游戏内聊天 HUD 显示单行引用胶囊，超出宽度时省略。
- 关于页加入性能模式，开启时暂时关闭模糊、软阴影和界面动效，关闭后恢复原设置。

**更改**

- 切页时淡出旧标题和变化的图标，再淡入新内容。
- 更新模组列表的作者署名、第三方鸣谢和仓库链接。
- 关于页合并 Skija 说明，补充实际使用的图标和选择器致谢。
- Windows x64 优先打开系统文件选择器，桌面选择器继续提供兼容回退。
- 面板和 HUD 的次级胶囊共用 85% 的最低底色不透明度。
- 面板和 HUD 的消息使用轻量软阴影，透明图跳过图片外框阴影。
- HUD 跟随紧凑分组选项，组首离开后由最早可见的消息补回头像和名字。
- 客户端前置更新至 AtomLib 0.7.0。

**修复**

- 修复聊天页与其他页面切换时头栏时钟的像素偏移。
- Fabric 重载资源时释放旧的模糊着色器。
- 面板和卡片采用相同的 Kawase 强度，较高的卡片强度不会再切回较弱的模糊。
- 修复面板圆角描边外缘漏出亮色底边，并把返回底部按钮移回输入栏上方。
- HUD 通知逐条裁切背景模糊，模糊随通知移动和淡出。
- 聊天 HUD 和快捷键提示随游戏界面缩放，提示在暂停菜单和背包中仍可见。

**性能**

- 后台预热 Emoji 选择器前两屏的字形。
- 将表情包目录扫描延迟到打开表情包页，并限制缩略图读取量。
- 静止 HUD 消息按物理像素对齐后缓存，缩放或移动时直接绘制。

----

**Added**

- The server message template page includes a tutorial with a sample rule, chat line and parsed result.
- The in-game chat HUD shows quoted messages in a single capsule line and truncates long quotes.
- Performance mode in About temporarily disables blur, soft shadows and interface animations, restoring the saved settings when switched off.

**Changed**

- Page switches fade out the previous title and changing icons before fading in the new content.
- Updated the in-game mod list with author attribution, third-party credits and repository links.
- The About page groups the Skija attribution and credits the icon sets and file picker in use.
- Windows x64 opens the system file picker first and keeps the desktop picker as a compatibility fallback.
- Secondary chat capsules use an 85% minimum background opacity in the panel and the HUD.
- Panel and HUD messages use subtle soft shadows, and transparent images skip the image outline shadow.
- The HUD follows compact grouping and restores the sender name and avatar on the oldest visible message when the group head leaves.
- The client now requires AtomLib 0.7.0 or later.

**Fixed**

- Fixed a pixel shift in the header clock when switching between chat and other pages.
- Fabric releases the old blur shaders when resources reload.
- Panel and card backgrounds share the Kawase blur scale so a stronger card setting retains the stronger blur.
- Fixed light pixels along the panel outline corners and moved the jump-to-latest button back above the composer.
- HUD notifications clip background blur individually and move and fade it with each banner.
- The chat HUD and shortcut hint follow in-game UI scaling, and the hint stays visible in the pause menu and inventory.

**Performance**

- The first two pages of emoji glyphs are prewarmed in the background.
- Sticker directories are scanned when the sticker tab is opened, and thumbnail reads are bounded.
- Settled HUD messages use a device-pixel-aligned cache and draw directly while scaling or moving.

## v0.9.2

**新增**

- 游戏内聊天 HUD 支持头像、气泡、图片和动态 GIF，默认常驻 5 条，可设为 0–10 条、到时退出或切回原版。
- 卡片背景模糊默认 200%，可调至 0–300%，也会影响通知横幅。
- 实验性内容新增全屏新年烟花，可用中英文新年祝福触发。

**更改**

- 「外观与交互」集中管理主题、气泡和壁纸预设，配色独立成页，并新增快捷 HUD 图标开关。
- 优化原有七张壁纸、设置分类、分组图标和教程。
- 表情面板与消息反应共用扩充后的表情顺序。

**修复与性能**

- 优化切页、表情面板和聊天 HUD 绘制，修复表情包打开时上移、栏卡阴影透明度和 Fabric 新消息反应问题。

----

**Added**

- The in-game chat HUD shows avatars, bubbles, images and animated GIFs. It keeps five messages by default and supports a 0–10 limit, an optional timeout and a switch back to vanilla chat.
- Card blur defaults to 200% and can be adjusted from 0% to 300%. It also affects notification banners.
- Optional fullscreen fireworks play for New Year greetings in Chinese and English.

**Changed**

- Appearance & Interaction brings theme, bubble and wallpaper presets together, gives colors their own tab, and adds a shortcut HUD icon switch.
- Refined the seven original wallpapers, settings categories, section icons and tutorial.
- The emoji picker and message reactions share the same expanded emoji order.

**Fixes and performance**

- Improved page transitions, emoji picker and chat HUD rendering, and fixed sticker entry motion, bar shadow opacity and missing reactions on newly received Fabric messages.

## v0.9.1

> 本地候选使用 AtomLib 0.6.0 候选包。

**新增**

- 通过 `/atomchat gui` 在聊天面板管理服务端托管、资源包和消息格式。
- 在有可靠身份依据时，按服务器记住已确认的账号、消息格式和皮肤资料。

**修复**

- 优先使用协议和组件中的玩家身份，保留昵称装饰、正文样式和开头的括号及标点。
- 服务端匹配回显更新原发送气泡，普通按键输入减少剪贴板访问。
- 服务端模板和客户端配置共用匹配规则，预览指出冲突，并保留正文空白和样式。
- 缺少身份依据的跨服消息显示为身份未知，只有能对应唯一一条待确认消息的回显才更新原气泡。

**性能**

- 降低引用卡片、发送者名称和图片加载的重复工作。
- 减少表情反应和移动点阵绘制时的临时分配。

----

> This local candidate uses the AtomLib 0.6.0 candidate.

**Added**

- Use `/atomchat gui` to manage server hosting, resource packs, and message formats in the chat panel.
- Remember confirmed accounts, message formats, and skin data per server when identity evidence is available.

**Fixed**

- Use protocol and component identity first, preserving nicknames, message styling, and leading brackets and punctuation.
- Update the original outgoing bubble when an echo matches and reduce clipboard reads during ordinary typing.
- Share matching rules between server templates and client settings, explain conflicts in preview, and preserve body whitespace and styling.
- Mark cross-server messages with missing identity evidence as unknown and update an outgoing bubble only when its echo identifies a unique pending send.

**Performance**

- Reduce repeated work when laying out quotes and sender names or loading images.
- Reduce temporary allocations when drawing reactions and moving dots.

## v0.8.0

> 反应同步需客户端与服务端一起更新至 0.8.0；已保存的自定义配色保留，重选预设即可应用新版材质。

**新增**

- HUD 左下角显示白色实心三点镂空气泡及实际面板按键，跟随原版 GUI 缩放，随 F1 隐藏并随面板开合对称淡出和移入。

**更改**

- 栏位与内容列恢复随面板伸展，设置首页方卡保留大小上限。
- 提高部分预设的小字和气泡对比度，半透明主题的卡片沿用默认透明材质。
- HUD 图标和键名缩小约 20%，保留软阴影及原版 GUI 缩放。
- 面板开合与 HUD 使用平顺缓动，关闭立即恢复键盘和鼠标操作，切页手感保留。
- 新配置及恢复默认使用滑动动画，保留已有动画选择。

**修复**

- 反应绑定独立消息编号，同步启用时保留独立气泡，重复文本不再一起出现表情。
- 为 Toast 与返回底部按钮预留阴影空间，长反馈在面板内换行并限制高度。
- 返回底部按钮复用表情和右键菜单的面内明暗与上沿高亮。
- 设置 tab 标题栏保持固定，仅下方内容参与页面缩放和滑动。

**性能**

- 批量提交边缘点阵，保持原有像素，减少重复绘制命令。

----

> Reaction synchronization requires AtomChat 0.8.0 on both client and server. Saved custom colors stay intact; reselect a preset to apply its updated material.

**Added**

- Added a solid white HUD chat icon with three cutout dots and the actual panel key, following vanilla GUI scale, hidden by F1 and animated symmetrically with the panel.

**Changed**

- Restored panel-width chrome and content while keeping settings home tiles bounded.
- Improved preset text and bubble contrast and restored translucent cards for glass themes.
- Reduced the HUD icon and key label by about 20%, retaining soft shadows and vanilla GUI scaling.
- Smoothed panel and HUD motion; closing immediately restores keyboard and mouse control while page transitions keep their existing behavior.
- Made slide the default for new configurations and resets, preserving saved animation choices.

**Fixed**

- Bound synchronized reactions to individual message IDs and kept their bubbles separate so identical text no longer shares reactions.
- Reserved shadow clearance for toasts and the jump button, and kept long feedback within the panel.
- Matched the jump button to popup inset shading and upper-edge lighting.
- Kept settings tab headings stationary while their content slides or zooms.

**Performance**

- Batched edge dots to reduce drawing commands while preserving their pixels.

## v0.7.1

**更改**

- 新安装或恢复布局默认后，面板按参考比例适配屏幕；已有布局保留，宽高统一显示 px，高度调节不再超过实际可见上限。
- 面板描边增加柔和反光，深色边框保持自然。

**修复**

- 修复部分字体下确认弹窗中文换行异常。
- 图片上传不再跨连接或串入其他会话，失败会提示，草稿满时保留上传结果。
- 限制图片任务排队和集中发包，减少主题重绘、配置重载及历史处理的同步磁盘工作。
- 优化图片磁盘缓存复用与后台容量统计，补充故障诊断且不记录输入内容。
- 恢复表情与右键菜单等浮层的边缘层次和柔和阴影。
- 设置 tab 切换平滑衔接，浮窗按钮补齐反馈音。
- 修复卡片右侧阴影截断和面板编辑器文案方框。
- 补齐作者与 UUID 卡片的悬停弹跳及 UUID 复制按压反馈。

----

**Changed**

- Fresh and reset layouts fit the reference panel proportions to the screen while preserving existing layouts; width and height use px labels, and height adjustment stops at the visible limit.
- Added subtle reflections to panel outlines while keeping dark borders natural.

**Fixed**

- Fixed Chinese confirmation text reflow with some font metrics.
- Kept uploads within their original connection and conversation, reported failures, and retained results when drafts are full.
- Bounded image queues and packet bursts, and reduced synchronous disk work in theme repainting, config reloads and history handling.
- Improved disk-image cache reuse and background sizing, with additional diagnostics that exclude typed content.
- Restored inset lighting and soft shadows for emoji panels and context menus.
- Smoothed settings tab switches and added floating control feedback sounds.
- Fixed clipped card shadows and the missing glyph in the panel editor description.
- Added author and UUID card hover bounce and UUID copy press feedback.

## v0.7.0

**更改**

- 页面同时入场与出场，连续点击与返回平滑接续，输入框和底栏增加连续形变。
- 默认主题采用深灰配色，面板约 70% 不透明度、卡片约 60%，默认圆角 25px，保留蓝色强调色与 #14161B 边框。
- 面板边框可在 0–4 逻辑像素之间调节，0 为无边框；新配置默认 3，旧配置保留原样。

**新增**

- 首次打开面板可选择观看新手教程，批注引导覆盖主要功能，关于页可从头重播；提醒记录独立于可分发配置。

- 增加七款静态壁纸，涵盖简约几何、流体褶面、丝带与层叠曲面，主题和壁纸独立选择。

**修复**

- 修复面板背景与描边圆角之间的细缝，并避免两行输入、表情面板变化重复叠加导航弹簧。
- 修复“无在线玩家”“无屏蔽玩家”等空状态不跟随页面动画的问题。
- 恢复页面错峰入场，底栏形变放缓并增加轻微回弹。
- 壁纸预设与主题预设采用一致排版和选中反馈，新增深蓝层叠曲面替换“石墨”，新用户默认无壁纸，已有壁纸保留。
- 修复描边粗细显示语言键的问题，恢复右键菜单边缘高光。
- 恢复底栏点阵装饰，并使其跟随底栏形变。
- 修复面板描边重复绘制，保留已有“石墨”壁纸的清晰度。
- 修复回到底部按钮和灰化会话卡片的阴影硬边，以及部分透明浮层被自身阴影压暗的问题。

**已知问题**

- 实机已报告页面过渡相关原生崩溃，尚未修复；动画和教程观感未通过验收。

----

**Changed**

- Add simultaneous page entrance and exit with smooth interruption, plus continuous composer and navigation-bar morphing.
- Use deep-grey defaults with approximately 70% panel opacity, 60% card tint and a 25px default corner radius, retaining the blue accent and #14161B outline.
- Adjust panel outlines from 0–4 logical pixels, with 0 disabling the outline; new configurations default to 3 and existing configurations retain their appearance.

**Added**

- Offer an interactive annotated tutorial on first panel opening, covering the main features with replay from About and a reminder choice stored outside distributable configuration.

- Add seven static wallpapers featuring minimal geometry, flowing folds, ribbons, and layered surfaces, selected independently of themes.

**Fixed**

- Close the gap between the panel background and bezel corners, and prevent composer wrapping or emoji-panel changes from starting an additional navigation spring.
- Make empty states, including no online players and no blocked players, follow page animations.
- Restore staggered page entrances and give bottom-bar morphing more time and a subtle bounce.
- Match wallpaper-preset typography and selection feedback to themes, replace Graphite with layered deep-blue surfaces, and disable wallpapers by default for new users while preserving existing images.
- Fix untranslated outline-width labels and restore context-menu edge highlights.
- Restore the bottom-bar dot decoration and make it follow the morphing bar.
- Fix duplicate panel-outline painting and preserve the clarity of existing Graphite wallpapers.
- Fix hard shadow edges on the jump-to-bottom button and dimmed conversation cards, and prevent some translucent surfaces from being darkened by their own shadows.

**Known issues**

- A native crash involving page transitions remains unresolved; animation and tutorial presentation have not passed in-game acceptance.


## v0.6.1

**修复**

- 修复 1.20.1 Forge 上装了 AtomLib 也提示缺少 AtomLib 的问题，此前该平台的 0.6.0 无法启动。

**说明**

- 三端依赖声明审计后只改这一处版本范围；Fabric 与 NeoForge 的声明本来就是正确的，但仍随本次一并升到 0.6.1。
- 本次仍配套 AtomLib v0.4.0，安装时需同时安装对应加载器和游戏版本的 AtomLib。

----

**Fixed**

- Fix 1.20.1 Forge reporting a missing AtomLib even when AtomLib is installed; the 0.6.0 build for that loader could not start at all.

**Notes**

- All three loaders' dependency declarations were audited; only the version range needed changing. Fabric and NeoForge were already correct but are versioned 0.6.1 as well.
- AtomLib v0.4.0 is still the paired release; install the AtomLib build for the same loader and Minecraft version.

## v0.6.0

**性能**

- 首次打开聊天面板的卡顿明显减轻。
- 面板打开时的帧率提升约 30 帧。

**说明**

- 本次配套发布 AtomLib v0.4.0；安装时需同时安装对应加载器和游戏版本的 AtomLib。

----

**Performance**

- Noticeably less stutter the first time the chat panel opens.
- About 30 fps higher while the panel is open.

**Notes**

- AtomLib v0.4.0 is released alongside this version; install the AtomLib build for the same loader and Minecraft version.

## v0.5.0

**更改**

- 渲染和布局运行时由独立的 AtomLib 提供；安装时需要同时安装对应加载器和游戏版本的 AtomLib。
- 三端不再按版本号限制 AtomLib，客户端启动时检查所需的部分核心接口并提示不兼容情况。
- 优化聊天面板的消息布局、图片缩放和资源缓存，减少重复计算与内存占用。
- 改进页面切换动效、设备像素对齐和磨砂背景在亮色场景下的可读性。

**修复**

- 修复超出缓存预算的图片可能在绘制前被关闭的问题。

----

**Changed**

- Move the rendering and layout runtime to the separate AtomLib mod; install the AtomLib JAR matching your loader and Minecraft version.
- Accept AtomLib version numbers across all three loaders and check a subset of required core APIs at client startup.
- Reduce repeated work and memory use in message layout, image scaling, and resource caches.
- Improve page transitions, device-pixel alignment, and frosted-background readability on bright scenes.

**Fixed**

- Fix images exceeding the cache budget potentially being closed before drawing.

## v0.4.0

**新增**

- 趣味特效下新增默认关闭的实验性内容，可播放全屏星云引力开启动画及聊天触发的水波、冰霜和黑洞特效
- 输入栏新增圆圈＋工具菜单，沿用表情／常用语浮层动效，提供搜索、原位在线玩家列表与图片发送入口。
- 搜索借用原输入框，仅查询当前页及其筛选下的保留记录，支持逐条定位高亮、匹配计数和原草稿恢复。
- 新增澄蓝、暮紫、冰雾、暖砂四款半透明模糊主题，深浅配色各两款。
- 工具按钮、菜单、导航与设置卡片增加淡水波反馈，保留原有按压回弹并跟随全局动画开关。
- 清空聊天记录、清除壁纸和清理图片缓存使用主题确认弹窗，包含进退场、按钮悬停／回弹、取消与键盘操作。
- 聊天→横幅提示提供可视化 HUD 编辑器，可拖动、等比缩放、吸附九宫格锚点并用方向键微调。
- 头像样式、页面切换动画和传送命令检测改为双向步进选择器。

**修复**

- 修复开启光影时全屏实验特效将世界画面变黑或改变颜色的问题
- 步进选择器箭头悬停改用全局渐变动效，左右箭头和不同设置项独立过渡。
- 横幅跳转图标改用发送按钮的强调色对比色规则，不再被主文字色染色后融入按钮。
- 关于页作者卡片恢复为两张独立圆角卡片，中缝不再显示连接底色。
- 当前连接内关闭重开保留输入草稿；关闭常用语编辑时不会覆盖原草稿。
- 修复使用高清皮肤时打开聊天界面后可能闪退的问题；头像读取按纹理实际尺寸分配，并归一化标准、legacy 与高清皮肤。

**更改**

- 小幅增强内置主题的文字、气泡和背景对比度，个人保存的外观预设保持原样。
- 命令补全、用法提示与候选说明改用 AtomChat 菜单样式，保留原版候选、Tab 循环和方向键补全行为。
- 面板背景模糊取消旧的两帧/500ms 缓存节流，改为每帧读取当前画面。
- HUD、面板与编辑器横幅复用卡片材质，继承卡片 RGB/透明度，底色最低 50%，并使用局部背景模糊；入退场跟随全局 zoom/slide，旧横幅滑动让位。
- 个人目录收为 `client/`、`cache/`、`server/`、`backups/` 四个顶层组；个人素材首次启动即创建，缓存、托管和备份只在需要时出现。
- 新配置默认关闭防刷屏、开启紧凑消息、采用单尖角气泡并使用 100% 反馈音效音量；保存过的选项不受影响。

----

**Added**

- Add default-off experimental content with a fullscreen nebula activation and chat-triggered shockwave, frost and black-hole effects
- Add a circled-plus composer menu with emoji/phrase popup motion, search, an inline online-player list and image sending.
- Search retained messages in the current conversation and active filter through the existing composer, with match navigation, counters and draft restoration.
- Add Azure Glass, Plum Glass, Ice Glass and Sand Glass translucent blurred themes, with two dark and two light palettes.
- Add subtle click ripples to tool buttons, menus, navigation and settings cards, retaining press bounce and respecting the global animation switch.
- Use themed confirmation dialogs for clearing history, wallpaper and image caches, with entrance/exit motion, button hover/bounce and keyboard cancellation.
- Add a visual HUD layout editor with dragging, proportional resizing, nine anchor snaps and arrow-key nudging.
- Use bidirectional steppers for avatar style, page transition animation and teleport-command detection.

**Fixed**

- Fix fullscreen experimental effects turning shaderpack world rendering black or changing its colours
- Animate stepper-arrow hover through the global motion curve, with independent arrows and selectors.
- Derive the banner jump icon from the accent contrast rule used by the composer send button instead of the primary text colour.
- Keep About-page author cards independent, with no connecting fill in the gap.
- Preserve composer drafts across panel reopenings and avoid overwriting the original draft when leaving phrase editing.
- Fix crashes after opening chat with HD skins by sizing skin readback to the real texture and normalizing standard, legacy and HD skins.

**Changed**

- Slightly strengthen text, bubble and background contrast in built-in themes while preserving saved personal appearance presets.
- Render command completions, usage hints and candidate tooltips in AtomChat's menu style while preserving vanilla suggestions, Tab cycling and arrow-key navigation.
- Refresh panel background blur from the current frame instead of the old two-frame/500 ms cadence.
- Reuse card materials for HUD, panel and editor banners, inheriting card RGB and alpha with a 50% minimum fill and local background blur; entrance and exit follow the global zoom/slide motion while older banners slide aside.
- Reduce the personal-data root to four top-level groups: `client/`, `cache/`, `server/` and `backups/`; client asset folders are created on first launch, while cache, hosting and backup folders appear only when used.
- Default new configurations to anti-spam off, compact messages on, single-corner bubbles and 100% interaction volume; saved choices are preserved.

## v0.3.3

**新增**

- 支持带原版物品悬停数据的聊天消息显示物品图标，图标与物品名共同参与换行、悬停和文本选择。

**修复**

- 恢复 Quark 原有动作表情按钮和面板，保留原位置与样式，点击面板外的动作按钮不再关闭聊天屏。
- 带物品图标的引用胶囊和通知横幅按实际显示宽度截断，复制与历史记录保留原文。
- Quark 表情面板在入场动画期间正常显示，其他模组发出的自己的消息不再因没有本地回声而消失。
- 保留直接写入原版 HUD 的物品分享正文与悬停数据，FTB Teams 队伍通知不再被当成玩家发言。
- 页面与设置分类切换期间屏蔽指针操作，关于页作者信息使用可折叠点阵标题。
- 服务端仅分发明确指定的专用表情目录，个人表情不会因切换为专服而自动进入表情包。

**更改**

- 个人常用语、签名、屏蔽名单、表情、图片、预设和历史迁至与 `config` 同级的 `atomchat/`，旧数据校验备份后迁移，冲突和失败保留数据并提示。

----

**Added**

- Display inline icons for chat messages with vanilla item hover data, accounting for icons in wrapping, hover targets and text selection.

**Fixed**

- Restore Quark's original emote buttons and panel with their existing position and style, keeping outside-panel emote clicks from closing chat.
- Include item icon widths when truncating quotes and notification banners while preserving original copied text and chat history.
- Show Quark's emote panel during the entrance animation and retain the local player's messages sent by other mods when no local echo exists.
- Preserve structured item shares written directly to the vanilla HUD and keep FTB Teams notifications in the system feed.
- Block pointer actions during page and settings-category transitions and make the author heading foldable with its dotted style.
- Keep personal emotes private on dedicated servers and distribute only explicitly designated server-emotes content.

**Changed**

- Move personal phrases, signatures, blocklists, emotes, images, presets and history into `atomchat/` beside `config`, with verified migration backups and visible warnings for conflicts or failures.

## v0.3.2

**新增**

- 新增左、上、下贴边的半屏模式，两种模式使用同一宽度滑条并分别记忆。
- 左键点击面板外即可关闭界面，伸出面板的命令补全框仍可正常选择。
- 图片预览支持鼠标位置滚轮缩放，放大后按住左键拖拽查看，缩回最小倍率时恢复居中。
- 只看系统消息或玩家消息的选择自动记住，关闭重开、切换界面或重启游戏都保留。

**更改**

- 图片预览的淡入缩放更平滑，底部关闭按钮始终可用。

**修复**

- 修复取色器、图片预览与头像/壁纸裁剪弹层从面板四角溢出。
- 修复选中保存的预设后默认主题仍出现选中边框。

----

**Added**

- Add an edge-attached panel mode; the existing width slider remembers each layout separately.
- Close the interface by left-clicking outside the panel without interrupting extended command suggestions.
- Zoom image previews around the pointer with the wheel, drag enlarged images with the left mouse button, and zoom back out to recenter.
- Remember system-only or player-only chat filters across panel reopening, page changes and game restarts.

**Changed**

- Smooth image preview fade and scale transitions while keeping the close button accessible.

**Fixed**

- Stop color picker, image preview and avatar/wallpaper crop overlays from spilling beyond the panel corners.
- Clear the default theme selection border when a saved preset is selected.

## v0.3.1

**新增**

- 外观设置提供经典圆角、大圆角和单角尖角三款气泡预览，点击即可选择，本机所有玩家统一使用所选形状。
- 顶栏、聊天输入栏和导航底栏增加随主题配色的渐隐点阵与淡柔光，点阵沿栏体圆角连续衔接。
- 关于页 Logo 背后增加放射点阵，可折叠标题文字后增加静态向右渐隐的点阵拖尾。

**更改**

- 极简、青柠、典雅与活力主题的对方气泡改用雾蓝、柔橄榄绿、陶米棕与豆沙粉，增强浅色面板上的色块区分。
- 更新后重新点选上述内置主题应用新配色，已保存的个人外观预设保留原配色。
- 气泡样式沿用主题预设的缩略卡片与横向滚动，位置移至圆角设置上方。
- 导航与设置 Tab 选中底色使用原强调色，悬停不再提亮或压暗色相，内层轮廓随圆角设置衔接。
- 三种栏体增加轻微局部边缘高光和内阴影，保留现有字号、消息间距及布局尺寸。
- 个人外观预设保存气泡形状，旧预设仍可应用；点阵固定开启，不再提供开关。
- 玩家文本和图片使用统一气泡轮廓，尖角朝向头像。

----

**Added**

- Choose Classic, Round or Sharp Corner bubbles from visual previews in Appearance; the selected shape applies to all players locally.
- Add theme-tinted fading dots and a soft glow along the header, composer and navigation bar, following their rounded outlines without a gap.
- Add a radial dot field behind the About logo and static dot trails fading rightward behind collapsible headings.

**Changed**

- Give incoming bubbles distinct mist-blue, soft-olive, clay-sand and muted-rose fills in the Minimal, Lime, Elegant and Vivid light themes.
- Reselect these built-in themes after updating to apply the new colors; saved personal appearance presets retain their original palettes.
- Reuse theme preset thumbnails and horizontal scrolling for bubble styles, placed above corner-radius settings.
- Use the exact accent for navigation and settings tab selections, retain its RGB during hover fades, and align inset outlines with the configured corners.
- Add subtle local edge highlights and inner shading to the three bars while preserving font sizes, message spacing and layout dimensions.
- Save bubble shape in personal appearance presets and keep older presets compatible; dot decorations are always enabled, with no toggle.
- Use matching outlines for player text and image bubbles, with sharp corners facing their avatars.

## v0.3.0

> 从 0.3.0-Preview 升级的 0.3.0 正式版，面向 Fabric 1.21.1、NeoForge 1.21.1 与 Forge 1.20.1。

本版重做了整套界面动效与个人档案页，统一了卡片与描边语言，加入双轴缩放与自适应边框。三个发布目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**新增**

- **玩家头像样式**：在「设置 > 聊天 > 消息」选择 AtomChat 原生或 E33Chat，默认原生；本机保存并立即应用到所有玩家头像。E33Chat 使用方形皮肤脸部与外扩帽层。
- **私聊列表折叠**：点击标题分割线展开或收起，沿用设置页折叠动效；聊天面板关闭时重置为展开。
- **关于页作者磁贴**：并排展示 E33EPUS 与 NoWordz 的头像和名字。
- **Linux x64 支持**：三种加载器均提供独立 Linux JAR，并补齐 Linux 字体回退；Windows JAR 只包含 Windows 原生库。
- **导航动画风格**单项选择（滑动 / 缩放，默认缩放），标签页与页面切换共用。
- **新主题「薄暮」「薄荷」**（半透明面板），主题总数增至九张。
- **自定义壁纸 / 头图裁剪**，图片本地托管。
- **「内容缩放」滑条**：手机大小不变，内部文字与按钮随其缩放。
- **图片预览**：左键聊天里已加载的图片打开等比全尺寸预览（背景变暗、淡入缩放进入，底部 X / 暗背景 / Esc 关闭）。
- **全入口统一导航动画**：五个入口共用全局 slide/zoom；公屏↔私聊切换时消息、回复条与输入栏作为整层一起转场，顶栏与外框固定。

**更改**

- **个人档案头像改为只读**：禁用更换与清除操作，但保留已有自定义头像数据；AtomChat 样式继续显示自定义头像，E33Chat 样式显示玩家皮肤。
- **动效照指数趋近重做**：页面切换、开屏与关屏统一为帧率无关的启动快、落定稳；开屏跟随导航风格（缩放 0.94 放大 / 滑动横入），关屏更快。
- **个人档案页按 QQ 主页重做**：可自定义头图（带裁剪）、头像跨压头图下沿、统计瓦片、信息大卡与身份卡，头像与头图加大。
- **整卡语言统一**（关于页第三方、mod 信息、档案信息区与身份卡），行间发丝分割、整卡缩放；悬停高亮统一为强调色染色。
- 输入栏按钮整组重做，弹跳统一为每边 4 像素；界面外框改双层外阴影。
- **描边完全按所选颜色绘制**（不再自动换成灰）。
- **关于页头图**改为完整 AtomChat 红字标 + 浅底几何留白背景，卡片加高，字标按自然比例 contain 居中。
- **通知横幅**对齐列表静态卡宽度并改双行自适应卡，点击先确认跳转成功再关闭；类型前缀取 HUD 语义色，玩家名与正文保留原始富文本颜色。
- **许可换回 MIT**：四份 LICENSE、mod 元数据与关于页展示同步。

**修复**

- 个性签名无法输入、头像描边被裁一段、自定义头图底部亮带。
- 自定义壁纸后「背景模糊」副标题显示成键名。
- 浅色主题下滚动条 / 滑条轨道 / 内嵌输入框不可见；深色主题下浅色预览卡串色。
- 轮廓设为纯黑却显示为灰。
- 横幅白底白字与浮层阴影硬边；横幅玩家名与正文重叠；点击横幅不跳转直接关闭。
- detail↔detail 转场只移动消息列表、输入栏底板不动且文字瞬现；现在整页聊天一起转场。
- 成功 Toast 勾号在部分主题切纯白/纯黑；现在保留强调色相只调明度。

**性能**

- 渲染热路径低风险优化：缓存字体测量与阴影滤镜，去掉每帧重复计算。

----

> The full 0.3.0 release follows 0.3.0-Preview and targets Fabric 1.21.1, NeoForge 1.21.1 and Forge 1.20.1.

This release rebuilds the interface motion and the profile page, unifies the card and border language, and adds dual-axis scaling and adaptive outlines. All three targets (Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1) ship together.

**Added**

- **Player avatar styles**: choose AtomChat or E33Chat in Settings > Chat > Messages. AtomChat is the default; the client saves the choice locally and applies it to every player avatar immediately. E33Chat uses a square skin face with an enlarged hat layer.
- **Collapsible private chat list**: click the heading to fold or expand it with the settings animation; it starts expanded again after the chat panel is reopened.
- **Author tiles on About**: E33EPUS and NoWordz appear side by side with their avatars and names.
- **Linux x64 support**: each loader has a separate Linux JAR with Linux font fallback; Windows JARs contain only the Windows native library.
- **Navigation animation style** single choice (slide / zoom, default zoom), shared by tabs and page pushes.
- **Two new themes "Dusk" and "Mint"** (translucent panels); nine themes in total.
- **Custom wallpaper / banner cropping**, images hosted locally.
- **"Content scale" slider**: the phone frame keeps its size while the contents scale.
- **Image preview**: left-click a loaded chat image for a full-size, aspect-kept preview (dimmed backdrop, fade-and-zoom entry, closed by the bottom X, the backdrop or Esc).
- **One navigation rule for every entry point**: all five entries share the global slide/zoom; world <-> private chat moves messages, reply bar and composer as one layer while the header and frame stay fixed.

**Changed**

- **Profile avatars are read-only**: replacing and clearing are disabled while saved custom-avatar data is preserved. AtomChat style keeps showing custom avatars; E33Chat style shows player skins.
- **Motion rebuilt on an exponential approach**: transitions, open and close are frame-rate independent, fast to start and settled at the end; opening follows the navigation style (zoom from 0.94 / slide in from the side) and closing is faster.
- **The profile page is rebuilt after the QQ home page**: a customisable banner (with cropping), an avatar straddling its edge, stat tiles, one merged info card and an identity card; avatar and banner are larger.
- **One card language** (about's third-party list, mod info, profile info block and identity card) with hairline dividers and whole-card scaling; hover highlights are one accent-tinted language.
- The composer buttons are rebuilt with a 4-pixel travel bounce; the panel frame gets a two-pass shadow.
- **The outline is drawn in exactly the picked colour** (no automatic substitution).
- **About hero** is the full AtomChat red wordmark on a light geometric ground; the card is taller and the mark is contained and centred.
- **Notification banner** matches the list's static card width, became a two-line auto-height card, dismisses only after a confirmed jump; type prefixes use HUD semantic colours while names and bodies keep their rich-text colours.
- **The license is MIT again**: the four LICENSE files, the mod metadata and the about page agree.

**Fixed**

- The signature could not be typed into, the avatar ring was clipped, and a custom banner's lower edge showed a bright band.
- With a custom wallpaper set, the blur switch's subtitle showed a raw key name.
- Scrollbars, slider tracks and inline fields were invisible on light themes; light preview cards picked up a dark tint on dark themes.
- An outline set to pure black showed as grey.
- White-on-white banner and the float shadow's hard edge; banner name/body overlap; banner clicks dismissing without jumping.
- Detail-to-detail transitions moved only the message list while the composer plate stayed and its text popped in; the whole chat page now transitions as one layer.
- The success toast tick flipped to pure white or black on some themes; it now keeps the accent hue and only adjusts lightness.

**Performance**

- Low-risk hot-path work: cached font measurement and shadow filters, removed per-frame recomputation.

## v0.2.17

本版把悬停高亮统一成「强调色染色 + 明暗自适应」的一种语言，边框回到发丝感，并修掉 0.2.16 引入的几处视觉回归。三个发布目标同步。

**更改**

- **悬停统一为强调色染色**：亮界面加深、暗界面提亮，都带主题色，强度全主题一致；选中态悬停只保留弹跳。
- **边框回发丝感**，卡片投影恢复柔和；表情面板回到固定深灰皮肤（选中标签白胶囊）。
- 滑条轨道、内嵌输入框浅色主题下可见；复制图标跟文字色、发送图标自动取墨色。

**修复**

- 发送按钮与输入栏边框的间距恢复；浅色主题悬停偏灰、看不清的问题。

----

This release unifies hover highlights into one accent-tinted, polarity-adaptive language, returns borders to a hairline feel, and fixes the visual regressions 0.2.16 introduced. All three targets ship together.

**Changed**

- **One hover language**: theme-coloured, brightening or deepening with the panel, one strength on every theme; hovering a selected chip is bounce-only.
- **Borders back to hairlines**, soft card shadow again; the emoji panel returns to its fixed dark skin with the white selected pill.
- Slider tracks and inline fields stay visible on light themes; the copy glyph follows the text colour and the Send glyph picks its ink automatically.

**Fixed**

- The Send button's border clearance is restored; hover washes no longer turn grey or invisible on light themes.

## v0.2.16

本版重做了输入栏按钮，把全界面悬停 / 按压的弹跳统一成每边 4 像素的位移预算，并修掉 0.2.15 的一批可见缺陷。三个发布目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**更改**

- **输入栏按钮整组重做**：实心底色、等宽方角、发丝分隔，悬停与选中色随强调色。
- **弹跳统一**：悬停 / 按压每边 4 像素，小控件最多放大 6%，按压对称缩小；小件的悬停回弹回来了。
- **卡片内缩收窄**（15 → 8 像素）、投影收紧；输入栏按键边距统一 5 像素，输入栏变矮。
- **分段标签、表情面板标签条、颜色「+」格与可折叠标签行**的悬停反馈补齐，导航方块放大不再切圆角。
- **开关三态可辨**：开有轮廓、关加深、禁用变淡；浅色主题下悬停高亮不再隐形。

**修复**

- 会话列表拖动滚动条时内容不动、点击不跟随。
- 小控件悬停没有回弹；设置首页悬停滞后一帧。

----

This release reworks the composer buttons, unifies hover / press bounce into a 4-pixel-per-side travel budget, and fixes a batch of visible defects left over from 0.2.15. All three targets (Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1) ship together.

**Changed**

- **Composer buttons reworked**: solid fills, equal square keys, hairline separators; hover and selection follow the accent colour.
- **One bounce budget**: 4 pixels per side on hover and press, small controls capped at 6%, presses mirror inward — and the small-control hover bounce is back.
- **Card insets narrowed** (15 → 8 px) with a tighter shadow; composer key inset unified at 5 px and the bar is shorter.
- **Hover feedback filled in** for section chips, the emoji tab strip, the colour "+" cell and foldable label rows; settings tiles no longer shear their corners on hover.
- **Switches read at a glance**: rim when on, darker when off, dimmed when disabled; hover washes no longer vanish on light themes.

**Fixed**

- Dragging the conversation-list scrollbar moved nothing, and clicks ignored the scroll offset.
- Small controls had no hover bounce; settings-home hover lagged one frame.

## v0.2.15

本版把界面整体重做了一遍：文字更大、动效改成弹簧、外观设置新增六套配色，设置页也重新排过。三个发布目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**新增**

- **六套配色主题**：极简、夏日、典雅、黑鸦、枢纽、活力，在外观设置里点一下即换。
- **主题预览卡**：主题那一行现在是可横向滑动的迷你面板卡，每张按自己的配色画出来，点一下选中。

**更改**

- **正文字号变大**，2K / 4K 面板上不再发虚。
- **面板开合改成弹簧动画**，落定更快、不再弹过头。
- **开关、表情格、底部标签、颜色色板都有悬停与按下缩放**，按下去有反馈。
- **设置页重新排过**：首页先进分类，分区内容用页内标签切换，圆角改为连续滑条。
- **「磨砂」主题改名为「默认」**，点它会恢复出厂配色。
- 消息气泡不再有按下弹跳；发送按钮与表情、图标、常用语按钮统一了按压缩放。

**修复**

- 设置页切换标签时标签条被内容遮住。
- 滑块旋钮的描边过细，在默认主题下看着有锯齿。

----

**Added**

- **Six colour themes**: minimal, summer, elegant, raven, hub and vivid — one tap in the appearance settings.
- **Theme preview cards**: the theme row scrolls sideways as mini panel cards drawn in their own palettes; tap to pick.

**Changed**

- **Larger body text**, so it stays crisp on 2K and 4K panels.
- **The panel opens and closes on a spring**, landing faster without overshooting.
- **Hover and press feedback on toggles, emote cells, the bottom tabs and colour swatches.**
- **The settings pages are rearranged**: a category menu first, in-page tabs inside a section, and the corner radius on a continuous slider.
- **"Frosted" is now "Default"** and restores the factory colours.
- Message bubbles no longer bounce on press; the send button now shares the press scale of the image, emoji and phrase buttons.

**Fixed**

- The chip bar being covered by content while switching settings tabs.
- The slider knob's hairline being too thin, which looked jagged on the default theme.

## v0.2.14

本版放开本地表情的数量限制：默认不限量，想限量的玩家可以自己设上限。三个发布目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**新增**

- 客户端配置 `emoteMax`（`atomchat-client.json`，默认 0 = 不限量）：设为正整数即为本地表情的上限，重开聊天界面后生效，加满时「+」号槽变灰。

**更改**

- 表情面板里「+」号添加的本地表情不再默认限 20 个，现在默认不限量。
- 服务端下发的表情不变：仍是只读的本服分区，客户端最多显示 32 个，与本地名额分开计数。

----

**Added**

- a client config `emoteMax` (`atomchat-client.json`, default 0 = unlimited): a positive integer caps local emotes, taking effect when the chat UI is reopened; the "+" slot greys out once the cap is reached.

**Changed**

- local emotes added through the "+" slot in the emote panel are no longer capped at 20 by default; they are unlimited unless you set a cap with `emoteMax`.
- server-delivered emotes are unchanged: still a read-only server-side section, showing at most 32 in the client, counted separately from the local allowance.

## v0.2.13

本版修掉 issue #19：专用服务端被客户端的 AWT「抢跑」拖下水。三个发布目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**修复**

- shared 的 mixin 插件过去无条件调用 `AwtDisplay.claim()`，在无显示的专用服务器上强行拉起 X11 toolkit；失败后 `GraphicsEnvironment$LocalGE` 初始化永久损坏，之后服务端任何图片处理（实测 WorldComment）都会抛 `NoClassDefFoundError`。抢跑点仍在 mixin 插件期（必须早于游戏 `Main`），但拆成每平台一份、只在客户端生效：NeoForge / Forge 用 `FMLEnvironment.dist.isClient()` 守护，Fabric 靠 `environment: "client"`。专用服务端不再加载 AWT。客户端启动新增一行 `AWT toolkit: <outcome>` 便于排查。

----

**Fixed**

- issue #19, where a dedicated server could be forced onto the AWT toolkit by a client-side head start: the shared mixin plugin called AwtDisplay.claim() unconditionally, so a headless server with a stale DISPLAY variable tried to bring up X11, permanently poisoned GraphicsEnvironment$LocalGE, and made every later server-side image operation (WorldComment in the report) fail with NoClassDefFoundError. The claim now stays in the mixin-plugin phase - it has to run before Minecraft's Main caches the headless answer - but each target ships its own client-only plugin: NeoForge and Forge gate on FMLEnvironment.dist.isClient() and Fabric relies on the config's "environment": "client", so a dedicated server never loads AWT. The client startup log now prints the AWT outcome for field diagnosis.

## v0.2.12

本版是「加固」版：没有新界面、也不改玩法。三件事 —— 让诊断不再说假话、让渲染这一层出问题时构建会红而不是靠人看、以及给性能装一把尺子。四个目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步。

**修复**

- 每个从 CI 出来的 jar，构建身份那行都写着 `git <提交号>+dirty`，而它其实来自干净的检出——三个 `gradlew` 在索引里没有可执行位，工作流那句 `chmod +x` 在 Linux 上就成了"已跟踪文件被改动"；本机是 Windows，所以只有下载产物的人看得到这个假标记。现在索引带上可执行位，身份行说的是真话，而且 CI 每次构建都自己断言这一条。
- 非 Windows 上打开面板会把游戏带走——打包的原生库只有 Windows x64 一份，别的平台第一次绘制就落在原生层，那不是异常而是 JVM 直接死。现在启动时正面探测一次（真的去加载），拿不到就不开面板：原版聊天照常，日志里留一行说明平台与原因。本版不承诺非 Windows 可用，只承诺不崩。

**新增**

- 调试开关下，面板开着时约每十秒打一份渲染分布——整帧耗时与每帧对象分配、图片解码、文字塑形，都是 p50/p95/max/均值。本版只交付基线，不做优化。

**更改**

- 渲染这一层有了回归网——整个面板画在离屏光栅面上跑，任何"释放了原生句柄还去用"都会让测试进程直接死、构建变红，而不是等玩家来报。三端单测 569 项（上一版 542）。CI 增加产物级断言：看 jar 里面的重定位 FlatLaf、公共包引用与两个 Skija 嵌套库。

----

**Fixed**

- every CI-built jar claiming to come from uncommitted source: the build identity line said "git <sha>+dirty" while the checkout it came from was pristine, because the gradlew wrappers had no executable bit in the index and the workflow's chmod +x therefore counted as a change to a tracked file. Windows never shows it, so only whoever downloaded the artifact ever saw the false flag. The bit is in the index now, and CI asserts the stamp on every build.
- opening the panel on a non-Windows platform taking the game down: the bundled native is Windows x64 only, and the first draw on any other platform lands in the native layer, where the JVM dies rather than throwing. The native is now probed once at startup by actually loading it, and without it the panel stays closed: vanilla chat is untouched and one log line names the platform and the reason. This release does not claim non-Windows support; it claims it will not crash.

**Added**

- a render profile under the debug switch: while the panel is open it reports frame time and per-frame object allocation, image decode time and text shaping time, as p50/p95/max/mean every ten seconds or so. This release ships the baseline only and optimises nothing.
- artifact-level assertions to CI: the relocated FlatLaf inside the jar, references to the public package, and both nested Skija libraries.

**Changed**

- the draw layer to have a regression net: the whole panel now renders onto an offscreen raster surface in tests, so a native handle used after release kills the test process and turns the build red instead of waiting for a player to report it. 569 unit tests across the three targets, up from 542.

## v0.2.11

本版清掉的都是「外部环境」的毛病：别人发来的消息格式、别人内嵌的同名库、别人的光影包，以及"报 bug 时说不清是哪个构建"。四个目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）同步实现。

**修复**

- 图片码写法稍有不同（小写 `cicode`、参数顺序颠倒）就整条当普通文字显示——协议原文画进气泡、末尾还被当成链接，点一下报错；现在统一到一份规则，认不出的码显示占位符。
- 装了另一个也内嵌 FlatLaf 的模组时，图片选择器崩在 `ClassNotFoundException`——两份副本抢同一个公共包名；现在我们把 FlatLaf 收进私有包名，别人抢不走。
- 增量编译偶尔会吃掉 Mixin 的 refmap，打出来的 jar 一启动就报 `No refMap loaded`；现在有构建闸盯着，缺了直接让构建失败。
- 模糊渲染出错时每帧重试、每帧刷日志，一个确定的错误把自己埋掉；现在首次失败即熔断，面板退成实色继续用。
- NeoForge 上的环境摘要自相矛盾——那行前半句说"没打包原生库"、末尾却写"原生库已加载 181 ms"；原生库一直是好的，是诊断自己错了（版本号靠加载器的资源枚举去找，而枚举三端不一致）。现在先问加载结果再写版本，只有加载确实失败才说"没打包"，否则直接从我们自己的产物里读出真版本。本版是同名重新上传，两个 0.2.11 用日志里的 `sha256:` 区分。

**新增**

- 启动时打一行构建身份（版本 / 加载器 / 实际加载的 jar 名 / 该文件 SHA-256 / 提交号）。文件名可以被改得认不出来，内容哈希不会——这一行就能唯一定位是哪一个构建。
- 调试开关打开后打一整块环境摘要：FlatLaf 是从哪个 jar 加载的、Skija 原生库有没有加载成功（花了多少毫秒）、GPU 与驱动、以及关键开关。整块是一条日志记录，连着复制不会被别的模组插断。
- 调试开关下按键、字符、点击都进日志。界面是 Skia 自绘的，原版那套控件调试手段用不上，这是查"这个按钮点了没反应"唯一可靠的办法。

**更改**

- 补上 Skia 会改动、而我们此前没有保存的 OpenGL 状态（混合方程、混合常量色、正面朝向、模板）。漏掉它们的表现不是报错，而是别人画的东西少像素或正反面反了。
- 排查文档（中英）新增「怎么开调试、该把哪几行交上来」。

----

**Fixed**

- image codes with a different spelling (lower-case tag, reordered parameters) being dumped into chat as raw protocol text with a clickable tail that threw when clicked; one tolerant grammar now covers every spelling, and a code we cannot read shows a placeholder instead of the protocol.
- the image picker crashing with ClassNotFoundException when another mod bundles FlatLaf under the same public package name; our copy is now packed under a private package and can no longer be shadowed.
- incremental builds silently losing the Mixin refmap, which produced jars that died at startup with "No refMap loaded"; a build gate now fails the build instead.
- a failed panel blur retrying and logging on every frame, burying its own cause; the first failure now disables it for the session and the panel keeps its solid background.
- the Skija row of the environment summary contradicting itself on NeoForge: one half said "no native bundled" while the other said "natives loaded in 181 ms". The native was always fine; the diagnostic was wrong, because the version lookup asks the loader to list a resource inside a nested jar, which Forge does, NeoForge does not, and Fabric flattens into place. The load result is now read first, only a real load failure may claim the native is missing, and otherwise the version is read straight out of our own artifact. This is a same-version re-upload; tell the two 0.2.11 builds apart by the sha256 in their log.

**Added**

- a one-line build identity at startup (version, loader, the jar actually loaded, its SHA-256 and the commit it came from), so a single log line pins down which build produced it.
- a full environment summary under the debug switch: which jar the FlatLaf in use came from, whether the Skija native library loaded and how long it took, the GPU and driver, and the switches. It is emitted as one log record, so copying it cannot be cut apart by other mods' lines.
- input logging under the debug switch (key, character, click point and the panel coordinates it maps to). The UI is drawn by Skia, so none of the usual widget debugging applies, and this is the only reliable way to chase a button that does nothing.

**Changed**

- the render-state save/restore to cover what Skia moves (blend equation, blend colour, front face and the stencil family); a leak there raises no error at all and shows up as another mod's geometry missing pixels or facing backwards.

**Docs**

- both troubleshooting pages now explain how to turn debug on and which lines to send.

## v0.2.10

本版是「单分支多目标」重铸后的第一次发版，也是商店线上 0.2.9 之后的第一版。开发期内部号一度写到 0.2.91，但它从未发过版 —— 为了让商店版本号保持递增，这里回到 0.2.10：下面既包含那批修复，也包含此后落到 main 的修复。三个目标（Fabric 1.21.1 / NeoForge 1.21.1 / Forge 1.20.1）现在由同一份源码产出。

**修复**

- 玩家卡片右键菜单的「取消屏蔽」点不到——绘制按 3 行、点击判定只按 2 行，第三行永远在判定区外；现在绘制与三个点击入口共用同一行数计算。
- 别人 @ 你时名字前的称号颜色消失——NeoForge / Forge 的签名聊天捕获把 unsigned 富文本丢成了纯文本；现在改取 decoratedContent()，@ 提及动作改插真实玩家名，并在客户端用本地已知称号给 @ 提及重新着色。
- 引用回复的正文样式丢失——正文此前由解析出的纯文本重建；现在从富文本行里 slice 正文，服务器样式（含 @ 提及颜色）保留，文本对不上时回退旧行为。
- 设置页与个人资料页的列表打开时停在底部——滚动控制器一律「首帧贴底」（公屏要的正是这个），可这两页也想贴底；现在控制器带上下锚定策略，这两页改为顶部锚定，公屏行为不变。
- Forge 1.20.1 上点服务端下发的常用语没反应——该目标的点击分支里缺「插入服务端常用语」这一支（1.21.1 两端都有），落在空 default 上；现在补齐。

----

This is the first release from the single-branch multi-target line, which builds all three jars from one source; it renumbers to 0.2.10 because the internal 0.2.91 label was never released and store versions must keep increasing.

**Fixed**

- the player-card menu's unblock row being unclickable because the hit test used two rows while the drawing used three.
- coloured @mentions losing their decoration: NeoForge/Forge signed-chat capture dropped unsigned rich content, so it now takes decoratedContent(), mention actions insert the real profile name, and local mentions are re-coloured from the locally known decoration.
- quoted reply bodies losing their rich styles: the body is now sliced from the rich line instead of rebuilt from plain text, with the old literal fallback when the visible text does not match.
- the settings and profile lists opening at the bottom: every scroll controller snapped to the newest entry on its first frame, which chat wants and those two lists do not, so the controller now takes an anchor policy and they pass top.
- server-offered quick phrases doing nothing when clicked on Forge 1.20.1, whose click handling lacked the insert-from-server branch the other two targets have.

## v0.2.9

**新增**

- **服务端下发**——客户端进服会拿到本服的表情包、常用语与服务器标识（`server-icon.png` + MOTD）。表情面板多出只读的「本服」分区、常用语面板多出只读的「本服」分组；传输走新的 `atomchat-dist` 通道，逐文件 sha256 校验、只补差量（删掉一个表情下次进服只补那一个），客户端硬上限 200 个 / 16 MB，失败会写明原因进服务端日志。
- **`/atomchat gui` 服务端配置屏**（OP 2 级，单人存档自动放行）——游戏内改开关、数值、面板显示名与服务端常用语；服务端重新校验值域，并用版本号拒绝过期编辑。
- **服务端托管数据默认 7 天清理**（`retentionDays` 由 30 改为 7，头像库新增 `maxAvatarTotalMb`），清理时机改为开服 + 每 5 分钟 + 上传后，掉线即清未完成的上传缓冲；客户端图片缓存同样 7 天未用自动清理。

**更改**

- 本地表情上限 10 → 20 且表情格可滚动；客户端新增「接收本服下发内容」隐私开关（默认开）；服务端新增 `packEnabled` / `packMaxFiles` / `packMaxMb` / `packName` / `phrases` 五个配置键。

**修复**

- 增量补差（客户端删过或改过已下发文件时）此前会因「清单里未下载的文件缺字节」整包失败；现在会先把保留的文件重新校验后补进包里。删掉一条服务端常用语保存后，面板里那条还会在（磁盘其实已存对）——常用语与服名随清单下发，面板读的是进服缓存；现在保存成功后客户端会重新握手，改配置的人立刻生效，其他人下次进服生效。细调：服务端表情格与本地一样有悬停高亮（只是没有删除按钮），服务端常用语与本地同色且同样有悬停高亮，服务器没有可下发内容时不显示任何服务端相关行；服务端配置屏改成两段小节、单位写进标签、毫秒冷却旁显示换算秒数，数值越界先在客户端拦下并指出是哪个字段。客户端常用语默认自带一条 /atomchat gui（种一次，删掉不再回来）。
- 装了抢先初始化 AWT 的模组（如 TFC）时，图片 / 头像 / 壁纸的文件选择窗口打不开——Minecraft 的 `Main` 会把 `java.awt.headless` 写成 true，而 `GraphicsEnvironment` 的判定是一次性静态缓存，谁先碰 AWT 谁就把它锁死，之后 `new JFrame` 抛 `HeadlessException` 且被静默吞掉。现在由 Mixin 插件在所有模组构造之前先认领 AWT，仍失败会在日志与游戏内明确报错。
- 保存服务端托管的图片必定失败（伪协议被当 HTTP url，抛 `invalid URI scheme`），建议文件名还含 Windows 非法字符；现在按 scheme 走同一条字节来源，文件名统一清洗。
- 玩家自己的表情会被算进服务端下发包（下发源与本地表情目录原本是同一个文件夹），单机与 LAN 主机会把自己的收藏推给访客；下发源已独立为 `config/atomchat/server-emotes/`，专用服务器首次构建时自动搬运旧文件，单机 / LAN 不再外推。

----

**Added**

- server-offered content - a client picks up the server's emote pack, phrases and identity (server-icon.png plus MOTD) on join. The emote panel gains a read-only "this server" section and the phrase panel a read-only group; the transfer runs over a new atomchat-dist channel with per-file SHA-256 verification and incremental fetch (deleting one emote costs one file next join), a client-side hard cap of 200 files / 16 MB, and a written reason in the server log for every failure.
- /atomchat gui - an in-game server settings screen (OP level 2, always allowed in single-player) for the master switches, the numeric limits, the panel name and the server phrases; the server re-validates every field and refuses stale edits by version.
- hosted data now defaults to a 7-day retention (retentionDays 30 to 7, plus a separate avatar store cap, maxAvatarTotalMb); the sweep runs at server start, every five minutes and after each upload, and a player leaving drops their unfinished upload buffers; the client image cache expires after seven days unused as well.

**Changed**

- the local emote cap went from 10 to 20 with a scrollable grid; the client gained an "accept server packs" privacy switch (on by default); the server gained five config keys (packEnabled, packMaxFiles, packMaxMb, packName, phrases).

**Fixed**

- an incremental sync (after the client deleted or edited an offered file) used to fail as a whole because the manifest files it did not download had no bytes; kept files are now re-verified and folded back in. Polished: server-emote cells highlight on hover like local ones (they just carry no delete button), server phrases use the same colour and the same hover highlight as local ones, and nothing server-related is shown when the server offers nothing. The server settings screen is grouped into two labelled sections with units spelled out and a live "3.0 s" twin for the millisecond cooldown, and out-of-range values are caught client-side and name the field. A fresh client config also starts with one quick phrase, /atomchat gui, seeded once so deleting it sticks. Saving now refreshes the editor's own panel immediately (others pick the change up on their next join).
- the image picker (send sticker / avatar / wallpaper) would not open once any mod reached AWT first - TFC does it through a java.awt.Color field on an enum. Minecraft's Main writes java.awt.headless=true and GraphicsEnvironment caches that answer, so the property write AtomChat performed afterwards was ignored and new JFrame threw HeadlessException, which the log swallowed; the player saw a button that did nothing. A mixin plugin now claims the AWT toolkit before any mod is constructed, and a failure is reported in the log and in game.
- saving a server-hosted image always failed - an atomchat-media: url was handed to the HTTP client and rejected as an invalid URI scheme, and the suggested file name carried a colon. Bytes now come from the same source the renderer uses and file names are sanitised.
- a player's own emotes leaked into the pack a server offers, because the pack source and the local emote folder were the same directory; single-player and LAN hosts pushed their own stickers to guests. The pack source is now config/atomchat/server-emotes/, with a one-time carry-over on dedicated servers and nothing moved on a client.

## v0.2.8

**修复**

- Forge 1.20.1 打开聊天面板后画面整片变黑（面板短短一瞬间还能看到，随后黑屏；游戏不崩溃，仍能打字、发图）——模糊 pre-pass 用裸 GL 写状态，绕过了 Blaze3D「缓存相等就不碰驱动」的门控 setter，于是驱动与游戏对当前纹理单元的认知长期不一致，之后原版与 Embeddium 的纹理绑定全部落到错误的单元；现在状态改为「先写驱动、再镜像缓存」，并把帧缓冲、视口与 unpack 像素状态一并保存还原。
- 模糊「被请求但这一帧没落地」时面板改用不透明底色兜底，不再用 93% 半透明的近黑底色（面板在窗口里几乎铺满时看起来就是整屏黑）；模糊失败会打一条节流 GL 错误警告并自动回退。
- 开面板滑入动画期间，面板淡入图层会裁掉自己的左边缘（图层余量 32px、滑入起点 36px），现在按滑动距离取并集。

**加固**

- 头像取色读取皮肤纹理的裸纹理绑定同样镜像 Blaze3D 缓存；以上修复三端同源，Fabric 1.21.1 与 NeoForge 1.21.1 一并生效。

----

**Fixed**

- opening the chat panel on Forge 1.20.1 turned the whole screen black (the panel was visible for an instant, then the screen went black; the game did not crash and typing/image uploads still worked). The blur pre-pass wrote GL state raw, bypassing Blaze3D's cache-gated setters ("equal cache means do not touch the driver"), so the driver and the game disagreed about the active texture unit and every later vanilla/Embeddium bind landed on the wrong one. State is now written to the driver and mirrored back into the cache, and the framebuffer, viewport and unpack pixel state are saved and restored too.
- when the blur is requested but does not land this frame the panel now falls back to an opaque background instead of a 93%-opaque near-black tint that read as a full-screen black panel; a failed blur logs one throttled GL error warning and falls back.
- the panel's fade layer clipped its own left edge while the open animation slid it in (32px of layer slack against a 36px slide); the layer now spans the slide.

**Hardened**

- the avatar skin read-back mirrors the texture cache too. All of the above are shared across the three builds, so Fabric and NeoForge 1.21.1 get them as well.

## v0.2.7

**新增**

- 服务端媒体托管 —— 服务端 `config/atomchat/atomchat-server.json` 的 `hostingEnabled`（默认开）决定聊天图片与 GIF 是托管在服务器上还是继续走外部图床；托管时客户端分块上传、服务端按 sha256 去重存进 `atomchat-data/media/`、消息里写 `atomchat-media:<id>` 短链、接收方按需分块拉取，全程走游戏连接、不开 HTTP 端口，上传有大小上限 / 魔数校验 / 限速 / 总量与时效修剪，任何失败都自动回退图床。
- GIF 动图 —— 聊天图片与表情包支持 `.gif`，视口内循环播放（384px / 120 帧 / 800 万像素预算，超出截断或降级首帧）。

**修复**

- 引用自己的消息时气泡里多出「引用 @名: 文本」前缀；透明底图片 / 动图背后透出灰底板；点击面板下半区会碰到看不见的原版聊天（触发点击事件、吞掉点击刷新未读、滚轮滚隐藏历史）。三条都只影响显示与输入，不改消息内容。

**更改**

- 表情面板降采样到 128px 且只显示首帧，格子不再逐帧播放动图（发送出去仍播放）。

----

**Added**

- server-side media hosting. The server config `config/atomchat/atomchat-server.json` (`hostingEnabled`, on by default) decides whether chat images and GIFs are hosted on the server or keep going to the external image host. When hosting, the client uploads in chunks, the server deduplicates by sha256 into `atomchat-data/media/`, messages carry an `atomchat-media:<id>` link, and receivers fetch the bytes in chunks over the game connection - no HTTP port is ever opened. Uploads are size-capped, magic-checked, rate-limited and pruned by total size and age, and any failure falls back to the external host automatically.
- animated GIFs for chat images and emotes, looping in the viewport (384px / 120 frames / 8M pixel budget, trimmed or degraded to the first frame beyond that).

**Fixed**

- the quote prefix ("quote @name: text") leaking into your own bubble, transparent PNG/GIFs rendering on a grey plate, and clicks in the lower half of the panel reaching the hidden vanilla chat (firing a hidden line's click event, swallowing the click to flush unread messages, or scrolling the hidden history with the wheel).

**Changed**

- the emote grid now decodes at 128px and shows the first frame only instead of animating every cell (sent emotes still animate).

## v0.2.6.1

**新增**

- Forge 1.20.1 构建 —— 与 Fabric / NeoForge 1.21.1 功能对齐的第三个平台版本，Skija 与 FlatLaf 以 JarJar 内嵌，安装方式同样是往 mods 里丢一个 jar。

**修复**

- 服务器给玩家名加前缀（队伍 / 称号）、消息又走无身份中继（NCR 类）时，自己发的消息会回显成两条 —— 三端现在都在发送时记下实际内容，收到回显后按内容加 10 秒时效判定并吞掉自己那一条；他人消息与 /team 一类命令反馈不受影响。

----

**Added**

- a Forge 1.20.1 build, the third platform target, feature-matched with the Fabric and NeoForge 1.21.1 builds; Skija and FlatLaf ride along as JarJar-embedded jars, so it installs the same way, one jar into mods.

**Fixed**

- own messages were echoed back twice when the server decorates player names (team or title prefix) and the relay strips the channel identity (NoChatReports-style); all three builds now record what they sent and swallow the matching line within a 10-second window, leaving other players' messages and command feedback alone.

## v0.2.6-hotfix

**修复**

- Fabric 端打开聊天面板后，只要列表里出现自己发的消息（文字或图片）就会崩溃退出（本次仅涉及 Fabric 构建；NeoForge 版功能与 0.2.6 完全一致，版本号同步仅为让两个 jar 在同一 Release 中对齐）。原因是面板的匿名内部类直接读取父类 Screen 的 protected client 字段——开发环境里两者同包所以合法，Fabric 把 Minecraft 重映射到另一个包后这条读取不再被允许，运行时抛 IllegalAccessError。Fabric 端现在持有自己的 client 句柄，与 NeoForge 端写法一致。

----

**Fixed**

- a Fabric-only crash when the chat panel rendered one of your own messages, text or image (the NeoForge build is functionally identical to 0.2.6 and only carries the matching version number so both jars ship in one release) — an anonymous inner class read the inherited protected client field of Screen, which is legal only while both share a package in dev; Fabric remaps Minecraft into a different package at runtime, so the JVM rejects the read with IllegalAccessError. The Fabric build now keeps its own client handle, matching the NeoForge build.

## v0.2.6

**新增**

- 公屏消息分类过滤 —— 标题栏返回键旁的按钮在「全部 / 仅系统 / 仅玩家」间循环，图标随状态切换、过滤生效时呈强调色；纯视图过滤，未读角标与会话预览仍统计全部消息。

**修复**

- NCR 类中继服务器上自己气泡显示裸名；发送者名字行继承服务器的下划线与点击事件；复读合并没有时间窗、且合并会让文本选中与跳转高亮失效；拖选中滚动后 Ctrl+C 复制为空；emoji 被代理对劈半产生乱码。

**更改**

- 消息折行加入布局缓存，长列表滚动与打开面板明显更流畅。

----

**Added**

- a public-feed filter button next to the header back arrow, cycling all / system-only / players-only (icon changes per state, accented while filtering). View-only — unread badges and previews still count every message.

**Fixed**

- bare own names on relay servers (NCR-style), sender name rows inheriting server underlines and click events, anti-spam merging with no time window (and merging dropping text selections and jump highlights), empty Ctrl+C after scrolling during a selection, and emoji split in half by surrogate pairs.

**Changed**

- layout cache for message wrapping, making long-list scrolling and panel opening noticeably smoother.

## v0.2.5-hotfix

**修复**

- 部分 NeoForge 整合包注册表冻结导致整个 mod 加载失败（音效注册改走 RegisterEvent，失败仅损失提示音）。

----

**Fixed**

- a registry-freeze crash that broke the whole mod in some NeoForge modpacks — sound registration now goes through RegisterEvent and degrades to a lost cue sound only.

## v0.2.5

**新增**

- 消息通知横幅、提示音、通知设置分组。

**修复**

- 头像同步误判停用、发送者名字丢色、面板背景色失效、装饰名泄漏尖括号、横幅把界面推出屏幕。

----

**Added**

- message notification banners, cue sounds, notification settings group.

**Fixed**

- avatar-sync misdetection, sender-name color loss, ineffective panel background color, decorated-name bracket leaks, banner pushing the UI off-screen.

