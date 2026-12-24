package com.atom.chat.mixin;

import com.atom.chat.AtomChat;
import com.atom.chat.api.card.ShareCard;
import com.atom.chat.chat.BlockList;
import com.atom.chat.chat.ChatClassifier;
import com.atom.chat.chat.IdentityEvidence;
import com.atom.chat.chat.ServerTemplateRecognition;
import com.atom.chat.chat.WhisperTextParser;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.chat.ComponentIdentity.Inspection;
import com.atom.chat.chat.EasyBotParser;
import com.atom.chat.chat.MentionDetector;
import com.atom.chat.chat.MentionObserver;
import com.atom.chat.chat.MessageCapture;
import com.atom.chat.chat.OwnIdentity;
import com.atom.chat.chat.OwnNameMatcher;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.chat.PrivateChatParser;
import com.atom.chat.chat.PrivateEchoTracker;
import com.atom.chat.chat.PublicEchoTracker;
import com.atom.chat.chat.QuoteParser;
import com.atom.chat.chat.PrivateChatStore;
import com.atom.chat.chat.SeenPlayers;
import com.atom.chat.chat.SenderMeta;
import com.atom.chat.chat.SystemChatDelivery;
import com.atom.chat.chat.TeleportCommands;
import com.atom.chat.chat.TellClickDetector;
import com.atom.chat.chat.WhisperTextParser;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.net.ConvertedSharePairing.Share;
import com.atom.chat.notification.NotificationController;
import com.atom.chat.notification.NotificationHudOverlay;
import com.atom.chat.render.ChatHudHistory;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.render.ChatHudRenderer.Viewport;
import com.atom.chat.render.ItemIconRenderer;
import com.atom.chat.text.ChatTextRewriter;
import com.atom.chat.text.RichText;
import com.atom.chat.ui.Animations;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ChatComponent.DisplayMode;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.ChatVisiblity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.atom.chat.chat.NativeMessageMeta;
import com.atom.chat.chat.NativeMessageBridge;
import com.atom.chat.chat.NativeMessageSync;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

@Mixin(value = ChatComponent.class, priority = 500)
public class ChatHudMixin implements NotificationHudOverlay.PanelChatHud {
    @Shadow @Final private List<GuiMessage> allMessages;

    @Unique private ChatHudHistory<GuiMessage, Component, ChatMessage> atomchat$hudHistory;
    @Unique private ChatHudRenderer atomchat$hudRenderer;
    @Unique private java.util.function.Consumer<String> atomchat$deletionListener;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void atomchat$initHud(CallbackInfo info) {
        atomchat$hudHistory = new ChatHudHistory<>();
        atomchat$deletionListener = signature -> {
            atomchat$hudHistory.invalidate(message -> signature.equals(message.nativeMeta().signature()));
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
        };
        NativeMessageSync.listen(atomchat$deletionListener);
    }
    @Unique
    private boolean atomchat$prepareHud() {
        if (!com.atom.chat.render.SkiaSupport.available()) return false;
        if (atomchat$hudRenderer == null) atomchat$hudRenderer = new ChatHudRenderer();
        return true;
    }

