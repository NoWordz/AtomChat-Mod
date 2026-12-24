package com.atom.chat.mixin;

import com.atom.chat.AtomChat;
import com.atom.chat.chat.BlockList;
import com.atom.chat.chat.ChatClassifier;
import com.atom.chat.chat.IdentityEvidence;
import com.atom.chat.chat.ServerTemplateRecognition;
import com.atom.chat.chat.WhisperTextParser;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatPipeline;
import com.atom.chat.chat.ChatStore;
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
import com.atom.chat.notification.NotificationController;
import com.atom.chat.notification.NotificationHudOverlay;
import com.atom.chat.render.ChatHudHistory;
import com.atom.chat.render.ChatHudRenderer;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.render.ItemIconRenderer;
import com.atom.chat.text.ChatTextRewriter;
import com.atom.chat.text.RichText;
import com.atom.chat.ui.Animations;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.atom.chat.chat.NativeMessageMeta;
import com.atom.chat.chat.NativeMessageBridge;
import com.atom.chat.chat.NativeMessageSync;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@Mixin(value = ChatHud.class, priority = 500)
public class ChatHudMixin implements NotificationHudOverlay.PanelChatHud {
    @Shadow @Final private List<ChatHudLine> messages;

    @Shadow private boolean isChatHidden() {
        throw new AssertionError();
    }

    @Unique private final ChatHudHistory<ChatHudLine, Text, ChatMessage> atomchat$hudHistory = new ChatHudHistory<>();
    @Unique private ChatHudRenderer atomchat$hudRenderer;
    @Unique private final java.util.function.Consumer<String> atomchat$deletionListener=signature->{
        atomchat$hudHistory.invalidate(message->signature.equals(message.nativeMeta().signature()));
        if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
    };
    @Inject(method="<init>",at=@At("RETURN"))
    private void atomchat$listenDeletions(CallbackInfo info){NativeMessageSync.listen(atomchat$deletionListener);}
    @Unique
    private boolean atomchat$prepareHud() {
        if (!com.atom.chat.render.SkiaSupport.available()) return false;
        if (atomchat$hudRenderer == null) atomchat$hudRenderer = ChatHudRenderer.withExperimentalNativeText(() -> {
        var target = MinecraftClient.getInstance().getFramebuffer();
        return new com.atom.chat.render.NativeChatHud.Target(target.fbo, target.getColorAttachment(),
                target.textureWidth, target.textureHeight);
    });
        return true;
    }

