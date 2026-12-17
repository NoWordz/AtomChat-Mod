# 平台接缝清单

> **这是生成物**，由 `tools/gen_seams.py` 扫描 `platforms/` 与 `shared/`、`layers/` 产出，
> CI 校验它与代码是否同步（`python3 tools/gen_seams.py --check`）。手改会在下一次校验里红。

`platforms/<目标>/` 下每个 java 文件属于下面两组之一，依据是**共用代码引不引用它**：

| 组 | 含义 | 新增一个目标时 |
|---|---|---|
| **甲：共用代码引用了的** | `shared/` 或某个共享层里出现了这个类型 | **必须提供同名类型**，否则共用层编不过 |
| **乙：平台内部的** | 只有该目标自己的代码用它 | 不必提供 |

分组是编译期事实：甲组少一个类型，那个目标当场编不过。判据用简单名的词边界匹配
（覆盖 import 全限定名与同包简单名两种写法），偏保守 —— 注释里的提及也算，宁可多列。

当前：甲组 **583** 个，乙组 **410** 个。

## 甲：共用代码引用了的（接缝）

| 类型 | 出现的目标 |
|---|---|
| `com.atom.chat.AtomChat` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.AtomChatClient` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.api.card.BuiltInCardParsers` | 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.api.card.ItemCardItems` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.audio.FeedbackSoundController` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.avatar.ColorPickerOverlay` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.avatar.ImageCropper` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.BuiltInCardAdapter` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.BuiltInCardRenderer` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.CardActionExecutor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.CardHitRegion` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.CardHudBridge` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.ComponentCardAdapter` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.MinimapPreviewSampler` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.MinimapTerrainSampler` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.card.ShareCardClientPolicyTest` | 1.21.1-fabric |
| `com.atom.chat.chat.ChatClassifier` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.ChatClassifierTest` | 1.21.1-fabric |
| `com.atom.chat.chat.ChatMessage` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.ChatMessageTest` | 1.21.1-fabric |
| `com.atom.chat.chat.ChatPipeline` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.Cicodes` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.ComponentIdentity` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.ComponentIdentityTest` | 1.21.1-fabric |
| `com.atom.chat.chat.EasyBotParser` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.LocalEcho` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.MentionHighlighterTest` | 1.21.1-fabric |
| `com.atom.chat.chat.MessageFilterTest` | 1.21.1-fabric |
| `com.atom.chat.chat.MessageGroupingTest` | 1.21.1-fabric |
| `com.atom.chat.chat.MessageMergeTest` | 1.21.1-fabric |
| `com.atom.chat.chat.NativeDeletionHookTest` | 1.21.1-fabric |
| `com.atom.chat.chat.NativeMessageBehaviorTest` | 1.21.1-fabric |
| `com.atom.chat.chat.NativeMessageBridge` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.OutgoingMessagesTest` | 1.21.1-fabric |
| `com.atom.chat.chat.OwnIdentity` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.PrivateChatParser` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.PrivateChatStoreTest` | 1.21.1-fabric |
| `com.atom.chat.chat.PrivateMessageRecognition` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.PrivateMessageRecognitionTest` | 1.21.1-fabric |
| `com.atom.chat.chat.RichChatPartsTest` | 1.21.1-fabric |
| `com.atom.chat.chat.SendPipeline` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.SendPipelineTest` | 1.21.1-fabric |
| `com.atom.chat.chat.SenderMeta` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.SenderMetaTest` | 1.21.1-fabric |
| `com.atom.chat.chat.SenderNamePresentationTest` | 1.21.1-fabric |
| `com.atom.chat.chat.ServerTemplateRecognition` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.ServerTemplateRecognitionTest` | 1.21.1-fabric |
| `com.atom.chat.chat.StructuredPlayerMessageTest` | 1.21.1-fabric |
| `com.atom.chat.chat.SystemChatDelivery` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.TeleportCommands` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.chat.TellClickDetector` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.fun.ChatEffectEventsTest` | 1.21.1-fabric |
| `com.atom.chat.history.ChatHistory` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.AvatarRenderer` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.DragDropPasteUpload` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.DragDropPasteUploadTest` | 1.21.1-fabric |
| `com.atom.chat.image.ImageUploadPipeline` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.ImageUploadPipelineTest` | 1.21.1-fabric |
| `com.atom.chat.image.NativeDialogBridge` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.NativeDialogBridgeTest` | 1.21.1-fabric |
| `com.atom.chat.image.OwnPlayerAvatarSource` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.image.SkinResolver` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.ChatHudMixin` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.ChildFocusAccessor` | 1.21.1-fabric, 1.21.11-fabric |
| `com.atom.chat.mixin.ComposerSuggestionAccessor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.MessageHandlerMixin` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.MinecraftClientMixin` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.MouseHandlerAccessor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.NativeFontAccess` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge |
| `com.atom.chat.mixin.NativeFontStorageAccess` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.mixin.SuggestionWindowAccessor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.AvatarCompanionClient` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.AvatarCompanionServer` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.ConfigAdminClientTransport` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.ConfigAdminPayloads` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.ConfigAdminServer` | 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.ConfigPayloads` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.ConfigPayloadsCodecTest` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge |
| `com.atom.chat.net.ConfigScreenClient` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.MediaCompanionClient` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.MediaCompanionServer` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.PackPayloads` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.PackPayloadsCodecTest` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge |
| `com.atom.chat.net.PackSyncServer` | 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.PokeCompanionClient` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.net.PokeCompanionServer` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.notification.NotificationBanner` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.notification.NotificationBannerRichTextTest` | 1.21.1-fabric |
| `com.atom.chat.notification.NotificationController` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.notification.NotificationHudEditorScreen` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.notification.NotificationHudOverlay` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.notification.NotificationHudVisibility` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.page.ConversationListPage` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.page.MessageBubbleStyleTest` | 1.21.1-fabric |
| `com.atom.chat.page.MessageImageHitTest` | 1.21.1-fabric |
| `com.atom.chat.page.MessageListView` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.page.MessageResponsiveLayoutTest` | 1.21.1-fabric |
| `com.atom.chat.page.ProfilePage` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.platform.NeoForgePlatform` | 1.21.1-neoforge |
| `com.atom.chat.reaction.ReactionClientIdentityTest` | 1.21.1-fabric |
| `com.atom.chat.render.BlockedCardShadowTest` | 1.21.1-fabric |
| `com.atom.chat.render.ClickableSpan` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.GlStateUtil` | 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.GoldenFrameTest` | 1.21.1-fabric |
| `com.atom.chat.render.ItemIconModelView` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge |
| `com.atom.chat.render.ItemIconRenderer` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.NativeFontOptions` | 1.20.1-forge, 1.21.1-neoforge |
| `com.atom.chat.render.NativeFontRenderer` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.NativeGlyphRaster` | 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.NativeGlyphSource` | 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.NativeGlyphUpload` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.OffscreenRenderTest` | 1.21.1-fabric |
| `com.atom.chat.render.PanelBlurRenderer` | 1.20.1-fabric, 1.20.1-forge, 1.21.1-fabric, 1.21.1-neoforge, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.RichTextRenderer` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.render.SkiaGraphics` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.screen.AtomChatScreen` | 1.20.1-forge, 1.21.1-neoforge |
| `com.atom.chat.screen.ScreenMetrics` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.settings.SettingsActions` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.settings.SettingsActionsTest` | 1.21.1-fabric |
| `com.atom.chat.settings.SettingsCatalog` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.settings.SettingsHomePage` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.settings.SettingsSectionPage` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.text.ChatTextRewriter` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.text.ChatTextRewriterTest` | 1.21.1-fabric |
| `com.atom.chat.text.InlineItemLayoutTest` | 1.21.1-fabric |
| `com.atom.chat.text.RichText` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.text.RichTextLayoutTest` | 1.21.1-fabric |
| `com.atom.chat.text.RichTextTest` | 1.21.1-fabric |
| `com.atom.chat.text.RichTextTestExtra` | 1.21.1-fabric |
| `com.atom.chat.ui.AccountFormScreen` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.ui.EmojiPanel` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.ui.QuickPhrasePanel` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.ui.ReactionProjectionTest` | 1.21.1-fabric |
| `com.atom.chat.util.FilePicker` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.util.ImagePreview` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `com.atom.chat.util.NativeWindowOwner` | 26.3-fabric |
| `io.github.reserveword.imblocker.common.gui.MinecraftTextFieldWidget` | 26.2-fabric |
| `io.github.reserveword.imblocker.common.gui.mc.MinecraftTextFieldWidget` | 26.2-fabric |
| `net.minecraft.client.gui.screen.AtomChatScreen` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `net.minecraft.client.gui.screen.AtomChatSuggestor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `net.minecraft.client.gui.screen.SuggestorWiring` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |
| `net.minecraft.client.gui.screen.SuggestorWiringTest` | 1.21.1-fabric |
| `net.minecraft.client.gui.screen.VanillaCompletionStartupTest` | 1.21.1-fabric |
| `net.minecraft.client.gui.screen.atomchat.ChatInputSuggestorAccessor` | 1.21.1-fabric, 1.21.11-fabric, 26.1.2-fabric, 26.2-fabric, 26.3-fabric |

## 乙：平台内部的

| 目标 | 类型 |
|---|---|
| 1.20.1-fabric | `com.atom.chat.AddonPanelScreen` |
| 1.20.1-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 1.20.1-fabric | `com.atom.chat.mixin.TrChatChannelPacketMixin` |
| 1.20.1-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 1.20.1-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.AvatarPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.CardCompanionClient` |
| 1.20.1-fabric | `com.atom.chat.net.CardCompanionServer` |
| 1.20.1-fabric | `com.atom.chat.net.CardPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 1.20.1-fabric | `com.atom.chat.net.MediaPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.PackNetClient` |
| 1.20.1-fabric | `com.atom.chat.net.PackNetServer` |
| 1.20.1-fabric | `com.atom.chat.net.PlayChannel` |
| 1.20.1-fabric | `com.atom.chat.net.PlayClient` |
| 1.20.1-fabric | `com.atom.chat.net.PlayServer` |
| 1.20.1-fabric | `com.atom.chat.net.PokePayloads` |
| 1.20.1-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 1.20.1-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 1.20.1-fabric | `com.atom.chat.net.ProfilePayloads` |
| 1.20.1-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 1.20.1-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 1.20.1-fabric | `com.atom.chat.net.ReactionPayloads` |
| 1.20.1-fabric | `com.atom.chat.net.TestCompanionServer` |
| 1.20.1-fabric | `com.atom.chat.net.TestPayloads` |
| 1.20.1-fabric | `com.atom.chat.platform.FabricPlatform` |
| 1.20.1-fabric | `com.atom.chat.screen.ComposerFieldHeight` |
| 1.20.1-fabric | `com.atom.chat.net.DedicatedDebugConfigTest` |
| 1.20.1-fabric | `com.atom.chat.net.PlayChannelTest` |
| 1.20.1-fabric | `com.atom.chat.notification.NotificationHudEditorFramebufferTest` |
| 1.20.1-forge | `com.atom.chat.AddonPanelScreen` |
| 1.20.1-forge | `com.atom.chat.api.card.AtomChatCards` |
| 1.20.1-forge | `com.atom.chat.channel.ChannelNetwork` |
| 1.20.1-forge | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 1.20.1-forge | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 1.20.1-forge | `com.atom.chat.mixin.NativeFontStorageMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 1.20.1-forge | `com.atom.chat.mixin.TrChatChannelPacketMixin` |
| 1.20.1-forge | `com.atom.chat.net.AccountFormClientTransport` |
| 1.20.1-forge | `com.atom.chat.net.AccountFormPayloads` |
| 1.20.1-forge | `com.atom.chat.net.AvatarPayloads` |
| 1.20.1-forge | `com.atom.chat.net.CardCompanionClient` |
| 1.20.1-forge | `com.atom.chat.net.CardCompanionServer` |
| 1.20.1-forge | `com.atom.chat.net.CardPayloads` |
| 1.20.1-forge | `com.atom.chat.net.ConfigScreenServer` |
| 1.20.1-forge | `com.atom.chat.net.ForgeWireIo` |
| 1.20.1-forge | `com.atom.chat.net.MediaPayloads` |
| 1.20.1-forge | `com.atom.chat.net.MentionAllPayloads` |
| 1.20.1-forge | `com.atom.chat.net.PackNetClient` |
| 1.20.1-forge | `com.atom.chat.net.PackNetServer` |
| 1.20.1-forge | `com.atom.chat.net.PokePayloads` |
| 1.20.1-forge | `com.atom.chat.net.ProfileCompanionClient` |
| 1.20.1-forge | `com.atom.chat.net.ProfileCompanionServer` |
| 1.20.1-forge | `com.atom.chat.net.ProfilePayloads` |
| 1.20.1-forge | `com.atom.chat.net.ReactionBroadcastMessage` |
| 1.20.1-forge | `com.atom.chat.net.ReactionCompanionClient` |
| 1.20.1-forge | `com.atom.chat.net.ReactionCompanionServer` |
| 1.20.1-forge | `com.atom.chat.net.ReactionPacketIdentity` |
| 1.20.1-forge | `com.atom.chat.net.ReactionPayloads` |
| 1.20.1-forge | `com.atom.chat.net.TestCompanionClient` |
| 1.20.1-forge | `com.atom.chat.net.TestCompanionServer` |
| 1.20.1-forge | `com.atom.chat.net.TestPayloads` |
| 1.20.1-forge | `com.atom.chat.platform.ForgePlatform` |
| 1.20.1-forge | `com.atom.chat.screen.CompletionVersionPolicy` |
| 1.20.1-forge | `com.atom.chat.screen.ComposerFieldHeight` |
| 1.20.1-forge | `com.atom.chat.net.AvatarCompanionServerTest` |
| 1.20.1-forge | `com.atom.chat.render.NativeFontProviderTest` |
| 1.20.1-forge | `com.atom.chat.screen.AtomChatScreenMessageLookupTest` |
| 1.20.1-forge | `com.atom.chat.screen.NativeScreenRedactionTest` |
| 1.20.1-forge | `com.atom.chat.testing.ForgeEventBusAgent` |
| 1.20.1-forge | `com.atom.chat.testing.ForgeEventBusAgentProbe` |
| 1.21.1-fabric | `com.atom.chat.AddonPanelScreen` |
| 1.21.1-fabric | `com.atom.chat.api.card.AtomChatCards` |
| 1.21.1-fabric | `com.atom.chat.channel.ChannelNetwork` |
| 1.21.1-fabric | `com.atom.chat.compat.FabricAtomLibVersion` |
| 1.21.1-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 1.21.1-fabric | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 1.21.1-fabric | `com.atom.chat.mixin.NativeFontStorageMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 1.21.1-fabric | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 1.21.1-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 1.21.1-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.AvatarPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.CardCompanionClient` |
| 1.21.1-fabric | `com.atom.chat.net.CardCompanionServer` |
| 1.21.1-fabric | `com.atom.chat.net.CardPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 1.21.1-fabric | `com.atom.chat.net.FabricWireIo` |
| 1.21.1-fabric | `com.atom.chat.net.MediaPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.PackNetClient` |
| 1.21.1-fabric | `com.atom.chat.net.PackNetServer` |
| 1.21.1-fabric | `com.atom.chat.net.PokePayloads` |
| 1.21.1-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 1.21.1-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 1.21.1-fabric | `com.atom.chat.net.ProfilePayloads` |
| 1.21.1-fabric | `com.atom.chat.net.ReactionBroadcastMessage` |
| 1.21.1-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 1.21.1-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 1.21.1-fabric | `com.atom.chat.net.ReactionPacketIdentity` |
| 1.21.1-fabric | `com.atom.chat.net.ReactionPayloads` |
| 1.21.1-fabric | `com.atom.chat.net.TestCompanionClient` |
| 1.21.1-fabric | `com.atom.chat.net.TestCompanionServer` |
| 1.21.1-fabric | `com.atom.chat.net.TestPayloads` |
| 1.21.1-fabric | `com.atom.chat.platform.FabricPlatform` |
| 1.21.1-fabric | `com.atom.chat.screen.CompletionVersionPolicy` |
| 1.21.1-fabric | `com.atom.chat.chat.MarkdownIngressTest` |
| 1.21.1-fabric | `com.atom.chat.compat.FabricAtomLibVersionTest` |
| 1.21.1-fabric | `com.atom.chat.net.AvatarCompanionServerTest` |
| 1.21.1-fabric | `com.atom.chat.page.MessageListViewSelectionCopyTest` |
| 1.21.1-fabric | `com.atom.chat.render.GlHudHintTest` |
| 1.21.1-fabric | `com.atom.chat.render.NativeChatHudGeometryTest` |
| 1.21.1-fabric | `com.atom.chat.render.NativeChatHudOwnedInkTest` |
| 1.21.1-fabric | `com.atom.chat.render.NativeChatHudStateTest` |
| 1.21.1-fabric | `com.atom.chat.render.NativeFontProviderTest` |
| 1.21.1-fabric | `com.atom.chat.render.NativeFontReloadTargetTest` |
| 1.21.1-fabric | `com.atom.chat.render.PanelBlurReloadTest` |
| 1.21.1-fabric | `com.atom.chat.settings.SettingsHomeReplicationTest` |
| 1.21.1-fabric | `com.atom.chat.testing.FabricPackageAccessAgent` |
| 1.21.1-fabric | `com.atom.chat.text.RichTextSectionCodeTest` |
| 1.21.1-fabric | `com.atom.chat.ui.ComposerPanelWheelTest` |
| 1.21.1-fabric | `com.atom.chat.ui.QuickPhrasePanelHitZoneTest` |
| 1.21.1-fabric | `net.minecraft.client.gui.screen.AtomChatScreenMessageLookupTest` |
| 1.21.1-fabric | `net.minecraft.client.gui.screen.NativeScreenRedactionTest` |
| 1.21.1-neoforge | `com.atom.chat.AddonPanelScreen` |
| 1.21.1-neoforge | `com.atom.chat.api.card.AtomChatCards` |
| 1.21.1-neoforge | `com.atom.chat.channel.ChannelNetwork` |
| 1.21.1-neoforge | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.GnetumChatLayerMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 1.21.1-neoforge | `com.atom.chat.mixin.NativeFontStorageMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 1.21.1-neoforge | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 1.21.1-neoforge | `com.atom.chat.net.AccountFormClientTransport` |
| 1.21.1-neoforge | `com.atom.chat.net.AccountFormPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.AvatarPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.CardCompanionClient` |
| 1.21.1-neoforge | `com.atom.chat.net.CardCompanionServer` |
| 1.21.1-neoforge | `com.atom.chat.net.CardPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.ConfigScreenServer` |
| 1.21.1-neoforge | `com.atom.chat.net.MediaPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.MentionAllPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.NeoForgeWireIo` |
| 1.21.1-neoforge | `com.atom.chat.net.PackNetClient` |
| 1.21.1-neoforge | `com.atom.chat.net.PackNetServer` |
| 1.21.1-neoforge | `com.atom.chat.net.PokePayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.ProfileCompanionClient` |
| 1.21.1-neoforge | `com.atom.chat.net.ProfileCompanionServer` |
| 1.21.1-neoforge | `com.atom.chat.net.ProfilePayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.ReactionBroadcastMessage` |
| 1.21.1-neoforge | `com.atom.chat.net.ReactionCompanionClient` |
| 1.21.1-neoforge | `com.atom.chat.net.ReactionCompanionServer` |
| 1.21.1-neoforge | `com.atom.chat.net.ReactionPacketIdentity` |
| 1.21.1-neoforge | `com.atom.chat.net.ReactionPayloads` |
| 1.21.1-neoforge | `com.atom.chat.net.TestCompanionClient` |
| 1.21.1-neoforge | `com.atom.chat.net.TestCompanionServer` |
| 1.21.1-neoforge | `com.atom.chat.net.TestPayloads` |
| 1.21.1-neoforge | `com.atom.chat.screen.CompletionVersionPolicy` |
| 1.21.1-neoforge | `com.atom.chat.net.AvatarCompanionServerTest` |
| 1.21.1-neoforge | `com.atom.chat.render.NativeFontProviderTest` |
| 1.21.1-neoforge | `com.atom.chat.screen.AtomChatScreenMessageLookupTest` |
| 1.21.1-neoforge | `com.atom.chat.screen.NativeScreenRedactionTest` |
| 1.21.11-fabric | `com.atom.chat.api.card.AtomChatCards` |
| 1.21.11-fabric | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 1.21.11-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.AvatarPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.CardCompanionServer` |
| 1.21.11-fabric | `com.atom.chat.net.CardPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 1.21.11-fabric | `com.atom.chat.net.FabricWireIo` |
| 1.21.11-fabric | `com.atom.chat.net.MediaPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.MinecraftComponentJson` |
| 1.21.11-fabric | `com.atom.chat.net.PackNetServer` |
| 1.21.11-fabric | `com.atom.chat.net.PokePayloads` |
| 1.21.11-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 1.21.11-fabric | `com.atom.chat.net.ProfilePayloads` |
| 1.21.11-fabric | `com.atom.chat.net.QueuedChatAction` |
| 1.21.11-fabric | `com.atom.chat.net.ReactionBroadcastMessage` |
| 1.21.11-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 1.21.11-fabric | `com.atom.chat.net.ReactionPacketIdentity` |
| 1.21.11-fabric | `com.atom.chat.net.ReactionPayloads` |
| 1.21.11-fabric | `com.atom.chat.net.TestPayloads` |
| 1.21.11-fabric | `com.atom.chat.platform.FabricPlatform` |
| 1.21.11-fabric | `com.atom.chat.AddonPanelScreen` |
| 1.21.11-fabric | `com.atom.chat.channel.ChannelNetwork` |
| 1.21.11-fabric | `com.atom.chat.compat.FabricAtomLibVersion` |
| 1.21.11-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 1.21.11-fabric | `com.atom.chat.mixin.GameRendererChatPass` |
| 1.21.11-fabric | `com.atom.chat.mixin.GuiDrawAccess` |
| 1.21.11-fabric | `com.atom.chat.mixin.HotbarBlurClipMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.HotbarBlurSpriteMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.NativeChatLayerPass` |
| 1.21.11-fabric | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 1.21.11-fabric | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 1.21.11-fabric | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 1.21.11-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 1.21.11-fabric | `com.atom.chat.net.CardCompanionClient` |
| 1.21.11-fabric | `com.atom.chat.net.MentionAllClient` |
| 1.21.11-fabric | `com.atom.chat.net.PackNetClient` |
| 1.21.11-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 1.21.11-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 1.21.11-fabric | `com.atom.chat.net.TestCompanionClient` |
| 1.21.11-fabric | `com.atom.chat.net.TestCompanionServer` |
| 1.21.11-fabric | `com.atom.chat.platform.ComponentJson` |
| 1.21.11-fabric | `com.atom.chat.platform.VanillaClickValue` |
| 1.21.11-fabric | `com.atom.chat.render.BlurGlState` |
| 1.21.11-fabric | `com.atom.chat.render.FrameTail` |
| 1.21.11-fabric | `com.atom.chat.render.GuiBlurProgram` |
| 1.21.11-fabric | `com.atom.chat.render.GuiPose` |
| 1.21.11-fabric | `com.atom.chat.render.HotbarBlurClip` |
| 1.21.11-fabric | `com.atom.chat.screen.CompletionVersionPolicy` |
| 1.21.11-fabric | `com.atom.chat.chat.SenderAvatarPresentationTest` |
| 1.21.11-fabric | `com.atom.chat.net.SignedShareTest` |
| 26.1.2-fabric | `com.atom.chat.AddonPanelScreen` |
| 26.1.2-fabric | `com.atom.chat.api.card.AtomChatCards` |
| 26.1.2-fabric | `com.atom.chat.channel.ChannelNetwork` |
| 26.1.2-fabric | `com.atom.chat.compat.FabricAtomLibVersion` |
| 26.1.2-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 26.1.2-fabric | `com.atom.chat.mixin.GameRendererChatPass` |
| 26.1.2-fabric | `com.atom.chat.mixin.GuiDrawAccess` |
| 26.1.2-fabric | `com.atom.chat.mixin.HotbarBlurClipMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.HotbarBlurSpriteMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.NativeChatLayerPass` |
| 26.1.2-fabric | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 26.1.2-fabric | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 26.1.2-fabric | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 26.1.2-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 26.1.2-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.AvatarPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.CardCompanionClient` |
| 26.1.2-fabric | `com.atom.chat.net.CardCompanionServer` |
| 26.1.2-fabric | `com.atom.chat.net.CardPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 26.1.2-fabric | `com.atom.chat.net.FabricWireIo` |
| 26.1.2-fabric | `com.atom.chat.net.MediaPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.MentionAllClient` |
| 26.1.2-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.MinecraftComponentJson` |
| 26.1.2-fabric | `com.atom.chat.net.PackNetClient` |
| 26.1.2-fabric | `com.atom.chat.net.PackNetServer` |
| 26.1.2-fabric | `com.atom.chat.net.PokePayloads` |
| 26.1.2-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 26.1.2-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 26.1.2-fabric | `com.atom.chat.net.ProfilePayloads` |
| 26.1.2-fabric | `com.atom.chat.net.QueuedChatAction` |
| 26.1.2-fabric | `com.atom.chat.net.ReactionBroadcastMessage` |
| 26.1.2-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 26.1.2-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 26.1.2-fabric | `com.atom.chat.net.ReactionPacketIdentity` |
| 26.1.2-fabric | `com.atom.chat.net.ReactionPayloads` |
| 26.1.2-fabric | `com.atom.chat.net.TestCompanionClient` |
| 26.1.2-fabric | `com.atom.chat.net.TestCompanionServer` |
| 26.1.2-fabric | `com.atom.chat.net.TestPayloads` |
| 26.1.2-fabric | `com.atom.chat.platform.ComponentJson` |
| 26.1.2-fabric | `com.atom.chat.platform.FabricPlatform` |
| 26.1.2-fabric | `com.atom.chat.platform.VanillaClickValue` |
| 26.1.2-fabric | `com.atom.chat.render.BlurGlState` |
| 26.1.2-fabric | `com.atom.chat.render.FrameTail` |
| 26.1.2-fabric | `com.atom.chat.render.GuiBlurProgram` |
| 26.1.2-fabric | `com.atom.chat.render.GuiPose` |
| 26.1.2-fabric | `com.atom.chat.render.HotbarBlurClip` |
| 26.1.2-fabric | `com.atom.chat.screen.CompletionVersionPolicy` |
| 26.1.2-fabric | `com.atom.chat.chat.SenderAvatarPresentationTest` |
| 26.1.2-fabric | `com.atom.chat.net.SignedShareTest` |
| 26.2-fabric | `com.atom.chat.AddonPanelScreen` |
| 26.2-fabric | `com.atom.chat.api.card.AtomChatCards` |
| 26.2-fabric | `com.atom.chat.channel.ChannelNetwork` |
| 26.2-fabric | `com.atom.chat.compat.FabricAtomLibVersion` |
| 26.2-fabric | `com.atom.chat.diagnostics.GraphicsDeviceSummary` |
| 26.2-fabric | `com.atom.chat.mixin.AccountEncryptionAccessor` |
| 26.2-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 26.2-fabric | `com.atom.chat.mixin.GameRendererChatPass` |
| 26.2-fabric | `com.atom.chat.mixin.GuiChatScreenMixin` |
| 26.2-fabric | `com.atom.chat.mixin.GuiDrawAccess` |
| 26.2-fabric | `com.atom.chat.mixin.HotbarBlurClipMixin` |
| 26.2-fabric | `com.atom.chat.mixin.HotbarBlurSpriteMixin` |
| 26.2-fabric | `com.atom.chat.mixin.NativeChatLayerPass` |
| 26.2-fabric | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 26.2-fabric | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 26.2-fabric | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 26.2-fabric | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 26.2-fabric | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 26.2-fabric | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 26.2-fabric | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 26.2-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 26.2-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 26.2-fabric | `com.atom.chat.net.AvatarPayloads` |
| 26.2-fabric | `com.atom.chat.net.CardCompanionClient` |
| 26.2-fabric | `com.atom.chat.net.CardCompanionServer` |
| 26.2-fabric | `com.atom.chat.net.CardPayloads` |
| 26.2-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 26.2-fabric | `com.atom.chat.net.FabricWireIo` |
| 26.2-fabric | `com.atom.chat.net.MediaPayloads` |
| 26.2-fabric | `com.atom.chat.net.MentionAllClient` |
| 26.2-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 26.2-fabric | `com.atom.chat.net.MinecraftComponentJson` |
| 26.2-fabric | `com.atom.chat.net.PackNetClient` |
| 26.2-fabric | `com.atom.chat.net.PackNetServer` |
| 26.2-fabric | `com.atom.chat.net.PokePayloads` |
| 26.2-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 26.2-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 26.2-fabric | `com.atom.chat.net.ProfilePayloads` |
| 26.2-fabric | `com.atom.chat.net.QueuedChatAction` |
| 26.2-fabric | `com.atom.chat.net.ReactionBroadcastMessage` |
| 26.2-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 26.2-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 26.2-fabric | `com.atom.chat.net.ReactionPacketIdentity` |
| 26.2-fabric | `com.atom.chat.net.ReactionPayloads` |
| 26.2-fabric | `com.atom.chat.net.TestCompanionClient` |
| 26.2-fabric | `com.atom.chat.net.TestCompanionServer` |
| 26.2-fabric | `com.atom.chat.net.TestPayloads` |
| 26.2-fabric | `com.atom.chat.platform.ComponentJson` |
| 26.2-fabric | `com.atom.chat.platform.FabricPlatform` |
| 26.2-fabric | `com.atom.chat.platform.VanillaClickValue` |
| 26.2-fabric | `com.atom.chat.render.BlurGlState` |
| 26.2-fabric | `com.atom.chat.render.FrameTail` |
| 26.2-fabric | `com.atom.chat.render.GuiBlurProgram` |
| 26.2-fabric | `com.atom.chat.render.GuiPose` |
| 26.2-fabric | `com.atom.chat.render.HotbarBlurClip` |
| 26.2-fabric | `com.atom.chat.render.VulkanPanelBlur` |
| 26.2-fabric | `com.atom.chat.screen.CompletionVersionPolicy` |
| 26.2-fabric | `com.atom.chat.chat.SenderAvatarPresentationTest` |
| 26.2-fabric | `com.atom.chat.compat.IMBlockerCompatTest` |
| 26.2-fabric | `com.atom.chat.net.SignedShareTest` |
| 26.2-fabric | `com.atom.chat.render.ChatHudRetainedStampTest` |
| 26.3-fabric | `com.atom.chat.AddonPanelScreen` |
| 26.3-fabric | `com.atom.chat.api.card.AtomChatCards` |
| 26.3-fabric | `com.atom.chat.channel.ChannelNetwork` |
| 26.3-fabric | `com.atom.chat.compat.FabricAtomLibVersion` |
| 26.3-fabric | `com.atom.chat.diagnostics.GraphicsDeviceSummary` |
| 26.3-fabric | `com.atom.chat.mixin.AccountEncryptionAccessor` |
| 26.3-fabric | `com.atom.chat.mixin.AtomChatMixinPlugin` |
| 26.3-fabric | `com.atom.chat.mixin.GameRendererChatPass` |
| 26.3-fabric | `com.atom.chat.mixin.GuiChatScreenMixin` |
| 26.3-fabric | `com.atom.chat.mixin.GuiDrawAccess` |
| 26.3-fabric | `com.atom.chat.mixin.HotbarBlurClipMixin` |
| 26.3-fabric | `com.atom.chat.mixin.HotbarBlurSpriteMixin` |
| 26.3-fabric | `com.atom.chat.mixin.NativeChatLayerPass` |
| 26.3-fabric | `com.atom.chat.mixin.NativeFontManagerMixin` |
| 26.3-fabric | `com.atom.chat.mixin.NativeFontPreparationAccess` |
| 26.3-fabric | `com.atom.chat.mixin.ReactionClientPacketMixin` |
| 26.3-fabric | `com.atom.chat.mixin.ReactionPrivateMessageMixin` |
| 26.3-fabric | `com.atom.chat.mixin.ReactionServerSendMixin` |
| 26.3-fabric | `com.atom.chat.mixin.ReactionSystemBroadcastMixin` |
| 26.3-fabric | `com.atom.chat.mixin.ShareChatIntakeMixin` |
| 26.3-fabric | `com.atom.chat.net.AccountFormClientTransport` |
| 26.3-fabric | `com.atom.chat.net.AccountFormPayloads` |
| 26.3-fabric | `com.atom.chat.net.AvatarPayloads` |
| 26.3-fabric | `com.atom.chat.net.CardCompanionClient` |
| 26.3-fabric | `com.atom.chat.net.CardCompanionServer` |
| 26.3-fabric | `com.atom.chat.net.CardPayloads` |
| 26.3-fabric | `com.atom.chat.net.ConfigScreenServer` |
| 26.3-fabric | `com.atom.chat.net.FabricWireIo` |
| 26.3-fabric | `com.atom.chat.net.MediaPayloads` |
| 26.3-fabric | `com.atom.chat.net.MentionAllClient` |
| 26.3-fabric | `com.atom.chat.net.MentionAllPayloads` |
| 26.3-fabric | `com.atom.chat.net.MinecraftComponentJson` |
| 26.3-fabric | `com.atom.chat.net.PackNetClient` |
| 26.3-fabric | `com.atom.chat.net.PackNetServer` |
| 26.3-fabric | `com.atom.chat.net.PokePayloads` |
| 26.3-fabric | `com.atom.chat.net.ProfileCompanionClient` |
| 26.3-fabric | `com.atom.chat.net.ProfileCompanionServer` |
| 26.3-fabric | `com.atom.chat.net.ProfilePayloads` |
| 26.3-fabric | `com.atom.chat.net.QueuedChatAction` |
| 26.3-fabric | `com.atom.chat.net.ReactionBroadcastMessage` |
| 26.3-fabric | `com.atom.chat.net.ReactionCompanionClient` |
| 26.3-fabric | `com.atom.chat.net.ReactionCompanionServer` |
| 26.3-fabric | `com.atom.chat.net.ReactionPacketIdentity` |
| 26.3-fabric | `com.atom.chat.net.ReactionPayloads` |
| 26.3-fabric | `com.atom.chat.net.TestCompanionClient` |
| 26.3-fabric | `com.atom.chat.net.TestCompanionServer` |
| 26.3-fabric | `com.atom.chat.net.TestPayloads` |
| 26.3-fabric | `com.atom.chat.platform.ComponentJson` |
| 26.3-fabric | `com.atom.chat.platform.FabricPlatform` |
| 26.3-fabric | `com.atom.chat.platform.VanillaClickValue` |
| 26.3-fabric | `com.atom.chat.render.BlurGlState` |
| 26.3-fabric | `com.atom.chat.render.FrameTail` |
| 26.3-fabric | `com.atom.chat.render.GuiBlurProgram` |
| 26.3-fabric | `com.atom.chat.render.GuiPose` |
| 26.3-fabric | `com.atom.chat.render.HotbarBlurClip` |
| 26.3-fabric | `com.atom.chat.render.VulkanPanelBlur` |
| 26.3-fabric | `com.atom.chat.screen.CompletionVersionPolicy` |
| 26.3-fabric | `com.atom.chat.util.SdlFileDialog` |
| 26.3-fabric | `net.minecraft.client.gui.screen.ComposerIme` |
| 26.3-fabric | `net.minecraft.client.gui.screen.SdlScreenInput` |
| 26.3-fabric | `com.atom.chat.chat.SenderAvatarPresentationTest` |
| 26.3-fabric | `com.atom.chat.net.SignedShareTest` |
| 26.3-fabric | `net.minecraft.client.gui.screen.SdlScreenInputTest` |