    @Unique private static final Function<GuiMessage, ChatMessage> atomchat$hudFallback =
            row -> atomchat$systemPresentation(row.content()).withNativeMeta(NativeMessageBridge.capture(row.signature(),row.tag()));

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V", at = @At("HEAD"), cancellable = true)
    private void atomchat$renderChatHud(GuiGraphicsExtractor context, net.minecraft.client.gui.Font font, int currentTick, int mouseX, int mouseY, DisplayMode displayMode, boolean showQueue, CallbackInfo ci) {
        if (!atomchat$prepareHud()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof com.atom.chat.notification.NotificationHudEditorScreen) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            ci.cancel();
            return;
        }
        if (client.gui.screen() instanceof AtomChatScreen) {
            // The HUD overlay paints the panel transition behind Screen.render.
            ci.cancel();
            return;
        }
        AtomChatConfig config = AtomChatConfig.get();
        // The real vanilla chat screen retains its interactive history and hit testing.
        if (displayMode != DisplayMode.BACKGROUND || client.gui.screen() instanceof ChatScreen || client.gui.hud.isHidden()
                || client.player == null || client.options.chatVisibility().get() == ChatVisiblity.HIDDEN || !config.enabled || !config.chatHudEnabled) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            return;
        }

        long now = System.nanoTime();
        float visibility = NotificationHudOverlay.gameplayChatVisibility(client, now);
        boolean animate = client.gui.screen() == null && visibility >= 1F && Animations.messageEntry();
        if (atomchat$paintGameplayChat(context, client, config, currentTick, visibility, false, animate, now)) {
            ci.cancel();
        }
    }

    @Override
    public ChatHudPlacement.Metrics atomchat$hudMetrics(float width, float height, float scale) {
        var client = Minecraft.getInstance();
        var hud = (ChatComponent) (Object) this;
        boolean offhandOnLeft = client.player != null && !client.player.getOffhandItem().isEmpty() && client.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        return new ChatHudPlacement.Metrics(width, height, scale, (float) hud.getScale(), hud.getWidth(), offhandOnLeft);
    }

    @Override
    public void atomchat$renderPanelHud(GuiGraphicsExtractor context, float visibility, long now) {
        if (!atomchat$prepareHud()) return;
        Minecraft client = Minecraft.getInstance();
        AtomChatConfig config = AtomChatConfig.get();
        if (!config.enabled || !config.chatHudEnabled || client.player == null || client.gui.hud.isHidden() || client.options.chatVisibility().get() == ChatVisiblity.HIDDEN) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            return;
        }
        atomchat$paintGameplayChat(context, client, config, client.gui.hud.getGuiTicks(), visibility, true, false, now);
    }

    @Unique
    private boolean atomchat$paintGameplayChat(GuiGraphicsExtractor context, Minecraft client, AtomChatConfig config,
                                              int currentTick, float visibility, boolean panel, boolean animate, long now) {
        if (!atomchat$hudRenderer.renderAvailable()) return false;
        int limit = config.effectiveChatHudMaxMessages();
        var chatAbilities = client.player.chatAbilities();
        var visibleMessages = chatAbilities.hasAnyRestrictions()
                ? allMessages.stream().filter(chatAbilities.visibleMessagesFilter()).toList()
                : allMessages;
        atomchat$hudRenderer.select(client.level, atomchat$hudHistory, visibleMessages, limit, atomchat$hudFallback,
                panel, config.chatHudTimedExit ? GuiMessage::addedTime : null, currentTick);
        if (limit == 0 || visibility <= 0F) return true;

        var metrics = atomchat$hudMetrics(context.guiWidth(), context.guiHeight(),
                (float) client.getWindow().getGuiScale());
        var viewport = ChatHudRenderer.Viewport.of(com.atom.chat.render.GuiPose.asMatrix4(context.pose()),
                context.guiWidth(), context.guiHeight(), metrics.guiScale(), metrics.chatScale(), metrics.chatWidth(),
                metrics.offhandOnLeft());
        var positionedViewport = viewport == null ? null : viewport.withPlacement(ChatHudPlacement.configured(metrics, config));
        int opacity = (int) (255D * (client.options.chatOpacity().get() * 0.9D + 0.1D));
        var retainedOwner = atomchat$hudRenderer.mayReserveRetainedText(positionedViewport, config, limit, opacity, visibility, animate)
                ? atomchat$hudRenderer : null;
        com.atom.chat.render.FrameTail.enqueueChatHud(context, retainedOwner, () -> atomchat$hudRenderer.render(positionedViewport, client.player.getUUID(), OwnIdentity.bareName(),
                net.minecraft.client.resources.language.I18n.get("atomchat.sender.player"), net.minecraft.client.resources.language.I18n.get("atomchat.hud.image"),
                () -> com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan()
                        || org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER_BINDING)
                            == com.atom.chat.render.PanelBlurRenderer.framebuffer(client.gameRenderer.mainRenderTarget())
                        && !org.lwjgl.opengl.GL11C.glIsEnabled(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST),
                () -> {}, graphics -> ItemIconRenderer.prepare(),
                limit, opacity, visibility, animate, now / 1_000_000L,
                com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan(), com.atom.chat.render.FrameTail.chatInkAccess()));
        return true;
    }

    @Inject(method = "addMessageToQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V", at = @At("RETURN"))
    private void atomchat$bindChatHudPresentation(GuiMessage entry, CallbackInfo ci) {
        atomchat$hudHistory.bind(entry, entry.content(), allMessages);
    }

    @Inject(method = "clearMessages(Z)V", at = @At("HEAD"))
    private void atomchat$clearChatHudPresentation(boolean clearHistory, CallbackInfo ci) {
        atomchat$hudHistory.clear();
        if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
    }

    /** True while the AtomChat panel is the open screen. */
    @Unique
    private static boolean atomchat$panelOwnsInput() {
        return Minecraft.getInstance().gui.screen() instanceof AtomChatScreen;
    }

    /*
     * Hiding the vanilla HUD is not enough for input: ChatScreen still counts
     * this screen as "chat focused" (ChatHud#isChatFocused is a bare
     * `currentScreen instanceof ChatScreen` check) and keeps hit-testing the
     * invisible chat lines that sit underneath the panel. A click in the lower
     * part of the panel therefore reached a hidden line: its ClickEvent could
     * fire (open a link, suggest a tell command) or the click was swallowed to
     * flush unprocessed messages, and a wheel over a non-list part scrolled the
     * hidden history. All three seams are muted while our screen owns the
     * mouse. ChatScreen's other two click steps are untouched on purpose: the
     * chat field IS the AtomChat composer (init() lays the vanilla
     * TextFieldWidget out inside the panel) and the suggestor is AtomChat's own.
     */

    @Inject(method = "captureClickableText", at = @At("HEAD"), cancellable = true)
    private void atomchat$hideNativeChatClicks(net.minecraft.client.gui.ActiveTextCollector collector,
                                                int x, int y, DisplayMode displayMode, CallbackInfo ci) {
        if (atomchat$panelOwnsInput()) ci.cancel();
    }

    @Inject(method = "scrollChat(I)V", at = @At("HEAD"), cancellable = true)
    private void atomchat$muteHiddenChatScroll(int amount, CallbackInfo ci) {
        if (atomchat$panelOwnsInput()) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V"))
    private void atomchat$logAcceptedMessage(ChatComponent hud, GuiMessage original, Operation<Void> log,
                                             @Local LocalRef<GuiMessage> entryRef,
                                             @Local(argsOnly = true) GuiMessageSource source,
                                             @Local(argsOnly = true) GuiMessageTag deliveryIndicator) {
        GuiMessage entry = atomchat$captureMessage(original, source, deliveryIndicator);
        entryRef.set(entry);
        log.call(hud, entry);
    }

    @Unique
    private GuiMessage atomchat$captureMessage(GuiMessage entry, GuiMessageSource source, GuiMessageTag deliveryIndicator) {
        MessageSignature signatureData = entry.signature();
        GuiMessageTag indicator = entry.tag();
        if (!AtomChatConfig.get().enabled) {
            atomchat$hudHistory.stage(null, null);
            return entry;
        }

        if (source == GuiMessageSource.SYSTEM_CLIENT && deliveryIndicator != null
                && deliveryIndicator.text() != null
                && deliveryIndicator.text().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents restored
                && "text.chatpatches.restored".equals(restored.getKey())) return entry;

        Component inserted = entry.content();
        ChatMessage staged = com.atom.chat.card.CardHudBridge.consumeStaged();
        if (staged != null) {
            atomchat$hudHistory.stage(inserted, staged);
            return entry;
        }

        // Store the original message first; the vanilla HUD copy is rewritten
        // below only after capture has already decided what belongs in ChatStore.
        long receipt = AtomChatConfig.get().debug ? com.atom.chat.diagnostics.AtomChatLog.nextReceipt() : 0;
        var accepted = source == GuiMessageSource.SYSTEM_SERVER ? SystemChatDelivery.consume(inserted) : null;
        ChatMessage presentation = atomchat$captureAndStore(accepted == null ? inserted : accepted.semantic(),
                accepted == null ? inserted : accepted.deliveryIdentity(), source,
                NativeMessageBridge.capture(signatureData,indicator), signatureData, receipt);
        if (receipt != 0) {
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("chat.route", "receipt=" + receipt
                    + (presentation == null ? " filtered=true" : " message=" + presentation.getId()
                    + " system=" + presentation.isSystem() + " card=" + presentation.hasCard()));
        }

        Minecraft client = Minecraft.getInstance();
        String ownName = client.player != null ? client.player.getName().getString() : null;
        boolean protectedRedPacket = presentation != null && presentation.hasCard()
                && presentation.getCard().hasPrivateRedPacketPassword();
        Component rewritten = protectedRedPacket ? presentation.getComponent() : ChatTextRewriter.rewritePrivate(inserted, ownName);
        if (rewritten != null) {
            // Keep compacting image codes / quote prefixes inside the rewritten
            // private line (e.g. "<name>[Whisper] [Quote] body").
            Component compacted = ChatTextRewriter.rewrite(rewritten);
            if (compacted != null) {
                rewritten = compacted;
            }
        } else {
            rewritten = ChatTextRewriter.rewrite(inserted);
        }
        // Vanilla has already admitted the row. Replace its display copy without starting
        // a second delivery, so other mods' filters and logging run once.
        if (rewritten != null) {
            entry = new GuiMessage(entry.addedTime(), rewritten, entry.signature(), entry.source(), entry.tag());
        }
        atomchat$hudHistory.stage(entry.content(), presentation);
        return entry;
    }

    @Unique
    private ChatMessage atomchat$captureAndStore(Component message, Component visible, GuiMessageSource source, NativeMessageMeta nativeMeta, MessageSignature signatureData, long receipt) {
        ChatMessage deleted=NativeMessageSync.knownDeleted(nativeMeta.signature());
        if(deleted!=null){if (source == GuiMessageSource.PLAYER) MessageCapture.consume(visible, signatureData);return deleted;}
        Component semantic = com.atom.chat.chat.ComponentIdentity.withoutDecorativeHeads(message);
        String raw = semantic.getString();
        Minecraft client = Minecraft.getInstance();
        // Teleport failure watch: a "unknown command/no permission" reply right
        // after a menu teleport flips the session command (0.1.11 auto mode).
        TeleportCommands.checkFailure(raw);

        boolean configured = false;
        boolean authorOnly = false;
        SenderMeta meta = source == GuiMessageSource.PLAYER ? MessageCapture.consume(visible, signatureData) : null;
        var convertedShare = com.atom.chat.net.CardCompanionClient.takeConvertedShare(visible, receipt);
        if (receipt != 0) {
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("capture", "receipt=" + receipt + " source=" + source + " native=" + (meta != null)
                    + " converted=" + (convertedShare != null)
                    + " shape=" + (semantic.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                    ? translated.getKey() : semantic.getContents().getClass().getSimpleName())
                    + " length=" + raw.length());
            if (com.atom.chat.diagnostics.RawChatCapture.get().active()
                    && !com.atom.chat.card.BuiltInCardAdapter.isLegacyCredentialAnnouncement(message, raw)) {
                com.atom.chat.diagnostics.AtomChatLog.diagnostic("chat.raw",
                        "receipt=" + receipt + " line=" + message.getString().replace("\r", "\\r").replace("\n", "\\n"));
            }
        }
        if (convertedShare != null) {
            return atomchat$storeConvertedShare(message, nativeMeta, client, convertedShare);
        }
        if (meta == null) {
            var entityLine = com.atom.chat.chat.ComponentIdentity.entityAuthor(semantic);
            if (entityLine != null) {
                var label = entityLine.speaker().label();
                var row = new ChatMessage(message, false, false, null, null, null, label, "", entityLine.body(),
                        RichText.literal(label), ChatPipeline.preserveRichBody(message, entityLine.body()))
                        .retainPresentation(true).withNativeMeta(nativeMeta).withEntitySpeaker(entityLine.speaker());
                atomchat$addPublic(row, entityLine.body(), true, false, false, null);
                return row;
            }
            meta = ChatPipeline.structuredPlayerLine(semantic);
        }
        // Machine-to-machine chat protocols must never be claimed as player chat
        // or suppressed as an own echo. e33chat routes them to the system channel
        // ("宁可不杀不可错杀"): when in doubt, let the line through.
        if (ChatClassifier.isXaeroWaypointData(raw)
                || (meta != null && meta.contentText() != null
                && ChatClassifier.isXaeroWaypointData(meta.contentText()))) {
            if (meta != null && !meta.system()) {
                if (sourceBlocked(client, meta)) return null;
                return addSystemMessage(message, nativeMeta, meta.senderName());
            }
            return addSystemMessage(message,nativeMeta);
        }
        if (meta != null && meta.system()) { return addSystemMessage(message,nativeMeta); }
        if (meta != null && meta.evidence() == IdentityEvidence.TRANSLATION
                && !meta.whisper() && meta.senderUuid() == null
                && meta.senderComponent() != null && meta.contentComponent() != null) {
            meta = ServerTemplateRecognition.unknown(meta.senderComponent(), meta.contentComponent());
        }
        if (meta != null && meta.whisper()) {
            return atomchat$routePrivate(message, meta, client, nativeMeta);
        }
        if (meta == null) {
            meta = PrivateChatParser.tryParse(semantic);
            if (meta != null) {
                if (meta.system()) { return addSystemMessage(message,nativeMeta); }
                return atomchat$routePrivate(message, meta, client, nativeMeta);
            }
            if (meta == null) {
                String ownName = client.player == null ? null : client.player.getName().getString();
                if (ChatClassifier.classifyByKey(semantic) == ChatClassifier.Route.SYSTEM) {
                    return addSystemMessage(message,nativeMeta);
                }
                var inspected = com.atom.chat.chat.ComponentIdentity.inspect(semantic);
                if (inspected.conflict()) { return addSystemMessage(message,nativeMeta); }
                meta = ServerTemplateRecognition.parseConfigured(semantic, inspected);
                if (meta != null && meta.system()) { return addSystemMessage(message,nativeMeta); }
                configured = meta != null;
                if (meta == null) {
                    meta = inspected.meta();
                    authorOnly = inspected.authorOnly();
                }
                if (meta == null) {
                    var learned = ChatPipeline.learnedPlayerLine(semantic);
                    if (learned != null && !learned.whisper()) {
                        meta = ServerTemplateRecognition.unknown(learned.senderComponent(), learned.contentComponent());
                    }
                }
                if (meta == null && ChatPipeline.hasUnmappedTranslation(semantic)) { return addSystemMessage(message,nativeMeta); }
                if (!configured && (meta == null || authorOnly || !meta.evidence().confirmsIdentity())) {
                    // A click, a learned layout or an author-only span still leaves the channel unresolved.
                    boolean thirdParty = authorOnly ? WhisperTextParser.isExplicitPrivateEnvelope(raw)
                            : WhisperTextParser.isThirdPartyEnvelope(raw, ownName);
                    if (thirdParty) return addSystemMessage(message, nativeMeta);
                    if (!authorOnly) {
                        SenderMeta whisper = atomchat$parseTextWhisper(semantic, client, meta);
                        if (whisper != null) return atomchat$storeTextWhisper(message, whisper, client, nativeMeta);
                    }
                }
                if (meta == null) meta = TellClickDetector.detectByTellClick(semantic, raw);
                if (meta == null) meta = ChatPipeline.tryParsePlayerLine(raw);
                if (meta == null) meta = EasyBotParser.tryParse(raw);
                if (meta == null) { atomchat$logParseMiss(receipt); return addSystemMessage(message,nativeMeta); }
            }
        }

        if (meta.whisper()) { return atomchat$routePrivate(message, meta, client, configured, nativeMeta); }
        String content = ChatPipeline.extractContent(raw, meta);
        boolean own = isOwn(meta, raw, client);
        if (meta.evidence().confirmsIdentity() && meta.senderUuid() != null) {
            String confirmedLabel = meta.evidence() == com.atom.chat.chat.IdentityEvidence.NATIVE ? meta.senderName()
                    : meta.senderComponent() != null ? meta.senderComponent().getString() : meta.senderName();
            SeenPlayers.remember(meta.senderUuid(), meta.profileName(), confirmedLabel);
            if (confirmedLabel != null && meta.contentComponent() != null)
                com.atom.chat.chat.LearnedChatFormats.observe(raw, confirmedLabel, meta.contentComponent().getString());
        }
        boolean unknown = meta.evidence() == IdentityEvidence.UNKNOWN_TEMPLATE;
        if (sourceBlocked(client, meta)) return null;

        String displayName = meta.senderComponent() != null ? meta.senderComponent().getString() : ChatPipeline.decoratedDisplayName(raw, meta);
        if (displayName == null) {
            displayName = meta.senderName();
        }
        RichText senderRich;
        RichText contentRich;
        if (meta.senderComponent() == null && meta.contentComponent() == null) {
            var sliced = ChatPipeline.sliceRichText(semantic, meta);
            if (sliced.isPresent()) {
                senderRich = sliced.get().sender();
                contentRich = sliced.get().content().linkifyUrls();
            } else {
                senderRich = RichText.literal(displayName != null ? displayName : "");
                contentRich = ChatPipeline.preserveRichBody(message, content);
            }
        } else {
            senderRich = meta.senderComponent() != null
                    ? RichText.of(meta.senderComponent())
                    : RichText.empty();
            contentRich = meta.contentComponent() != null
                    ? RichText.of(meta.contentComponent()).linkifyUrls()
                    : RichText.literal(content);
        }
        QuoteParser.Quote quote = atomchat$quoteOf(content);
        String body = quote != null ? quote.body() : content;
        if (quote != null) {
            contentRich = ChatPipeline.quoteBodyRich(contentRich, body);
        }
        senderRich = ChatPipeline.senderPresentation(senderRich);
        ChatMessage presentation = new ChatMessage(message, own, meta.system(),
                quote != null ? quote.quoteName() : null,
                quote != null ? quote.quoteText() : null,
                meta.senderUuid(), displayName, unknown ? "" : meta.profileName(), body,
                senderRich, contentRich).retainPresentation(configured || unknown).withNativeMeta(nativeMeta);
        var pairedCard = meta.evidence() == IdentityEvidence.NATIVE
                ? com.atom.chat.net.CardCompanionClient.takeNativeShare(meta.senderUuid(), meta.originalContent(), content, receipt) : null;
        presentation = pairedCard == null ? atomchat$attachCard(presentation, message, displayName, meta.system())
                : presentation.withCard(pairedCard);
        return atomchat$addPublic(presentation, body, meta.system() || unknown,
                meta.evidence().confirmsIdentity(), meta.publicEchoEligible(), meta.originalContent());
    }

    /**
     * Public-channel entry + @-mention bookkeeping (0.1.11): the mention check
     * uses the final body text and fires the observer seam; unread counters
     * live in ChatStore. System capsules never count as mentions.
     */
    @Unique
    private static ChatMessage atomchat$storeConvertedShare(Component message, NativeMessageMeta nativeMeta,
            Minecraft client, com.atom.chat.net.ConvertedSharePairing.Share share) {
        var social = client.getPlayerSocialManager();
        if (social.isBlocked(share.author()) || social.isHidden(share.author())
                || AtomChatConfig.get().hideBlockedMessages && BlockList.isBlocked(share.name())) return null;
        boolean own = client.player != null && share.author().equals(client.player.getUUID());
        var row = new ChatMessage(message, own, false, null, null, share.author(), share.name(), share.name(),
                share.body(), RichText.literal(share.name()), RichText.literal(share.body()))
                .withNativeMeta(nativeMeta).withCard(share.card());
        atomchat$addPublic(row, share.body(), false, true, true, share.body());
        return row;
    }

    @Unique
    private static ChatMessage atomchat$addPublic(ChatMessage message, String body, boolean system, boolean provenSender, boolean echoEligible, String originalBody) {
        if (message.isOwn() && provenSender) OwnIdentity.cache(ChatPipeline.senderPresentation(message.getSenderRich()));
        if (echoEligible) {
            var result = com.atom.chat.chat.OutgoingMessages.publicEcho(message, provenSender, originalBody);
            if (result == com.atom.chat.chat.OutgoingMessages.PublicResult.REPLAY) return null;
            if (result == com.atom.chat.chat.OutgoingMessages.PublicResult.CONFIRMED) return message;
        }
        boolean merged = ChatStore.get().add(message);
        if (system || merged || message.isOwn()) {
            return message;
        }
        Minecraft client = Minecraft.getInstance();
        String own = client.player != null ? client.player.getName().getString() : null;
        if (own != null && MentionDetector.isMentioned(body, own,
                AtomChatConfig.get().mentionRequireAt, null)) {
            ChatStore.noteMention();
            MentionObserver.fire(message);
            NotificationController.onMention(message);
            // A line that both @mentions and quotes us notifies once.
            return message;
        }
        if (own != null && quoteTargetsLocalPlayer(message, own)) {
            NotificationController.onQuote(message);
        }
        return message;
    }

    /** Whether a quote pill names the local player (someone replied to us). */
    @Unique
    private static boolean quoteTargetsLocalPlayer(ChatMessage message, String ownName) {
        String quote = message.getQuoteName();
        if (quote == null || ownName == null) {
            return false;
        }
        String cleaned = quote.startsWith("@") ? quote.substring(1) : quote;
        cleaned = cleaned.replaceAll("§.", "").trim();
        if (cleaned.equalsIgnoreCase(ownName)) {
            return true;
        }
        // Decorated labels ([VIP] Steve) and profile-vs-display-name differences:
        // accept the local name as a trailing token, not as a substring of a
        // longer name (NotSteve must not match).
        String lower = cleaned.toLowerCase(java.util.Locale.ROOT);
        String needle = ownName.toLowerCase(java.util.Locale.ROOT);
        int idx = lower.lastIndexOf(needle);
        if (idx >= 0 && (idx == 0 || !isNameCharacter(cleaned.charAt(idx - 1)))) {
            return true;
        }
        PlayerInfo entry = ChatClassifier.resolveOnlinePlayer(cleaned);
        return entry != null && ownName.equalsIgnoreCase(entry.getProfile().name());
    }

    @Unique
    private static boolean isNameCharacter(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /**
     * Whether a text-parsed line belongs to the local player: UUID when the
     * resolver found one, otherwise the bare profile name (the parse stores
     * the real name, never the decorated label).
     */
    @Unique
    private static boolean atomchat$isOwnIdentity(SenderMeta parsed, Minecraft client) {
        if (client.player == null) {
            return false;
        }
        if (parsed.senderUuid() != null && parsed.senderUuid().equals(client.player.getUUID())) {
            return true;
        }
        // Wire names are decorated (team prefix/suffix, tab display name), so the
        // bare profile name is not the right thing to compare against.
        java.util.List<String> own = OwnIdentity.wireNameCandidates();
        return OwnNameMatcher.matches(parsed.profileName(), own)
                || OwnNameMatcher.matches(parsed.senderName(), own);
    }

    /**
     * True when the line names a different online player. That makes it their
     * message rather than our relayed echo, however well the text matches
     * something we just sent (e33chat's EchoSuppressor guard).
     */
    @Unique
    private static boolean atomchat$otherPlayerNamed(String raw, Minecraft client) {
        if (raw == null || client == null || client.player == null || client.player.connection == null) {
            return false;
        }
        java.util.List<String> own = OwnIdentity.wireNameCandidates();
        String bare = client.player.getName().getString();
        for (PlayerInfo info : client.player.connection.getOnlinePlayers()) {
            if (info.getProfile().id().equals(client.player.getUUID())) {
                continue;
            }
            for (String cand : ChatClassifier.nameCandidates(info)) {
                if (cand == null || cand.isBlank()) {
                    continue;
                }
                if (cand.equals(bare) || OwnNameMatcher.matches(cand, own)) {
                    continue;
                }
                if (raw.contains(cand)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Unique
    private static SenderMeta atomchat$parseTextWhisper(Component message, Minecraft client, SenderMeta identity) {
        String ownName = client.player == null ? null : client.player.getName().getString();
        return com.atom.chat.chat.PrivateMessageRecognition.parse(message,
                client.player == null ? null : client.player.getUUID(), ownName,
                ChatPipeline.onlineNameCandidates(), identity);
    }

    @Unique
    private static ChatMessage atomchat$storeTextWhisper(Component message, SenderMeta parsed, Minecraft client, NativeMessageMeta nativeMeta) {
        return parsed.system() ? addSystemMessage(message,nativeMeta) : atomchat$routePrivate(message, parsed, client, nativeMeta);
    }

    /**
     * G4 (e33chat parity) miss diagnostics: when the whole claim chain fails
     * and templates are configured, log the raw line so real-server formats
     * that slip through can be fixed from the log alone. Gated behind the
     * debug flag to keep public-chat log volume at zero.
     */
    @Unique
    private static void atomchat$logParseMiss(long receipt) {
        if (receipt == 0) return;
        var cfg = AtomChatConfig.get();
        boolean hasTemplates = !cfg.chatTemplates.isEmpty() || !cfg.whisperTemplates.isEmpty() || !cfg.outgoingWhisperTemplates.isEmpty();
        com.atom.chat.diagnostics.AtomChatLog.diagnostic("capture",
                "receipt=" + receipt + " parse_miss templates=" + hasTemplates);
    }

    @Unique
    private static QuoteParser.Quote atomchat$quoteOf(String content) {
        return content == null ? null : QuoteParser.parse(content);
    }

    @Unique
    private static ChatMessage atomchat$routePrivate(Component message, SenderMeta meta, Minecraft client, NativeMessageMeta nativeMeta) {
        return atomchat$routePrivate(message, meta, client, false, nativeMeta);
    }

    @Unique
    private static ChatMessage atomchat$routePrivate(Component message, SenderMeta meta, Minecraft client, boolean configured, NativeMessageMeta nativeMeta) {
        // Suppressed outgoing echo sentinel: the local bubble already exists.
        if (meta.system()) {
            return null;
        }
        String partnerName = meta.whisperPartner();
        if (partnerName == null || meta.senderUuid() == null) {
            Component marked = Component.translatable("atomchat.chat.recipient_unknown").append(Component.literal(" · "))
                    .append(message);
            ChatMessage unresolved = new ChatMessage(message, false, true, null, null,
                    null, null, null, message.getString(), RichText.empty(), RichText.of(marked).linkifyUrls())
                    .retainPresentation(true).withNativeMeta(nativeMeta);
            ChatStore.get().add(unresolved);
            return unresolved;
        }
        boolean own = meta.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING
                || meta.whisperDirection() == SenderMeta.WhisperDirection.UNKNOWN
                    && isOwn(meta, message.getString(), client);
        UUID partnerUuid = own ? meta.whisperPartnerUuid() : meta.senderUuid();
        if (own && partnerUuid == null) partnerUuid = ChatClassifier.resolveAccountUuid(partnerName);
        PlayerRef partner = PlayerRef.of(partnerUuid, partnerName);

        String content = meta.contentText() != null
                ? meta.contentText()
                : ChatPipeline.extractContent(message.getString(), meta);
        String displayName = meta.profileName() != null ? meta.profileName() : meta.senderName();
        if (displayName == null) {
            displayName = partnerName;
        }
        QuoteParser.Quote quote = atomchat$quoteOf(content);
        String body = quote != null ? quote.body() : content;
        RichText senderRich = meta.senderComponent() != null
                ? ChatPipeline.senderPresentation(RichText.of(meta.senderComponent()))
                : RichText.literal(displayName);
        RichText contentRich;
        if (quote != null) {
            RichText richSource = meta.contentComponent() != null
                    ? RichText.of(meta.contentComponent())
                    : RichText.of(message);
            contentRich = ChatPipeline.quoteBodyRich(richSource, body);
        } else if (meta.contentComponent() != null) {
            contentRich = RichText.of(meta.contentComponent()).linkifyUrls();
        } else {
            contentRich = ChatPipeline.preserveRichBody(message, body != null ? body : message.getString());
        }
        ChatMessage privateMessage = new ChatMessage(message, own, false,
                quote != null ? quote.quoteName() : null,
                quote != null ? quote.quoteText() : null,
                meta.senderUuid(), displayName, meta.profileName(), body, senderRich, contentRich).retainPresentation(configured).withNativeMeta(nativeMeta);
        if (own) {
            if (!com.atom.chat.chat.OutgoingMessages.reconcile(privateMessage, partner,
                    meta.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING
                            && meta.whisperPartnerUuid() != null && meta.evidence().confirmsIdentity(),
                    meta.originalContent()))
                PrivateChatStore.addOutgoing(partner, privateMessage);
        } else {
            if (BlockList.isBlocked(partner)) return null;
            boolean merged = PrivateChatStore.addIncoming(partner, privateMessage);
            if (meta.evidence().confirmsIdentity() && partnerUuid != null) {
                SeenPlayers.remember(partnerUuid, meta.profileName(), meta.senderName());
                if (meta.senderComponent() != null && meta.contentComponent() != null)
                    com.atom.chat.chat.LearnedChatFormats.observe(message.getString(), meta.senderComponent().getString(),
                            meta.contentComponent().getString(), true);
            }
            if (!merged) {
                NotificationController.onWhisper(privateMessage);
            }
        }
        return privateMessage;
    }

    @Unique
    private static boolean sourceBlocked(Minecraft client, SenderMeta meta) {
        if (meta.evidence() == IdentityEvidence.UNKNOWN_TEMPLATE) return false;
        if (client != null && meta.senderUuid() != null && client.getPlayerSocialManager().isBlocked(meta.senderUuid())) return true;
        String profile = meta.profileName() != null ? meta.profileName() : meta.senderName();
        return AtomChatConfig.get().hideBlockedMessages && profile != null && BlockList.isBlocked(profile);
    }

    @Unique
    private static ChatMessage atomchat$attachCard(ChatMessage presentation, Component original, String sender, boolean system) {
        if (presentation.isDeleted()) return presentation;
        var card = com.atom.chat.card.BuiltInCardAdapter.adapt(original, sender, system);
        return card == null ? presentation : presentation.withCard(card);
    }

    private static ChatMessage addSystemMessage(Component message, NativeMessageMeta nativeMeta) {
        return addSystemMessage(message, nativeMeta, null);
    }

    @Unique
    private static ChatMessage addSystemMessage(Component message, NativeMessageMeta nativeMeta, String sender) {
        ChatMessage presentation = atomchat$systemPresentation(message).withNativeMeta(nativeMeta);
        presentation = atomchat$attachCard(presentation, message, sender, true);
        boolean folded = ChatStore.get().add(presentation);
        if (!folded && presentation.hasCard()) NotificationController.onIncomingTeleportRequest(presentation);
        return presentation;
    }

    @Unique
    private static ChatMessage atomchat$systemPresentation(Component message) {
        return new ChatMessage(message, false, true, null, null,
                null, null, null, null, RichText.empty(), RichText.of(message).linkifyUrls());
    }

    private static boolean isOwn(SenderMeta meta, String raw, Minecraft client) {
        if (client.player == null) {
            return false;
        }
        if (meta.senderUuid() != null) {
            return meta.senderUuid().equals(client.player.getUUID());
        }
        if (meta.evidence() == IdentityEvidence.UNKNOWN_TEMPLATE) return false;
        // Wire names arrive decorated (team prefix/suffix, tab display name), so a
        // bare-name comparison misses our own echo; compare against every
        // rendering of ourselves instead.
        java.util.List<String> ownCandidates = OwnIdentity.wireNameCandidates();
        if (OwnNameMatcher.matches(meta.profileName(), ownCandidates)
                || OwnNameMatcher.matches(meta.senderName(), ownCandidates)) {
            return true;
        }
        FallbackIdentity fb = parseAngleFallback(raw);
        return fb != null && OwnNameMatcher.matches(fb.name(), ownCandidates);
    }

    private record FallbackIdentity(String name) {
    }

    private static FallbackIdentity parseAngleFallback(String raw) {
        if (raw != null && raw.startsWith("<")) {
            int end = raw.indexOf("> ");
            if (end > 0) {
                String sender = raw.substring(1, end);
                if (!sender.isBlank()) {
                    return new FallbackIdentity(sender);
                }
            }
        }
        return null;
    }

    @Redirect(method="deleteMessageOrDelay",at=@At(value="INVOKE",target="Ljava/util/ListIterator;set(Ljava/lang/Object;)V"))
    private void atomchat$afterNativeSet(java.util.ListIterator<net.minecraft.client.multiplayer.chat.GuiMessage> iterator,Object replacement,MessageSignature signature){
        var marker=(net.minecraft.client.multiplayer.chat.GuiMessage)replacement;
        iterator.set(marker);
        NativeMessageSync.applied(NativeMessageMeta.signature(signature.bytes()),RichText.of(marker.content()));
        String key=NativeMessageMeta.signature(signature.bytes());
        atomchat$hudHistory.invalidate(message->key.equals(message.nativeMeta().signature()));
        if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
    }
    @Inject(method="deleteMessageOrDelay",at=@At("RETURN"))
    private void atomchat$missingRetainedEntry(MessageSignature signature,CallbackInfoReturnable<Object> info){
        boolean present=allMessages.stream().anyMatch(entry->signature.equals(entry.signature()));
        NativeMessageSync.request(NativeMessageMeta.signature(signature.bytes()),NativeMessageBridge.tick(),present);
    }
    @Inject(method="processMessageDeletionQueue",at=@At("RETURN"))
    private void atomchat$retainedDeletionTick(CallbackInfo info){
        NativeMessageSync.tick(NativeMessageBridge.tick(),signature->allMessages.stream()
                .anyMatch(entry->entry.signature()!=null && signature.equals(NativeMessageMeta.signature(entry.signature().bytes()))));
    }

}