    @Unique private static final Function<ChatHudLine, ChatMessage> atomchat$hudFallback =
            row -> atomchat$systemPresentation(row.content()).withNativeMeta(NativeMessageBridge.capture(row.signature(),row.indicator()));

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void atomchat$renderChatHud(DrawContext context, int currentTick, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
        if (!atomchat$prepareHud()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen instanceof com.atom.chat.notification.NotificationHudEditorScreen) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            ci.cancel();
            return;
        }
        if (client.currentScreen instanceof AtomChatScreen) {
            // The HUD overlay paints the panel transition behind Screen.render.
            ci.cancel();
            return;
        }
        AtomChatConfig config = AtomChatConfig.get();
        // The real vanilla chat screen retains its interactive history and hit testing.
        if (focused || client.currentScreen instanceof ChatScreen || client.options.hudHidden
                || client.player == null || isChatHidden() || !config.enabled || !config.chatHudEnabled) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            return;
        }

        long now = System.nanoTime();
        float visibility = NotificationHudOverlay.gameplayChatVisibility(client, now);
        boolean animate = client.currentScreen == null && visibility >= 1F && Animations.messageEntry();
        if (atomchat$paintGameplayChat(context, client, config, currentTick, visibility, false, animate, now)) {
            ci.cancel();
        }
    }

    @Override
    public ChatHudPlacement.Metrics atomchat$hudMetrics(float width, float height, float scale) {
        var client = MinecraftClient.getInstance();
        var hud = (ChatHud) (Object) this;
        boolean offhandOnLeft = client.player != null && !client.player.getOffHandStack().isEmpty() && client.player.getMainArm() == net.minecraft.util.Arm.RIGHT;
        return new ChatHudPlacement.Metrics(width, height, scale, (float) hud.getChatScale(), hud.getWidth(), offhandOnLeft);
    }

    @Override
    public void atomchat$renderPanelHud(DrawContext context, float visibility, long now) {
        if (!atomchat$prepareHud()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        AtomChatConfig config = AtomChatConfig.get();
        if (!config.enabled || !config.chatHudEnabled || client.player == null || client.options.hudHidden || isChatHidden()) {
            if (atomchat$hudRenderer != null) atomchat$hudRenderer.suspend();
            return;
        }
        atomchat$paintGameplayChat(context, client, config, client.inGameHud.getTicks(), visibility, true, false, now);
    }

    @Unique
    private boolean atomchat$paintGameplayChat(DrawContext context, MinecraftClient client, AtomChatConfig config,
                                              int currentTick, float visibility, boolean panel, boolean animate, long now) {
        int limit = config.effectiveChatHudMaxMessages();
        atomchat$hudRenderer.select(client.world, atomchat$hudHistory, messages, limit, atomchat$hudFallback,
                panel, config.chatHudTimedExit ? ChatHudLine::creationTick : null, currentTick);
        if (limit == 0 || visibility <= 0F) return true;

        var metrics = atomchat$hudMetrics(context.getScaledWindowWidth(), context.getScaledWindowHeight(),
                (float) client.getWindow().getScaleFactor());
        var viewport = ChatHudRenderer.Viewport.of(context.getMatrices().peek().getPositionMatrix(),
                context.getScaledWindowWidth(), context.getScaledWindowHeight(), metrics.guiScale(), metrics.chatScale(), metrics.chatWidth(),
                metrics.offhandOnLeft());
        var positionedViewport = viewport == null ? null : viewport.withPlacement(ChatHudPlacement.configured(metrics, config));
        int opacity = (int) (255D * (client.options.getChatOpacity().getValue() * 0.9D + 0.1D));
        return atomchat$hudRenderer.render(positionedViewport, client.player.getUuid(), OwnIdentity.bareName(),
                net.minecraft.client.resource.language.I18n.translate("atomchat.sender.player"), net.minecraft.client.resource.language.I18n.translate("atomchat.hud.image"),
                client.getFramebuffer().fbo,
                context::draw, graphics -> ItemIconRenderer.prepare(context, graphics),
                limit, opacity, visibility, animate, now / 1_000_000L);
    }

    @Inject(method = "addMessage(Lnet/minecraft/client/gui/hud/ChatHudLine;)V", at = @At("RETURN"))
    private void atomchat$bindChatHudPresentation(ChatHudLine entry, CallbackInfo ci) {
        atomchat$hudHistory.bind(entry, entry.content(), messages);
    }

    @Inject(method = "clear(Z)V", at = @At("HEAD"))
    private void atomchat$clearChatHudPresentation(boolean clearHistory, CallbackInfo ci) {
        atomchat$hudHistory.clear();
        if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
    }

    /** True while the AtomChat panel is the open screen. */
    @Unique
    private static boolean atomchat$panelOwnsInput() {
        return MinecraftClient.getInstance().currentScreen instanceof AtomChatScreen;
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

    @Inject(method = "mouseClicked(DD)Z", at = @At("HEAD"), cancellable = true)
    private void atomchat$muteHiddenChatClick(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
        if (atomchat$panelOwnsInput()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getTextStyleAt(DD)Lnet/minecraft/text/Style;", at = @At("HEAD"), cancellable = true)
    private void atomchat$muteHiddenChatStyle(double mouseX, double mouseY, CallbackInfoReturnable<Style> cir) {
        if (atomchat$panelOwnsInput()) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "scroll(I)V", at = @At("HEAD"), cancellable = true)
    private void atomchat$muteHiddenChatScroll(int amount, CallbackInfo ci) {
        if (atomchat$panelOwnsInput()) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("STORE"), ordinal = 0)
    private ChatHudLine atomchat$prepareMessage(ChatHudLine entry) {
        Text content = atomchat$acceptedContent(entry.content(), entry.signature(), entry.indicator());
        return content == entry.content() ? entry : new ChatHudLine(entry.creationTick(), content, entry.signature(), entry.indicator());
    }

    @Unique
    private Text atomchat$acceptedContent(Text inserted, MessageSignatureData signatureData, MessageIndicator indicator) {
        if (!AtomChatConfig.get().enabled) {
            atomchat$hudHistory.stage(null, null);
            return inserted;
        }
        if (indicator != null && indicator.text() != null && indicator.text().getContent() instanceof net.minecraft.text.TranslatableTextContent restored
                && "text.chatpatches.restored".equals(restored.getKey())) return inserted;

        ChatMessage staged = com.atom.chat.card.CardHudBridge.consumeStaged();
        if (staged != null) {
            atomchat$hudHistory.stage(inserted, staged);
            return inserted;
        }

        long receipt = AtomChatConfig.get().debug ? com.atom.chat.diagnostics.AtomChatLog.nextReceipt() : 0;
        var accepted = SystemChatDelivery.consume();
        ChatMessage presentation = atomchat$captureAndStore(accepted == null ? inserted : accepted.semantic(),
                accepted == null ? inserted : accepted.deliveryIdentity(), accepted != null,
                NativeMessageBridge.capture(signatureData, indicator), signatureData, receipt);
        if (receipt != 0) {
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("chat.route", "receipt=" + receipt
                    + (presentation == null ? " filtered=true" : " message=" + presentation.getId()
                    + " system=" + presentation.isSystem() + " card=" + presentation.hasCard()));
        }
        MinecraftClient client = MinecraftClient.getInstance();
        String ownName = client.player != null ? client.player.getName().getString() : null;
        boolean protectedRedPacket = presentation != null && presentation.hasCard()
                && presentation.getCard().hasPrivateRedPacketPassword();
        Text rewritten = protectedRedPacket ? presentation.getComponent() : ChatTextRewriter.rewritePrivate(inserted, ownName);
        if (rewritten != null) {
            Text compacted = ChatTextRewriter.rewrite(rewritten);
            if (compacted != null) rewritten = compacted;
        } else {
            rewritten = ChatTextRewriter.rewrite(inserted);
        }
        Text queued = rewritten == null ? inserted : rewritten;
        atomchat$hudHistory.stage(queued, presentation);
        return queued;
    }

    @Unique
    private ChatMessage atomchat$captureAndStore(Text message, Text deliveryIdentity, boolean systemDelivery, NativeMessageMeta nativeMeta, MessageSignatureData signatureData, long receipt) {
        ChatMessage deleted=NativeMessageSync.knownDeleted(nativeMeta.signature());
        if(deleted!=null){if (!systemDelivery) MessageCapture.consume(deliveryIdentity, signatureData);return deleted;}
        String raw = message.getString();
        MinecraftClient client = MinecraftClient.getInstance();
        // Teleport failure watch: a "unknown command/no permission" reply right
        // after a menu teleport flips the session command (0.1.11 auto mode).
        TeleportCommands.checkFailure(raw);

        boolean configured = false;
        boolean authorOnly = false;
        SenderMeta meta = systemDelivery ? null : MessageCapture.consume(deliveryIdentity, signatureData);
        var convertedShare = com.atom.chat.net.CardCompanionClient.takeConvertedShare(deliveryIdentity, receipt);
        if (receipt != 0) {
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("capture", "receipt=" + receipt + " meta=" + (meta != null)
                    + " converted=" + (convertedShare != null) + " length=" + raw.length());
            if (com.atom.chat.diagnostics.RawChatCapture.get().active()
                    && !com.atom.chat.card.BuiltInCardAdapter.isLegacyCredentialAnnouncement(message, raw)) {
                com.atom.chat.diagnostics.AtomChatLog.diagnostic("chat.raw",
                        "receipt=" + receipt + " line=" + raw.replace("\r", "\\r").replace("\n", "\\n"));
            }
        }
        if (convertedShare != null) {
            return atomchat$storeConvertedShare(message, nativeMeta, client, convertedShare);
        }
        if (meta == null) {
            var entityLine = com.atom.chat.chat.ComponentIdentity.entityAuthor(message);
            if (entityLine != null) {
                var label = entityLine.speaker().label();
                var row = new ChatMessage(message, false, false, null, null, null, label, "", entityLine.body(),
                        RichText.literal(label), ChatPipeline.preserveRichBody(message, entityLine.body()))
                        .retainPresentation(true).withNativeMeta(nativeMeta).withEntitySpeaker(entityLine.speaker());
                atomchat$addPublic(row, entityLine.body(), true, false, false, null);
                return row;
            }
            meta = ChatPipeline.structuredPlayerLine(message);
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
            meta = PrivateChatParser.tryParse(message);
            if (meta != null) {
                if (meta.system()) { return addSystemMessage(message,nativeMeta); }
                return atomchat$routePrivate(message, meta, client, nativeMeta);
            }
            if (meta == null) {
                String ownName = client.player == null ? null : client.player.getName().getString();
                if (ChatClassifier.classifyByKey(message) == ChatClassifier.Route.SYSTEM) {
                    return addSystemMessage(message,nativeMeta);
                }
                var inspected = com.atom.chat.chat.ComponentIdentity.inspect(message);
                if (inspected.conflict()) { return addSystemMessage(message,nativeMeta); }
                meta = ServerTemplateRecognition.parseConfigured(message, inspected);
                if (meta != null && meta.system()) { return addSystemMessage(message,nativeMeta); }
                configured = meta != null;
                if (meta == null) {
                    meta = inspected.meta();
                    authorOnly = inspected.authorOnly();
                }
                if (meta == null) {
                    var learned = ChatPipeline.learnedPlayerLine(message);
                    if (learned != null && !learned.whisper()) {
                        meta = ServerTemplateRecognition.unknown(learned.senderComponent(), learned.contentComponent());
                    }
                }
                if (meta == null && ChatPipeline.hasUnmappedTranslation(message)) { return addSystemMessage(message,nativeMeta); }
                if (!configured && (meta == null || authorOnly || !meta.evidence().confirmsIdentity())) {
                    // A click, a learned layout or an author-only span still leaves the channel unresolved.
                    boolean thirdParty = authorOnly ? WhisperTextParser.isExplicitPrivateEnvelope(raw)
                            : WhisperTextParser.isThirdPartyEnvelope(raw, ownName);
                    if (thirdParty) return addSystemMessage(message, nativeMeta);
                    if (!authorOnly) {
                        SenderMeta whisper = atomchat$parseTextWhisper(message, client, meta);
                        if (whisper != null) return atomchat$storeTextWhisper(message, whisper, client, nativeMeta);
                    }
                }
                if (meta == null) meta = TellClickDetector.detectByTellClick(message, raw);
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
            var sliced = ChatPipeline.sliceRichText(message, meta);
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
    private static ChatMessage atomchat$storeConvertedShare(Text message, NativeMessageMeta nativeMeta,
            MinecraftClient client, com.atom.chat.net.ConvertedSharePairing.Share share) {
        var social = client.getSocialInteractionsManager();
        if (social.isPlayerBlocked(share.author()) || social.isPlayerHidden(share.author())
                || AtomChatConfig.get().hideBlockedMessages && BlockList.isBlocked(share.name())) return null;
        boolean own = client.player != null && share.author().equals(client.player.getUuid());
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
        MinecraftClient client = MinecraftClient.getInstance();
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
        PlayerListEntry entry = ChatClassifier.resolveOnlinePlayer(cleaned);
        return entry != null && ownName.equalsIgnoreCase(entry.getProfile().getName());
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
    private static boolean atomchat$isOwnIdentity(SenderMeta parsed, MinecraftClient client) {
        if (client.player == null) {
            return false;
        }
        if (parsed.senderUuid() != null && parsed.senderUuid().equals(client.player.getUuid())) {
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
    private static boolean atomchat$otherPlayerNamed(String raw, MinecraftClient client) {
        if (raw == null || client == null || client.player == null || client.player.networkHandler == null) {
            return false;
        }
        java.util.List<String> own = OwnIdentity.wireNameCandidates();
        String bare = client.player.getName().getString();
        for (PlayerListEntry info : client.player.networkHandler.getPlayerList()) {
            if (info.getProfile().getId().equals(client.player.getUuid())) {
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
    private static SenderMeta atomchat$parseTextWhisper(Text message, MinecraftClient client, SenderMeta identity) {
        String ownName = client.player == null ? null : client.player.getName().getString();
        return com.atom.chat.chat.PrivateMessageRecognition.parse(message,
                client.player == null ? null : client.player.getUuid(), ownName,
                ChatPipeline.onlineNameCandidates(), identity);
    }

    @Unique
    private static ChatMessage atomchat$storeTextWhisper(Text message, SenderMeta parsed, MinecraftClient client, NativeMessageMeta nativeMeta) {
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
    private static ChatMessage atomchat$routePrivate(Text message, SenderMeta meta, MinecraftClient client, NativeMessageMeta nativeMeta) {
        return atomchat$routePrivate(message, meta, client, false, nativeMeta);
    }

    @Unique
    private static ChatMessage atomchat$routePrivate(Text message, SenderMeta meta, MinecraftClient client, boolean configured, NativeMessageMeta nativeMeta) {
        // Suppressed outgoing echo sentinel: the local bubble already exists.
        if (meta.system()) {
            return null;
        }
        String partnerName = meta.whisperPartner();
        if (partnerName == null || meta.senderUuid() == null) {
            Text marked = Text.translatable("atomchat.chat.recipient_unknown").append(Text.literal(" · "))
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
    private static boolean sourceBlocked(MinecraftClient client, SenderMeta meta) {
        if (meta.evidence() == IdentityEvidence.UNKNOWN_TEMPLATE) return false;
        if (client != null && meta.senderUuid() != null && client.getSocialInteractionsManager().isPlayerBlocked(meta.senderUuid())) return true;
        String profile = meta.profileName() != null ? meta.profileName() : meta.senderName();
        return AtomChatConfig.get().hideBlockedMessages && profile != null && BlockList.isBlocked(profile);
    }

    @Unique
    private static ChatMessage atomchat$attachCard(ChatMessage presentation, Text original, String sender, boolean system) {
        if (presentation.isDeleted()) return presentation;
        var card = com.atom.chat.card.BuiltInCardAdapter.adapt(original, sender, system);
        return card == null ? presentation : presentation.withCard(card);
    }

    private static ChatMessage addSystemMessage(Text message, NativeMessageMeta nativeMeta) {
        return addSystemMessage(message, nativeMeta, null);
    }

    @Unique
    private static ChatMessage addSystemMessage(Text message, NativeMessageMeta nativeMeta, String sender) {
        ChatMessage presentation = atomchat$systemPresentation(message).withNativeMeta(nativeMeta);
        presentation = atomchat$attachCard(presentation, message, sender, true);
        boolean folded = ChatStore.get().add(presentation);
        if (!folded && presentation.hasCard()) NotificationController.onIncomingTeleportRequest(presentation);
        return presentation;
    }

    @Unique
    private static ChatMessage atomchat$systemPresentation(Text message) {
        return new ChatMessage(message, false, true, null, null,
                null, null, null, null, RichText.empty(), RichText.of(message).linkifyUrls());
    }

    private static boolean isOwn(SenderMeta meta, String raw, MinecraftClient client) {
        if (client.player == null) {
            return false;
        }
        if (meta.senderUuid() != null) {
            return meta.senderUuid().equals(client.player.getUuid());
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

    @Redirect(method="queueForRemoval",at=@At(value="INVOKE",target="Ljava/util/ListIterator;set(Ljava/lang/Object;)V"))
    private void atomchat$afterNativeSet(java.util.ListIterator<net.minecraft.client.gui.hud.ChatHudLine> iterator,Object replacement,MessageSignatureData signature){
        var marker=(net.minecraft.client.gui.hud.ChatHudLine)replacement;
        iterator.set(marker);
        NativeMessageSync.applied(NativeMessageMeta.signature(signature.data()),RichText.of(marker.content()));
        String key=NativeMessageMeta.signature(signature.data());
        atomchat$hudHistory.invalidate(message->key.equals(message.nativeMeta().signature()));
        if (atomchat$hudRenderer != null) atomchat$hudRenderer.clear();
    }
    @Inject(method="queueForRemoval",at=@At("RETURN"))
    private void atomchat$missingRetainedEntry(MessageSignatureData signature,CallbackInfoReturnable<Object> info){
        boolean present=messages.stream().anyMatch(entry->signature.equals(entry.signature()));
        NativeMessageSync.request(NativeMessageMeta.signature(signature.data()),NativeMessageBridge.tick(),present);
    }
    @Inject(method="tickRemovalQueueIfExists",at=@At("RETURN"))
    private void atomchat$retainedDeletionTick(CallbackInfo info){
        NativeMessageSync.tick(NativeMessageBridge.tick(),signature->messages.stream()
                .anyMatch(entry->entry.signature()!=null && signature.equals(NativeMessageMeta.signature(entry.signature().data()))));
    }

}
