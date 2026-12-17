package net.minecraft.client.gui.screen;

import net.minecraft.client.input.KeyEvent;

import net.minecraft.client.input.MouseButtonEvent;

import net.minecraft.client.input.MouseButtonInfo;

import net.minecraft.client.input.CharacterEvent;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.CardBackdrop;
import com.atom.chat.render.ChromeMaterial;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.FirstOpenBudget;

import com.atom.chat.chat.BlockList;
import com.atom.chat.chat.PublicEchoTracker;
import com.atom.chat.chat.DraftStore;
import com.atom.chat.chat.DraftSessionStore;
import com.atom.chat.chat.ReplySlotStore;
import com.atom.chat.chat.SendPipeline;
import com.atom.chat.chat.WorldFeedFilter;
import com.atom.chat.history.HistoryFoldStore;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.Cicodes;
import com.atom.chat.chat.TeleportCommands;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.ClientHotReload;
import com.atom.chat.emote.EmoteStore;
import com.atom.chat.image.DragDropPasteUpload;
import com.atom.chat.image.ImageLoader;
import com.atom.chat.image.ImagePreviewOverlay;
import com.atom.chat.image.ImageUploadPipeline;
import com.atom.chat.image.NativeDialogBridge;
import com.atom.chat.net.PokeCompanionClient;
import com.atom.chat.chat.LocalEcho;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.chat.PrivateChatStore;
import com.atom.chat.chat.PrivateEchoTracker;
import com.atom.chat.chat.OwnIdentity;
import com.atom.chat.chat.PendingAttachments.Ticket;
import com.atom.chat.text.RichText;
import com.atom.chat.nav.AppPage;
import com.atom.chat.nav.AtomChatState;
import com.atom.chat.nav.NavPage;
import com.atom.chat.nav.NavStackController;
import com.atom.chat.nav.PageTransitionComposite;
import com.atom.chat.notification.NotificationJumpService;
import com.atom.chat.onboarding.TutorialGuide.Entry;
import com.atom.chat.avatar.AvatarImage;
import com.atom.chat.avatar.AvatarStore;
import com.atom.chat.avatar.ColorPickerOverlay;
import com.atom.chat.avatar.ImageCropper;
import com.atom.chat.banner.BannerImage;
import com.atom.chat.banner.BannerStore;
import com.atom.chat.card.CardHitRegion;
import com.atom.chat.channel.ChannelFeed;
import com.atom.chat.channel.ChannelInbox.Row;
import com.atom.chat.page.ConversationListPage;
import com.atom.chat.page.ConversationListPage.RowHit;
import com.atom.chat.page.HistoryWindow;
import com.atom.chat.page.MessageListView;
import com.atom.chat.page.MessageListView.MessageHit;
import com.atom.chat.page.PageHost;
import com.atom.chat.page.ProfilePage;
import com.atom.chat.font.FontManager;
import com.atom.chat.mixin.MouseHandlerAccessor;
import com.atom.chat.render.ClickableSpan;
import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.render.DrawPrimitives;
import com.atom.chat.render.FormattedLine;
import com.atom.chat.render.PanelBlurRenderer;
import com.atom.chat.render.RichTextRenderer;
import com.atom.chat.render.UiPixelSnap;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.render.SkiaGraphics;
import com.atom.chat.settings.AvatarClickWiring;
import com.atom.chat.settings.ProfilePageWiring;
import com.atom.chat.settings.SettingsActions;
import com.atom.chat.settings.SettingsDetailPage;
import com.atom.chat.settings.SettingsHomePage;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.settings.SettingsSlider;
import com.atom.chat.ui.Animations;
import com.atom.chat.ui.BottomTabBar;
import com.atom.chat.ui.CanvasLeakWatch;
import com.atom.chat.api.ui.ChatEditor;
import com.atom.chat.ui.ComposerInput;
import com.atom.chat.ui.ComposerPointer;
import com.atom.chat.api.card.CardState;
import com.atom.chat.api.card.ItemCardActions.Button;
import com.atom.chat.api.ui.ComposerUi;
import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.ui.ExtensionPages;
import com.atom.chat.ui.ContextMenuActions;
import com.atom.chat.ui.ContextMenuController;
import com.atom.chat.ui.ScrollController;
import com.atom.chat.ui.ScrollSyncService;
import com.atom.chat.ui.ShellHeader;
import com.atom.chat.ui.StaggerHitMap;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.EmojiPanel;
import com.atom.chat.ui.MessageListWiring;
import com.atom.chat.ui.HeaderChrome;
import com.atom.chat.ui.EmojiWiring;
import com.atom.chat.ui.PanelBackground;
import com.atom.chat.ui.PanelCloseOverlay;
import com.atom.chat.ui.PanelOpenMotion;
import com.atom.chat.ui.PressScale;
import com.atom.chat.ui.QuickPhrasePanel;
import com.atom.chat.ui.QuickPhraseWiring;
import com.atom.chat.ui.UiMotion;
import com.atom.chat.ui.UiStagger;
import com.atom.lib.design.atomchat.UiTokens;
import com.atom.chat.ui.input.ClickTarget;
import com.atom.chat.ui.input.InputGate;
import com.atom.chat.ui.input.InputHandler;
import com.atom.chat.wallpaper.WallpaperImage;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.chat.watut.TypingIndicatorSource;
import com.atom.chat.util.ClipboardImages;
import com.atom.chat.util.FilePicker;
import com.atom.chat.util.ImageFiles;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.Picture;
import io.github.humbleui.skija.PictureRecorder;
import io.github.humbleui.types.Rect;
import io.github.humbleui.types.RRect;
import io.github.humbleui.skija.SamplingMode;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

public final class AtomChatScreen extends ChatScreen implements PageHost, NotificationJumpService.NavPort {
    /** How this screen was opened: from the vanilla chat box or from the AtomChat key. */
    public enum AtomChatOpenMode { DIRECT_WORLD, RESTORE }

    /**
     * Our own client handle. Deliberately shadows the inherited protected
     * {@code Screen.client}: nested/anonymous classes in this file may not read
     * the inherited field at runtime. In dev the Yarn package of Screen matches
     * this class's package, so javac emits a direct getfield with no synthetic
     * accessor; Fabric then remaps Screen to {@code net.minecraft.class_437},
     * and the JVM rejects the protected read with IllegalAccessError. Owning the
     * field (Neo parity) avoids that entirely.
     */
    private final Minecraft minecraft = Minecraft.getInstance();

    private final ConversationListPage conversationListPage = new ConversationListPage(this);
    /** Local custom avatar for the profile page and own bubbles. */
    private final AvatarStore avatarStore = new AvatarStore(
             com.atom.chat.util.CacheDirs.avatarDir());
    /** QQ-style crop overlay for avatar and wallpaper picks. */
    private final ImageCropper imageCropper = new ImageCropper(SettingsActions.cropperCallback(avatarStore, minecraft));
    /** Modal HSV colour picker opened from the settings colour rows. */
    private final ColorPickerOverlay colorPicker = new ColorPickerOverlay(this::copyToClipboard);
    /**
     * Full-panel preview of a chat picture, opened by clicking an image bubble
     * whose bitmap is already in hand. The third modal: while it is open,
     * {@link ModalInput} hands it every event.
     */
    private final ImagePreviewOverlay imagePreview = new ImagePreviewOverlay();
    private ChatMessage imagePreviewMessage;
    private final java.util.function.Consumer<String> nativeDeletionListener=this::redactNativeState;
    private long nativeMessageRevision=-1;
    private void redactNativeState(String signature){
        java.util.function.Predicate<ChatMessage> affected=message->message!=null && signature.equals(message.nativeMeta().signature());
        if(contextMenu!=null)contextMenu.invalidate(affected);
        if(messageWiring!=null)messageWiring.clearClick();
        if(messageListView!=null)messageListView.redactNativeMessages();
        if(replySlots!=null)replySlots.redact(signature);
        if(tutorialSavedReplies!=null)tutorialSavedReplies=ReplySlotStore.redacted(tutorialSavedReplies,signature);
        if(composerTools!=null)composerTools.update();
        if(affected.test(reactionTarget)){reactionTarget=null;if(emojiPanel!=null)emojiPanel.close();}
        if(affected.test(imagePreviewMessage)){imagePreviewMessage=null;if(imagePreview!=null)imagePreview.discard();}
        nativeMessageRevision=com.atom.chat.chat.NativeMessageSync.revision();
    }
    private void syncNativeMessages(){
        if (extensionPages != null) extensionPages.releaseUnavailable();
        if (navStack != null) navStack.exitUnavailableAddon();
        long current=com.atom.chat.chat.NativeMessageSync.revision();if(nativeMessageRevision==current)return;nativeMessageRevision=current;
        if(contextMenu!=null)contextMenu.invalidate(com.atom.chat.chat.NativeMessageSync::deleted);
        if(messageWiring!=null)messageWiring.clearClick();
        if(replySlots!=null)replySlots.replyTarget();
        if(composerTools!=null)composerTools.update();
        if(com.atom.chat.chat.NativeMessageSync.deleted(reactionTarget)){reactionTarget=null;if(emojiPanel!=null)emojiPanel.close();}
        if(com.atom.chat.chat.NativeMessageSync.deleted(imagePreviewMessage)){imagePreviewMessage=null;if(imagePreview!=null)imagePreview.discard();}
    }

    /**
     * The profile page's avatar-and-banner half, the avatar click competition
     * window and poking (D18b). The window's verdict is reached inside a
     * rendered frame, from this screen's {@code nowMs} (see {@link #drawPanel}),
     * and the click's three branches live in the domain; this screen only hands
     * over the page, the poke config and client, and its own labels and sinks.
     * A message crosses as {@link AvatarClickWiring.MessageFacts}, because the
     * message type itself is spelled differently per mapping. The signature
     * borrow still belongs to {@link ProfilePageWiring} — the page's handler is
     * one object, so the two handlers are chained here.
     */
    private final AvatarClickWiring avatarWiring = new AvatarClickWiring(new AvatarClickWiring.Host() {
        @Override
        public ProfilePage profilePage() {
            return profilePage;
        }

        @Override
        public void openProfileDetailPage() {
            pushPage(AppPage.PROFILE_DETAIL);
        }

        @Override
        public java.util.UUID localPlayerId() {
            return minecraft.player == null ? null : minecraft.player.getUUID();
        }

        @Override
        public boolean pokeConfigEnabled() {
            return Animations.avatarPoke();
        }

        @Override
        public boolean animationsEnabled() {
            return Animations.enabled();
        }

        @Override
        public boolean clearAvatar() {
            return avatarStore.clear();
        }

        @Override
        public boolean pokeSend(java.util.UUID target) {
            return PokeCompanionClient.send(target);
        }

        @Override
        public void installPokeHandler(java.util.function.Consumer<java.util.UUID> handler) {
            PokeCompanionClient.setHandler(handler);
        }

        @Override
        public String displayNameFor(java.util.UUID uuid) {
            return AtomChatScreen.this.displayNameFor(uuid);
        }

        @Override
        public boolean isBlocked(String name) {
            return com.atom.chat.chat.BlockList.isBlocked(name);
        }

        @Override
        public void pokeWobble(java.util.UUID uuid, long nowMs) {
            messageListView.poke(uuid, nowMs);
        }

        @Override
        public void playPokeSound() {
            com.atom.chat.notification.NotificationController.playPokeSound();
        }

        @Override
        public void feedback(String key, boolean success) {
            AtomChatScreen.this.feedback(key, success);
        }

        @Override
        public String label(String key, String arg) {
            return tr(key, arg);
        }

        @Override
        public void feedback(String key, String label, boolean success) {
            AtomChatScreen.this.feedback(key, label, success);
        }

        @Override
        public void pickAvatarFile() {
            AtomChatScreen.this.pickAvatarFile();
        }

        @Override
        public void pickBannerFile() {
            AtomChatScreen.this.pickBannerFile();
        }

        @Override
        public boolean clearBanner() {
            return BannerStore.clear();
        }

        @Override
        public boolean copyToClipboard(String text) {
            return AtomChatScreen.this.copyToClipboard(text);
        }

        @Override
        public void beginSignatureEdit() {
            profileWiring.beginSignatureEdit();
        }

        @Override
        public void endSignatureEdit(boolean commit) {
            profileWiring.endSignatureEdit(commit);
        }
    });

    private final ProfilePage profilePage = new ProfilePage(new ProfilePage.Handler() {
        @Override
        public void openAvatarPicker() {
            avatarWiring.handler().openAvatarPicker();
        }

        @Override
        public void clearAvatar() {
            avatarWiring.handler().clearAvatar();
        }

        @Override
        public void openBannerPicker() {
            avatarWiring.handler().openBannerPicker();
        }

        @Override
        public void clearBanner() {
            avatarWiring.handler().clearBanner();
        }

        @Override
        public boolean copyText(String text) {
            return avatarWiring.handler().copyText(text);
        }

        @Override
        public void beginSignatureEdit() {
            profileWiring.beginSignatureEdit();
        }

        @Override
        public void endSignatureEdit(boolean commit) {
            profileWiring.endSignatureEdit(commit);
        }
    }, avatarStore);

    /**
     * The profile page's signature half (D18a): the composer borrow behind the
     * signature editor, the per-frame draft feed, the page's draw path and the
     * role row's resolver. The parking-ticket order and the "abort, never commit"
     * rule for the four navigation paths live in {@link ProfilePageWiring}; this
     * screen hands it the page, D21's composer, D10/D11's layout and scroll, the
     * two coordinate conversions and the two local-player facts.
     */
    private final ProfilePageWiring profileWiring = new ProfilePageWiring(new ProfilePageWiring.Host() {
        @Override
        public ProfilePage profilePage() {
            return profilePage;
        }

        @Override
        public String composerText() {
            return composer.text();
        }

        @Override
        public void setComposerText(String text) {
            composer.setText(text);
        }

        @Override
        public void focusComposer() {
            composer.focusGuarded();
        }

        @Override
        public void caretToEnd() {
            composer.caretToEnd();
        }

        @Override
        public UiLayout detailLayout() {
            return AtomChatScreen.this.detailLayout();
        }

        @Override
        public ScrollSyncService scrollSync() {
            return scrollSync;
        }

        @Override
        public float toVirtualX(double guiX) {
            return AtomChatScreen.this.toVirtualX(guiX);
        }

        @Override
        public float toVirtualY(double guiY) {
            return AtomChatScreen.this.toVirtualY(guiY);
        }

        @Override
        public java.util.UUID localPlayerId() {
            return minecraft.player == null ? null : minecraft.player.getUUID();
        }

        @Override
        public boolean localPlayerHasPermissions(int level) {
            return minecraft.player.permissions().hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(net.minecraft.server.permissions.PermissionLevel.byId(level)));
        }

        @Override
        public boolean composerFocused() {
            return composer.focused() && composer.fieldFocused();
        }
    });
    private final SettingsHomePage settingsHomePage = new SettingsHomePage();
    private final SettingsSectionPage settingsSectionPage = new SettingsSectionPage();

    /**
     * The settings screen's actions (D15a): the seven action cards, the three
     * native pickers behind them and the crop each picked file is framed with.
     * The domain owns the pickers and the cropper's confirm half; this screen
     * hands it the avatar store it built from this platform's config directory
     * (the domain never resolves one), the cropper and the section page it owns,
     * its own client handle — never MinecraftClient.getInstance(), D3's
     * precedent — D14's dialog bridge, D7's feedback, D4's history windows and
     * D10's two layouts.
     */

    private java.util.List<NavPage> tutorialReturnStack;
    private com.atom.chat.config.ConfigPreviewTransaction tutorialPreview;
    private com.atom.chat.onboarding.TutorialSandbox tutorialSandbox;
    private DraftStore tutorialSavedDraftStore;
    private ReplySlotStore.Snapshot tutorialSavedReplies;
    private SettingsSectionPage.TutorialFolds tutorialSavedFolds;
    private String tutorialSavedText;
    private int tutorialSavedCaret;
    private boolean tutorialSavedFocus;

    private final com.atom.chat.onboarding.TutorialController tutorial = new com.atom.chat.onboarding.TutorialController(
            new com.atom.chat.onboarding.TutorialController.Host() {
        public String translate(String key) { return tr(key); }
        public void enter() {
            tutorialReturnStack = navStack.snapshot();
            cancelScreenPointer();
            composerTools.close();
            emojiPanel.close();
            closePhrasePanel();
            tutorialSavedFolds=settingsSectionPage.tutorialFolds();
            tutorialSavedText=composer.text();tutorialSavedCaret=composer.caretIndex();tutorialSavedFocus=composer.focused();
            tutorialSavedDraftStore=draftStore;draftStore=new DraftStore();tutorialSavedReplies=replySlots.snapshot();replySlots.clearAll();
            tutorialPreview=com.atom.chat.config.ConfigPreviewTransaction.begin(AtomChatConfig.get());
            tutorialSandbox=new com.atom.chat.onboarding.TutorialSandbox((body,own)->new ChatMessage(Component.literal(body),own,false,null,null,
                    own?null:java.util.UUID.nameUUIDFromBytes("atomchat-tutorial-guide".getBytes(java.nio.charset.StandardCharsets.UTF_8)),"Guide","Guide",body),
                    tr("atomchat.tutorial.sample.incoming"),tr("atomchat.tutorial.sample.outgoing"));
            composer.setText("");composer.setFocused(false);
        }
        public java.util.List<com.atom.chat.onboarding.TutorialGuide.Entry> itinerary() {
            return com.atom.chat.onboarding.TutorialGuide.build(new SettingsSectionPage(),key->tr(key));
        }
        public boolean keepPreview(){return tutorialPreview==null||tutorialPreview.keep();}
        public UiLayout.Rect viewport(){return new UiLayout.Rect(0,0,ScreenMetrics.vw(minecraft.getWindow()),ScreenMetrics.vh(minecraft.getWindow()));}
        public boolean actionCompleted(com.atom.chat.onboarding.TutorialSession.Step step) {
            return switch(step) {
                case COMPOSE -> com.atom.chat.onboarding.TutorialSandbox.revision()>0;
                case MESSAGE_ACTIONS,PLAYERS_BLOCK -> contextMenu.hasMessageMenu()||contextMenu.hasPlayerCardMenu()||replySlots.replyTarget()!=null;
                case EXPRESSIONS -> emojiPanel.isOpen();
                case IMAGES -> com.atom.chat.onboarding.TutorialSandbox.imageActionPerformed();
                case QUICK_PHRASES -> quickPhrasePanel.isOpen();
                case SEARCH_FILTER -> composerTools.searching();
                case FILTER -> AtomChatConfig.get().effectiveWorldFeedFilter()!=com.atom.chat.chat.MessageFilter.ALL;
                case AVATAR_PROFILE -> topPage()==AppPage.PROFILE_DETAIL;
                default -> false;
            };
        }
        public void show(com.atom.chat.onboarding.TutorialSession.Step step) { showTutorialStep(step); }
        public void leave() {
            cancelScreenPointer();composerTools.close();emojiPanel.close();closePhrasePanel();contextMenu.close();
            if(tutorialPreview!=null){tutorialPreview.close();tutorialPreview=null;}
            if (tutorialReturnStack != null && !tutorialReturnStack.isEmpty()) {
                var saved = tutorialReturnStack;
                tutorialReturnStack = null;
                switchRoot(saved.get(0).page());
                for (int i = 1; i < saved.size(); i++) pushNav(saved.get(i));
            }
            if(tutorialSavedFolds!=null){settingsSectionPage.restoreTutorialFolds(tutorialSavedFolds);tutorialSavedFolds=null;}
            if(tutorialSavedDraftStore!=null){draftStore=tutorialSavedDraftStore;tutorialSavedDraftStore=null;}
            if(tutorialSavedReplies!=null){replySlots.restore(tutorialSavedReplies);tutorialSavedReplies=null;}
            composer.setText(tutorialSavedText);composer.moveCaretTo(tutorialSavedCaret);composer.setFocused(tutorialSavedFocus);
            imagePreview.close();
            if(tutorialSandbox!=null){tutorialSandbox.close();tutorialSandbox=null;}
        }
        public void selectRoot(int index) {
            switchRoot(index == 0 ? AppPage.CHAT_LIST : index == 1 ? AppPage.PROFILE : AppPage.SETTINGS);
        }
        public boolean mayOffer() {
            return !closing && panelProgress >= .999F && !imageCropper.isActive() && !colorPicker.isActive()
                    && !imagePreview.isActive() && !settingsSectionPage.confirmation().isActive() && !composerTools.active();
        }
        public void feedback(String key) { AtomChatScreen.this.feedback(key, false); }
        public UiLayout.Rect anchor(com.atom.chat.onboarding.TutorialSession.Step step) {
            var entry=tutorial.entry();
            if(tutorialDetailNeedsBack())return headerChrome.backButton();
            if(step==com.atom.chat.onboarding.TutorialSession.Step.FILTER)return filterButton();
            if(entry!=null&&entry.section()!=null) {
                var first=settingsSectionPage.tutorialGroupAnchor(entry.section(),entry.row(),entry.lastRow(),layout(),scrollSync.detailScroll().getScrollY());
                return composite.paintedBodyRect(first);
            }
            if(step==com.atom.chat.onboarding.TutorialSession.Step.EXPRESSIONS&&emojiPanel.isOpen())return emojiPanel.paintedBounds(layout());
            if(step==com.atom.chat.onboarding.TutorialSession.Step.QUICK_PHRASES&&quickPhrasePanel.isOpen())return quickPhrasePanel.paintedBounds(layout());
            if(contextMenu.hasMessageMenu()||contextMenu.hasPlayerCardMenu())return contextMenu.surfaceRect();
            if(step==com.atom.chat.onboarding.TutorialSession.Step.MESSAGE_ACTIONS||step==com.atom.chat.onboarding.TutorialSession.Step.PLAYERS_BLOCK||step==com.atom.chat.onboarding.TutorialSession.Step.AVATAR_PROFILE) {
                var hits=messageListView.hits();
                if(!hits.isEmpty()) {
                    var hit=hits.get(0);
                    return composite.paintedBodyRect((step==com.atom.chat.onboarding.TutorialSession.Step.PLAYERS_BLOCK||step==com.atom.chat.onboarding.TutorialSession.Step.AVATAR_PROFILE)
                        ?new UiLayout.Rect(hit.avatarX(),hit.avatarY(),hit.avatarSize(),hit.avatarSize())
                        :new UiLayout.Rect(hit.bubbleX(),hit.bubbleY(),hit.bubbleWidth(),hit.bubbleBottom()-hit.bubbleY()));
                }
            }
            if(step==com.atom.chat.onboarding.TutorialSession.Step.PROFILE)return composite.paintedBodyRect(profilePage.tutorialHero(rootLayout(),scrollSync.rootScroll().getScrollY()));
            if(step==com.atom.chat.onboarding.TutorialSession.Step.NAVIGATION)return bottomChrome.paintedRect();
            if(step==com.atom.chat.onboarding.TutorialSession.Step.COMPOSE)return bottomChrome.paintedBounds(layout().inputBar);
            if(step==com.atom.chat.onboarding.TutorialSession.Step.EXPRESSIONS)return bottomChrome.paintedBounds(layout().emojiBtn);
            if(step==com.atom.chat.onboarding.TutorialSession.Step.QUICK_PHRASES)return bottomChrome.paintedBounds(layout().phraseBtn);
            if(step==com.atom.chat.onboarding.TutorialSession.Step.IMAGES) {
                for(var hit:messageListView.hits())if(hit.imageUrl()!=null)return composite.paintedBodyRect(new UiLayout.Rect(hit.bubbleX(),hit.bubbleY(),hit.bubbleWidth(),hit.bubbleBottom()-hit.bubbleY()));
            }
            if(step==com.atom.chat.onboarding.TutorialSession.Step.IMAGES||step==com.atom.chat.onboarding.TutorialSession.Step.SEARCH_FILTER)return composerTools.tutorialActionBounds(step==com.atom.chat.onboarding.TutorialSession.Step.SEARCH_FILTER?0:2)!=null?composerTools.tutorialActionBounds(step==com.atom.chat.onboarding.TutorialSession.Step.SEARCH_FILTER?0:2):bottomChrome.paintedBounds(layout().imageBtn);
            if(step==com.atom.chat.onboarding.TutorialSession.Step.SETTINGS_HOME) {
                var first=SettingsHomePage.tileRect(rootLayout(),0,scrollSync.rootScroll().getScrollY());
                var last=SettingsHomePage.tileRect(rootLayout(),3,scrollSync.rootScroll().getScrollY());
                return composite.paintedBodyRect(new UiLayout.Rect(first.x(),first.y(),last.right()-first.x(),last.bottom()-first.y()));
            }
            return null;
        }
        public com.atom.chat.onboarding.TutorialAnchor anchorShape(com.atom.chat.onboarding.TutorialSession.Step step) {
            var rect=anchor(step);if(rect==null)return null;
            float radius=UiTokens.settingsRowRadius(AtomChatAppearance.theme())*composite.paintedBodyScale();
            if(tutorialDetailNeedsBack()||step==com.atom.chat.onboarding.TutorialSession.Step.FILTER)return new com.atom.chat.onboarding.TutorialAnchor(rect,rect.h()/2);
            if(tutorial.entry()!=null&&tutorial.entry().section()!=null)return new com.atom.chat.onboarding.TutorialAnchor(rect,radius);
            if(step==com.atom.chat.onboarding.TutorialSession.Step.EXPRESSIONS&&emojiPanel.isOpen())radius=emojiPanel.paintedRadius(layout());
            else if(step==com.atom.chat.onboarding.TutorialSession.Step.QUICK_PHRASES&&quickPhrasePanel.isOpen())radius=quickPhrasePanel.paintedRadius(layout());
            else if(contextMenu.hasMessageMenu()||contextMenu.hasPlayerCardMenu())radius=contextMenu.surfaceRadius();
            else if (step == com.atom.chat.onboarding.TutorialSession.Step.NAVIGATION
                    || step == com.atom.chat.onboarding.TutorialSession.Step.COMPOSE) {
                float barRadius = ChromeMaterial.cornerRadius(rect, UiTokens.shellChromeRadius(AtomChatAppearance.theme()));
                return new com.atom.chat.onboarding.TutorialAnchor(rect,
                        CornerGeometry.circularRect(rect.x(), rect.y(), rect.w(), rect.h(), barRadius));
            }
            else if(step==com.atom.chat.onboarding.TutorialSession.Step.PLAYERS_BLOCK||step==com.atom.chat.onboarding.TutorialSession.Step.AVATAR_PROFILE)radius=rect.w()/2;
            else if(step==com.atom.chat.onboarding.TutorialSession.Step.MESSAGE_ACTIONS||step==com.atom.chat.onboarding.TutorialSession.Step.IMAGES) {
                for(var hit:messageListView.hits())if(step==com.atom.chat.onboarding.TutorialSession.Step.MESSAGE_ACTIONS||hit.imageUrl()!=null)
                    return new com.atom.chat.onboarding.TutorialAnchor(rect,com.atom.chat.render.ChatBubble.outline(
                        rect.x(),rect.y(),rect.w(),rect.h(),AtomChatConfig.get().effectiveBubbleStyle(),hit.message().isOwn(),composite.paintedBodyScale()));
            }
            return new com.atom.chat.onboarding.TutorialAnchor(rect,radius);
        }
        private boolean tutorialDetailNeedsBack() {
            var expected = com.atom.chat.onboarding.TutorialPointerPolicy.returnPage(tutorial.step());
            return expected != null && topPage() != expected;
        }
        public boolean livePopupActive() { return contextMenu.hasMessageMenu()||contextMenu.hasPlayerCardMenu()||tutorialDetailNeedsBack(); }
        public boolean returnFromDetail() { if(!tutorialDetailNeedsBack())return false;popPage();return true; }
        public boolean liveKeyboardActive() {
            return colorPicker.isActive()||settingsSectionPage.confirmation().isActive()||settingsSectionPage.isEditingNumber()
                || isWorldChatPage()&&(composer.focused()||composerTools.active()||quickPhrasePanel.isEditing());
        }
        public boolean liveModalActive() {
            return colorPicker.isActive()||imageCropper.isActive()||imagePreview.isActive()||settingsSectionPage.confirmation().isActive();
        }
        public boolean allowLivePointer(com.atom.chat.onboarding.TutorialSession.Step step,float x,float y) {
            if (liveModalActive()) return true;
            if (tutorialDetailNeedsBack()) return headerChrome.backButton().contains(x,y);
            if (step == com.atom.chat.onboarding.TutorialSession.Step.FILTER) return filterButton().contains(x,y);
            var allowed = new java.util.ArrayList<UiLayout.Rect>();
            switch (step) {
                case COMPOSE -> {
                    allowed.add(bottomChrome.paintedBounds(layout().inputBar));
                    allowed.add(bottomChrome.paintedBounds(layout().sendBtn));
                }
                case MESSAGE_ACTIONS, PLAYERS_BLOCK, AVATAR_PROFILE -> {
                    if (contextMenu.hasMessageMenu() || contextMenu.hasPlayerCardMenu())
                        allowed.add(contextMenu.surfaceRect());
                }
                case EXPRESSIONS -> {
                    allowed.add(bottomChrome.paintedBounds(layout().emojiBtn));
                    if (emojiPanel.isOpen()) allowed.add(emojiPanel.paintedBounds(layout()));
                }
                case QUICK_PHRASES -> {
                    allowed.add(bottomChrome.paintedBounds(layout().phraseBtn));
                    if (quickPhrasePanel.isOpen()) allowed.add(quickPhrasePanel.paintedBounds(layout()));
                    allowed.add(bottomChrome.paintedBounds(layout().inputBar));
                }
                case IMAGES, SEARCH_FILTER -> {
                    allowed.add(bottomChrome.paintedBounds(layout().imageBtn));
                    int row = step == com.atom.chat.onboarding.TutorialSession.Step.SEARCH_FILTER ? 0 : 2;
                    allowed.add(composerTools.tutorialActionBounds(row));
                    if (composerTools.searching()) allowed.add(bottomChrome.paintedBounds(layout().inputBar));
                }
                default -> { }
            }
            return com.atom.chat.onboarding.TutorialPointerPolicy.allows(
                    anchor(step),layout().header,layout().chipBar,allowed,x,y);
        }

    }, value->ScreenMetrics.toVirtualX(minecraft.getWindow(),value), value->ScreenMetrics.toVirtualY(minecraft.getWindow(),value));

    private void showTutorialStep(com.atom.chat.onboarding.TutorialSession.Step step) {
        composerTools.close();emojiPanel.close();closePhrasePanel();contextMenu.close();
        avatarWiring.settlePendingAvatarClick(0,true);
        composer.setFocused(step==com.atom.chat.onboarding.TutorialSession.Step.COMPOSE);
        if(step==com.atom.chat.onboarding.TutorialSession.Step.FILTER)AtomChatConfig.get().worldFeedFilter=com.atom.chat.chat.MessageFilter.ALL;
        if(step==com.atom.chat.onboarding.TutorialSession.Step.IMAGES&&tutorialSandbox!=null)tutorialSandbox.showImage();
        SettingsSection section = switch (step) {
            case CHAT_SETTINGS, NOTIFICATIONS -> SettingsSection.CHAT;
            case APPEARANCE -> SettingsSection.APPEARANCE;
            case PRIVACY -> SettingsSection.PRIVACY;
            case ABOUT -> SettingsSection.ABOUT;
            default -> null;
        };
        AppPage page = switch (step) {
            case COMPOSE, MESSAGE_ACTIONS, SEARCH_FILTER, FILTER, EXPRESSIONS, IMAGES, QUICK_PHRASES, PLAYERS_BLOCK, AVATAR_PROFILE -> AppPage.WORLD_CHAT;
            case PROFILE -> AppPage.PROFILE;
            case SETTINGS_HOME -> AppPage.SETTINGS;
            default -> section == null ? AppPage.CHAT_LIST : AppPage.SETTINGS_SECTION;
        };
        if (topPage() != page || (section != null && topNav().section() != section)) {
            switchRoot(page.isRoot() ? page : section != null ? AppPage.SETTINGS : AppPage.CHAT_LIST);
            if (section != null) openSettingsSection(section);
            else if (!page.isRoot()) pushPage(page);
        }
        if(page==AppPage.WORLD_CHAT)AtomChatConfig.get().worldFeedFilter=com.atom.chat.chat.MessageFilter.ALL;
        var entry=tutorial.entry();
        if(entry!=null&&entry.section()!=null) {
            settingsSectionPage.selectChip(entry.section(),entry.chip());
            settingsSectionPage.tutorialAnchor(entry.section(),entry.row(),layout(),scrollSync.detailScroll());
        }
        if(step==com.atom.chat.onboarding.TutorialSession.Step.COMPOSE)composer.focus();
    }

    private com.atom.chat.ui.PanelEditor panelEditor;
    private boolean panelEditorBlocked() {
        return tutorial.active() || imagePreview.isActive() || imageCropper.isActive() || colorPicker.isActive()
                || settingsSectionPage.confirmation().isActive();
    }

    private InputHandler panelEditorInput() {
        return new com.atom.chat.ui.PanelEditorInput(() -> panelEditor, save -> {
                if (!panelEditor.requestClose(save)) feedback("atomchat.panel_editor.save_failed", true);
            }, value -> ScreenMetrics.toVirtualX(minecraft.getWindow(), value),
                    value -> ScreenMetrics.toVirtualY(minecraft.getWindow(), value),
                    () -> ScreenMetrics.vw(minecraft.getWindow()), () -> ScreenMetrics.vh(minecraft.getWindow()),
                    this::panelEditorBlocked);
    }

    private final SettingsActions settingsActions = new SettingsActions(new SettingsActions.Host() {
        @Override
        public AvatarStore avatarStore() {
            return avatarStore;
        }

        @Override
        public ImageCropper imageCropper() {
            return imageCropper;
        }

        @Override
        public UiLayout.Rect appearanceViewport() {
            return new UiLayout.Rect(panelX(), panelY(), panelWidth(), panelHeight());
        }

        @Override
        public SettingsSectionPage sectionPage() {
            return settingsSectionPage;
        }

        @Override
        public Minecraft client() {
            return minecraft;
        }

        @Override
        public void openTutorial() { tutorial.start(); }

        @Override
        public void openPanelEditor() {
            if (tutorial.active()) { feedback("atomchat.tutorial.preview_only", false); return; }
            if (panelEditor != null) return;
            panelEditor = new com.atom.chat.ui.PanelEditor(AtomChatConfig.get(), key -> Component.translatable(key).getString(),
                    panelX(), panelY(), panelWidth(), panelHeight(),
                    ScreenMetrics.vw(minecraft.getWindow()), ScreenMetrics.vh(minecraft.getWindow()));
        }

        @Override
        public void openNotificationHudEditor() {
            openHudEditor(false);
        }

        @Override
        public void openChatHudEditor() {
            openHudEditor(true);
        }

        private void openHudEditor(boolean chat) {
            tutorial.suspendForChild();
            minecraft.gui.setScreen(new com.atom.chat.notification.NotificationHudEditorScreen(AtomChatScreen.this,tutorial::resumeFromChild,tutorial::reset,chat));
        }


        @Override
        public NativeDialogBridge dialogs() {
            return dialogBridge;
        }

        @Override
        public void feedback(String key, boolean success) {
            AtomChatScreen.this.feedback(key, success);
        }

        @Override
        public void resetHistoryWindows() {
            AtomChatScreen.this.resetHistoryWindows();
        }

        @Override
        public UiLayout layout() {
            return AtomChatScreen.this.layout();
        }

        @Override
        public UiLayout listLayout() {
            return AtomChatScreen.this.listLayout();
        }
    });

    /**
     * The pushed settings sub-page (D15b): its scroll state, the per-chip memory
     * it keeps, its frame and the inline numeric editor of its integer sliders.
     * The shell draws and routes modals above the animated page bodies.
     */
    private final SettingsDetailPage settingsDetailPage = new SettingsDetailPage(new SettingsDetailPage.Host() {
        @Override
        public SettingsSectionPage sectionPage() {
            return settingsSectionPage;
        }

        @Override
        public ScrollSyncService scrollSync() {
            return scrollSync;
        }

        @Override
        public UiLayout detailLayout() {
            return AtomChatScreen.this.detailLayout();
        }

        @Override
        public int accent() {
            return AtomChatScreen.this.accent();
        }

        @Override
        public float toVirtualX(double guiX) {
            return AtomChatScreen.this.toVirtualX(guiX);
        }

        @Override
        public float toVirtualY(double guiY) {
            return AtomChatScreen.this.toVirtualY(guiY);
        }

    });

    {
        // Role row: vanilla 1.21.1 only syncs the local player's own permission
        // level; other players stay unknown (row hidden) until a server
        // companion can answer for them.
        profilePage.setRoleResolver(profileWiring.roleResolver());
    }

    /** Picks a custom avatar off-thread; the cropper opens on the render side. */
    private void pickAvatarFile() {
        settingsActions.pickAvatarFile();
    }

    /**
     * Picks a profile banner off-thread and crops it to the banner card's
     * aspect before storing; the crop result lands via
     * {@link ImageCropper.Callback#onConfirm} on the render thread, like every
     * other store write.
     */
    private void pickBannerFile() {
        settingsActions.pickBannerFile();
    }

    /** Root-page mouse coordinates in virtual UI space, for card hover rendering. */
    private float rootMouseX;
    private float rootMouseY;

    private final SkiaGraphics graphics = new SkiaGraphics();
    private boolean feedbackOpened;
    private final com.atom.chat.fun.ChatEffectPresentation chatEffects =
            new com.atom.chat.fun.ChatEffectPresentation((message, partner) -> !this.closing &&
                    (partner == null ? topPage() == AppPage.WORLD_CHAT && this.worldFeed.accepts(message)
                            : topPage() == AppPage.PRIVATE_CHAT && partner.equals(activePrivateTarget())));
    private final String originalChatText;

    private final com.atom.chat.compat.ForeignChatPointer foreignPointer =
            new com.atom.chat.compat.ForeignChatPointer();

    private final ChatEditor.Session editors = new ChatEditor.Session();
    private final ChatEditor.Host editorHost = new ChatEditor.Host() {
        public int accent(){return AtomChatScreen.this.accent();}
        public String text() { return composer.text(); }
        public int caret() { return composer.caretIndex(); }
        public int anchor() { return input.highlightPos; }
        public boolean focused() { return composer.focused() && composer.fieldFocused(); }
        public void focus(boolean value) {
            if (value) composer.focus();
            else { composer.setFocused(false); input.setFocused(false); }
        }
        public void update(String text, int caret, int anchor) {
            composer.setText(text);
            int length = composer.text().length();
            composer.moveCaretTo(Math.max(0,Math.min(length,caret)));
            input.setHighlightPos(Math.max(0,Math.min(length,anchor)));
        }
        public void submit() { sendMessage(composer.text()); }
    };
    private ChatEditor activeEditor() {
        if (!editors.temporary() && !ChatEditor.FACTORIES.hasEdits()) return editors.current(null);
        return editors.current(!closing && !tutorial.active() && isWorldChatPage() && !isPrivateReadOnly()
                && !composerTools.searching() && !quickPhrasePanel.isEditing() && input != null ? topNav() : null);
    }
    private boolean editorPointer(ChatEditor.Phase phase, float x, float y) {
        return activeEditor() != null && editors.pointer(editorHost,phase,x,y);
    }
    private boolean canUseCompletions() {
        if (activeEditor() != null) return false;
        return !tutorial.active() && !closing && isWorldChatPage() && !imagePreview.isActive() && !imageCropper.isActive()
                && !colorPicker.isActive() && !settingsSectionPage.confirmation().isActive() && !composerTools.active()
                && !isPrivateReadOnly() && !emojiPanel.isOpen() && (!quickPhrasePanel.isOpen() || quickPhrasePanel.isEditing());
    }

    private final com.atom.chat.ui.input.CompletionInput completionInput = new com.atom.chat.ui.input.CompletionInput(
            new com.atom.chat.ui.input.CompletionInput.Host() {
        public boolean available() { return canUseCompletions(); }
        public boolean click(double x,double y,int button) { return suggestorWiring.mouseClicked((int)x,(int)y,button); }
        public boolean scroll(double x,double y,double amount) { return suggestorWiring.mouseScrolled(x,y,amount); }
        public boolean key(int key,int scan,int modifiers) { return suggestorWiring.keyPressed(key,scan,modifiers); }
    });

    private boolean canUseForeignChatUi() {
        // The page entrance overlay is draw-only decoration: the arriving page
        // is complete and interactive from its first frame, so the foreign-chat
        // probes never wait for a nav clock (there is none left to wait for).
        return canRenderForeignChatUi() && !PanelOpenMotion.animating(panelProgress, closing);
    }

    private boolean canRenderForeignChatUi() {
        return !tutorial.active() && !closing && isWorldChatPage()
                && !imagePreview.isActive() && !imageCropper.isActive() && !colorPicker.isActive() && !composerTools.active() && !settingsSectionPage.confirmation().isActive()
                && !contextMenu.hasMessageMenu() && !contextMenu.hasPlayerCardMenu()
                && !emojiPanel.isOpen() && !quickPhrasePanel.isOpen();
    }

    private boolean foreignChatUiHovered(double x, double y) {
        if (!canUseForeignChatUi()) return false;
        if (suggestorWiring.hovered(x, y)) return true;
        if (com.atom.chat.compat.QuarkEmotesCompat.hovered(this.renderables, x, y)) return true;
        for (var child : children()) {
            if (child != input && child.isMouseOver(x, y)) return true;
        }
        return false;
    }

    private boolean pointerFocused = true;
    private final ComposerIme composerIme = new ComposerIme();

    private void syncPointerFocus() {
        boolean focused = minecraft.isWindowActive();
        if (pointerFocused && !focused) {
            cancelScreenPointer();
            composerIme.updateFocus(minecraft, input, false);
        }
        pointerFocused = focused;
        syncMessagePointerLayer();
    }

    private void syncMessagePointerLayer() {
        if (messageWiring.hasPendingClick() || messageListView.isSelecting()) {
            messageWiring.syncPointerLayer(messageListView, messagePointerCovered()
                    || tutorial.active() || emojiPanel.isOpen() || quickPhrasePanel.isOpen());
        }
    }

    private void cancelScreenPointer() {
        foreignPointer.cancelForReinit();
        gate.cancelPointer(0);
        gate.cancelPointer(1);
        gate.cancelPointer(2);
    }

    private void cancelTransitionPointer(int button) {
        foreignPointer.cancel(button);
        if (button != 0) return;
        imagePreview.endDrag();
        imageCropper.endDrag();
        colorPicker.endDrag();
        settingsSectionPage.cancelPointer();
        bottomTabBar.setPressedTab(-1);
        primitives.setButtonHeld(-1);
        messageListView.setLoadEarlierPressed(false);
        scrollSync.releaseJumpLatest();
        messageWiring.takePending();
        messageWiring.clearMoved();
        if (messageListView.isSelecting()) messageListView.endSelection();
        composerPointer.setDragging(false);
        scrollSync.worldScroll().endDrag();
        scrollSync.detailScroll().endDrag();
        scrollSync.rootScroll().endDrag();
    }

    private InputHandler foreignChatUiInput() {
        return new InputHandler() {
            @Override public boolean onClick(double x, double y, int button) {
                boolean available = canUseForeignChatUi();
                boolean covered = available && suggestorWiring.hovered(x, y);
                if (!available) return false;
                if (covered) return suggestorWiring.mouseClicked((int) x, (int) y, button);
                for (var child : children()) {
                    if (child != input && child.isMouseOver(x, y) && child.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(SdlScreenInput.nativeButton(button), 0)), false)) {
                        foreignPointer.capture(button, child);
                        setFocused(child);
                        return true;
                    }
                }
                // Quark's NotButton polls the raw button state in render(), so
                // keep this screen alive until its original renderable sees it.
                if (com.atom.chat.compat.QuarkEmotesCompat.hovered(renderables, x, y)) {
                    foreignPointer.captureRaw(button);
                    return true;
                }
                return false;
            }

            @Override public boolean onScroll(double x, double y, double horizontal, double vertical) {
                if (!canUseForeignChatUi() || suggestorWiring.hovered(x, y)) return false;
                for (var child : children()) {
                    if (child != input && child.isMouseOver(x, y) && child.mouseScrolled(x, y, horizontal, vertical)) return true;
                }
                return false;
            }
        };
    }

    private InputHandler outsidePanelInput() {
        return new com.atom.chat.ui.input.OutsidePanelInput(new com.atom.chat.ui.input.OutsidePanelInput.Host() {
            public UiLayout.Rect panelRect() { return layout().rect(); }
            public boolean panelContains(float x, float y) { return panelRect().contains(x, y); }
            public boolean dismissalAllowed() {
                return panelEditor == null && !colorPicker.isActive() && !imagePreview.isActive()
                        && !imageCropper.isActive() && !settingsSectionPage.confirmation().isActive();
            }
            public float toPanelSpaceX(double x) { return ScreenMetrics.toVirtualX(minecraft.getWindow(), x); }
            public float toPanelSpaceY(double y) { return ScreenMetrics.toVirtualY(minecraft.getWindow(), y); }
            public void requestClose() { AtomChatScreen.this.requestClose(); }
            public boolean floatingUiAt(double x, double y) {
                return isWorldChatPage() && !imagePreview.isActive() && !imageCropper.isActive()
                        && !colorPicker.isActive() && suggestorWiring.hovered(x, y);
            }
            public boolean clickFloatingUi(double x, double y, int button) {
                return isWorldChatPage() && !imagePreview.isActive() && !imageCropper.isActive()
                        && !colorPicker.isActive() && suggestorWiring.mouseClicked((int) x, (int) y, button);
            }
        });
    }
    private final com.atom.chat.ui.ClickRipples clickRipples = new com.atom.chat.ui.ClickRipples();

    private final com.atom.chat.tools.ComposerTools composerTools = new com.atom.chat.tools.ComposerTools(
            new com.atom.chat.tools.ComposerTools.Host() {
        public UiLayout layout() { return AtomChatScreen.this.layout(); }
        public float x(double x) { return toVirtualX(x); }
        public float y(double y) { return toVirtualY(y); }
        public boolean chatVisible() { return isWorldChatPage(); }
        public String tr(String key) { return AtomChatScreen.tr(key); }
        public String clipboard() { return minecraft.keyboardHandler.getClipboard(); }
        public java.util.List<PlayerRef> onlinePlayers() {
            if (minecraft.getConnection() == null) return java.util.List.of();
            return minecraft.getConnection().getOnlinePlayers().stream().map(p -> PlayerRef.of(p.getProfile().id(), p.getProfile().name())).toList();
        }
        public void mention(PlayerRef player) { composer.insert("@" + player.realName() + " "); }
        public boolean canMentionAll() {
            return minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_MODERATOR)
                    && !com.atom.chat.onboarding.TutorialSandbox.active();
        }
        public void mentionAll() {
            if (!com.atom.chat.net.MentionAllClient.send()) feedback("atomchat.tools.mention_all.unavailable");
        }
        public String composerText() { return composer.text(); }
        public void insertExtensionText(String text) { composer.insert(text); }
        public void submitExtensionDraft() {
            if (!canUseExtensionButtons()) return;
            if (quickPhrasePanel.isEditing()) endPhraseEdit(true);
            else sendMessage(composer.text());
        }
        public void openExtensionPage(String pageId) {
            if (NavigationUi.page(pageId) != null) pushNav(NavPage.addonDetail(pageId));
        }
        public boolean canUseExtensionButtons() {
            return minecraft.gui.screen() == AtomChatScreen.this && chatVisible() && !isPrivateReadOnly();
        }
        public int composerCaret() { return composer.caretIndex(); }
        public void setComposerText(String text) { composer.setText(text); }
        public void moveComposerCaret(int caret) { composer.moveCaretTo(caret); }
        public void focusComposer() { composer.focus(); }
        public void temporary(ChatEditor editor) { editors.begin(topNav(),editor); }
        public void warning(String title,String body,String remember,String confirm,java.util.function.Consumer<Boolean> accept) {
            var owner=topNav();
            var dialog=settingsSectionPage.confirmation();
            if(dialog.isActive()){editors.close();return;}
            dialog.openConsent(tr(title),tr(body),tr(remember),tr("atomchat.config.cancel"),tr(confirm),
                rememberChoice->{if(!closing && owner.equals(topNav())) accept.accept(rememberChoice);else editors.close();},editors::close);
        }
        public Object searchScope() { return topNav(); }
        public java.util.List<ChatMessage> searchMessages() { return messageWiring.messagesForNav(topNav()); }
        public boolean revealSearchMessage(ChatMessage message) {
            return revealSearchMessage(message, false);
        }

        @Override
        public boolean revealSearchMessage(ChatMessage message, boolean wheel) {
            return notificationJump.revealSearchMessage(message, layout(), messageListView, historyFold, wheel);
        }
        public void highlightSearchMessage(ChatMessage message) { messageListView.highlight(message); }
        public void feedback(String key) { AtomChatScreen.this.feedback(key, false); }
        public void pressTool() {
            primitives.pressButton(0); primitives.setButtonHeld(0); composer.focus();
            com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
        }
        public void releaseTool() { primitives.setButtonHeld(-1); }
        public void pickImage() { if (!isPrivateReadOnly()) pickAndUploadImage(); }
        public void shareLocation() {
            if (!mayShareCard()) return;
            sendShareCard(com.atom.chat.card.BuiltInCardAdapter.fromPlayerLocation(minecraft));
        }
        public void shareHeldItem() {
            if (!mayShareCard() || minecraft.player == null) return;
            var held = minecraft.player.getMainHandItem();
            if (held.isEmpty()) {
                feedback("atomchat.card.no_held_item");
                return;
            }
            sendShareCard(com.atom.chat.card.BuiltInCardAdapter.fromItemStack(held, tr("atomchat.tools.share_item")));
        }
        private boolean mayShareCard() {
            if (isPrivateReadOnly()) return false;
            if (activePrivateTarget() != null) {
                feedback("atomchat.card.public_only");
                return false;
            }
            return true;
        }
        private void sendShareCard(com.atom.chat.api.card.ShareCard card) {
            if (card != null && com.atom.chat.net.CardCompanionClient.shareFromClient(card))
                AtomChatScreen.this.feedback("atomchat.card.shared", true);
        }
        public void dismissOtherPopups() { emojiPanel.close(); closePhrasePanel(); contextMenu.close(); dismissSuggestor(); }
    });

    /**
     * Ordered input routing (D23a). Priority (first registered wins): closing
     * guard, tutorial, confirmation, modals, server config, panel editing handles, completion, foreign chat UI, outside-panel close, borrowed text editor keys, composer tools, pushed-subpage Esc, screen Esc,
     * root pages, world chat. New interactive features register a handler
     * instead of inserting branches into the former if-else chains.
     *
     * <p>The gate holds this chain and owns the one rule that decides whether a
     * pointer event reaches it at all — swallowed whole while the panel
     * animates, because hit tests run on the settled layout while the panel is
     * drawn mid-transform. It also owns the deliberate asymmetry (the keyboard
     * is not gated); see InputGate. The registration table stays here, on the
     * gate itself: its entries are this screen's own handler classes, and a
     * second chain would leave the gate's own one empty.</p>
     */
    private final InputGate gate = new InputGate(new InputGate.Host() {
        @Override public void cancelPointer(int button) {
            cancelTransitionPointer(button);
        }
        @Override
        public boolean panelAnimating() {
            // Only the panel open/close transform stays gated (the
            // interruptibility contract, completed in unit E2): a running
            // ZOOM/SLIDE page/tab switch is a draw-only overlay whose
            // transforms never move the hit-tested layout, so a click
            // mid-flight re-arms or lands instead of being swallowed — and the
            // settings chip crossfade is decorative too (a mid-fade chip click
            // re-arms the crossfade from the drawn state). The open/close
            // transform is the one real geometry/hit-test divergence.
            return PanelOpenMotion.animating(panelProgress, closing);
        }
    })
            .add(new ClosingStateInput())
            .add(tutorial)
            .add(new com.atom.chat.ui.ConfirmationInput(settingsSectionPage::confirmation,
                    this::toVirtualX, this::toVirtualY, () -> minecraft.keyboardHandler.getClipboard(),
                    value -> minecraft.keyboardHandler.setClipboard(value)))
            .add(new ModalInput())
            .add(serverConfigInput())
            .add(panelEditorInput())
            .add(completionInput)
            .add(foreignChatUiInput())
            .add(outsidePanelInput())
            .add(borrowedTextInput())
            .add(composerTools)
            .add(settingsDetailPage.numberEditInput())
            .add(new BannerInput())
            .add(new ScreenEscInput())
            .add(new RootPageInput())
            .add(new WorldChatInput());
    /**
     * Message list presentation: rendering, entrance animation, text selection
     * and hit geometry. The screen keeps the navigation-level scroll
     * controllers and all input-side interaction state; every value the view
     * needs from the screen is wired through the Host below.
     */
    /**
     * The message list's wiring (D22): what the list asks the screen for, the
     * messages a page owns, the click/drag coexistence flow and the hover span.
     * The span type stays a parameter — the mapping layer's record carries a
     * Minecraft style, and keeping it out of the domain is what lets the flow be
     * tested without one. Nothing here reads the navigation stack's top page: each
     * side of a transition asks for its own list, exactly like the scroll
     * controllers.
     */
    private final MessageListWiring<ClickableSpan> messageWiring =
            new MessageListWiring<>(new MessageListWiring.Host<ClickableSpan>() {
        @Override
        public java.util.UUID ownUuid() {
            return minecraft.player != null ? minecraft.player.getUUID() : null;
        }

        @Override
        public String ownName() {
            return AtomChatScreen.this.ownName();
        }

        @Override
        public String messageSenderName(ChatMessage message) {
            return AtomChatScreen.this.messageSenderName(message);
        }

        @Override
        public long openStart() {
            return AtomChatScreen.this.openStart;
        }

        @Override
        public java.util.List<ChatMessage> worldSnapshot() {
            return ChatStore.get().snapshot();
        }

        @Override
        public java.util.List<ChatMessage> privateMessages(PlayerRef target) {
            return PrivateChatStore.messages(target);
        }

        @Override
        public WorldFeedFilter worldFeed() {
            return worldFeed;
        }

        @Override
        public ClickableSpan clickableSpanAt(float vmx, float vmy) {
            return layout().list.contains(vmx, vmy) ? messageListView.clickableSpanAt(vmx, vmy).orElse(null) : null;
        }

        @Override
        public boolean sameClick(ClickableSpan pressed, ClickableSpan released) {
            return pressed.sameClick(released);
        }

        @Override
        public boolean hasClickEvent(ClickableSpan span) {
            return span.style().getClickEvent() != null || span.style().getInsertion() != null;
        }
    });

    private final MessageListView messageListView = new MessageListView(messageWiring.viewHost(), this::uiDensity);
    /**
     * Emoji / kaomoji / emote panel: state, geometry and rendering live in the
     * panel class; the screen only supplies composer side effects (insert
     * text, send sticker, open the picker).
     */

    /**
     * The emoji panel's wiring (D17): the three screen-side effects its host needs,
     * plus the add slot's picker. This screen builds the panel with the wiring's
     * host and hands the panel back through the wiring's own port; the two
     * press-clearing lines the picker opens with stay here (they run synchronously
     * and without touching window focus, while D14's bridge is a hop plus a focus —
     * a different shape; see the D17 report).
     */
    private final EmojiWiring emojiWiring = new EmojiWiring(new EmojiWiring.Host() {
        @Override
        public EmojiPanel panel() {
            return emojiPanel;
        }

        @Override
        public void appendToComposer(String text) {
            composer.append(text);
        }

        @Override
        public void uploadSticker(Path file) {
            uploadAndAppend(file);
        }

        @Override
        public void execute(Runnable task) {
            minecraft.execute(task);
        }

        @Override
        public void suspendAutoIconify() {
            dialogBridge.suppressAutoIconify();
        }

        @Override
        public void restoreAutoIconify() {
            dialogBridge.restoreAutoIconify();
        }

        @Override
        public void refocusWindow() {
            dialogBridge.refocusWindow();
        }
    });
    private ChatMessage reactionTarget;
    private final EmojiPanel emojiPanel = new EmojiPanel(emojiWiring.panelHost());

    /**
     * Quick phrases above the composer. Tapping one inserts it into the input
     * and closes the panel — the phrase can still be edited before sending.
     */
    /**
     * The composer's own surface (D21a): the text the shared field holds, the focus
     * flag, the caret and the wrap/height geometry. Every call it makes on the
     * hidden field is one method of {@link ComposerInput.Field} — that port is what
     * makes the 256 cap, the focus order, the wrap cache and the caret mapping
     * testable without a game, and this screen stays its only implementation. The
     * per-frame focus read-back and the read-only blur stay separate calls, because
     * they sit in the frame where they always did.
     */
    private final ComposerInput composer = new ComposerInput(new ComposerInput.Host() {
        @Override
        public UiLayout layout() {
            return AtomChatScreen.this.layout();
        }

        @Override
        public ScrollController currentScroll() {
            return AtomChatScreen.this.currentScroll();
        }

        @Override
        public float frameDt() {
            return frameDt;
        }

        @Override
        public int clampInt(int value, int lo, int hi) {
            return Mth.clamp(value, lo, hi);
        }
    }, new ComposerInput.Field() {
        @Override
        public boolean present() {
            return input != null;
        }

        @Override
        public String text() {
            return input.getValue();
        }

        @Override
        public void setText(String text) {
            input.setValue(text);
        }

        @Override
        public int caretPosition() {
            return input.getCursorPosition();
        }

        @Override
        public boolean focused() {
            return input.isFocused();
        }

        @Override
        public void setScreenFocus() {
            setFocused(input);
        }

        @Override
        public void fieldFocus() {
            input.setFocused(true);
        }

        @Override
        public void fieldFocusGuarded() {
            if (input != null) {
                input.setFocused(true);
            }
        }

        @Override
        public void fieldBlur() {
            input.setFocused(false);
        }

        @Override
        public void moveCaretTo(int pos) {
            input.moveCursorTo(pos, false);
        }
    });

    private final QuickPhrasePanel quickPhrasePanel = new QuickPhrasePanel(composer::append, this::accent);

    /**
     * The quick-phrase borrow (D16): the parked composer text, the add/edit
     * lifecycle and what each panel action does to the screen. The composer is
     * shared (D21 owns it, D18 borrows it too), so the domain keeps the parking
     * ticket and this screen hands it the panel, D21's reads/writes, the focus
     * and caret steps, and D24's read-only test.
     */
    private final QuickPhraseWiring quickPhraseWiring = new QuickPhraseWiring(new QuickPhraseWiring.Host() {
        @Override
        public QuickPhrasePanel panel() {
            return quickPhrasePanel;
        }

        @Override
        public String composerText() {
            return composer.text();
        }

        @Override
        public void setComposerText(String text) {
            composer.setText(text);
        }

        @Override
        public void appendToComposer(String text) {
            composer.append(text);
        }

        @Override
        public void focusComposer() {
            composer.focus();
        }

        @Override
        public void caretToEnd() {
            composer.caretToEnd();
        }

        @Override
        public boolean privateReadOnly() {
            return isPrivateReadOnly();
        }
    });

    /**
     * Per-conversation history fold depth (world="", private=PlayerRef.key()).
     * Not remembered across screen instances: closing the panel forgets how far
     * a conversation was unfolded, matching the public scroll reset. The state
     * and the reveal compensation live in {@link HistoryFoldStore}; the wrappers
     * below are the only entry points this shell keeps.
     */
    private final HistoryFoldStore historyFold = new HistoryFoldStore();
    /**
     * Notification banners, the jump behind their clicks and the action-feedback
     * queue (D7). Every fact and side effect it needs from another domain goes
     * through a port: this screen is itself D24's nav port (its own
     * {@link #topPage}, {@link #activePrivateTarget}, {@link #openPrivateChat}
     * and {@link #openWorldChat}), while D11's per-page scroll controllers (over
     * D22's feed) and D21's composer are the two ports wired below. The layout,
     * the message list view, the modal and read-only facts and the panel-space
     * pointer are passed in per call; the leak probe and the language lookup go
     * in as this screen's own functions, so the service keeps the exact
     * measurement and copy the old code used.
     */
    private final NotificationJumpService notificationJump = new NotificationJumpService(
            this,
            new NotificationJumpService.ScrollPort() {
                @Override
                public List<ChatMessage> currentMessages() {
                    return messageWiring.messagesForNav(topNav());
                }

                @Override
                public ScrollController currentScroll() {
                    return scrollForNav(topNav());
                }
            },
            new NotificationJumpService.ComposerFocusPort() {
                @Override
                public boolean composerPresent() {
                    return input != null;
                }

                @Override
                public void focusComposer() {
                    composer.focus();
                }
            },
            CanvasLeakWatch::probe,
            AtomChatScreen::tr);
    /**
     * The command/mention suggestion popup (D8): the anchored suggestor, the
     * anchors it opens at, its render hook and the three input priorities it
     * owns. The wiring holds the suggestor; this screen hands it the facts it
     * reads — D21's one composer field, D10's layout and density, and the
     * window's GUI scale.
     */
    private final SuggestorWiring suggestorWiring = new SuggestorWiring(new SuggestorWiring.Host() {
        @Override
        public EditBox input() {
            return input;
        }

        @Override
        public UiLayout layout() {
            return AtomChatScreen.this.layout();
        }

        @Override
        public double density() {
            return uiDensity();
        }

        @Override
        public double scaleFactor() {
            return minecraft.getWindow().getGuiScale();
        }
    });
    /**
     * Drawing primitives and theme tokens (D9): the composer's icon row, the
     * inline SVG icon set, the ARGB blend the hover washes use and the
     * press/hover state that row is drawn from. The buttons read three facts
     * off this screen — the frame clock and whether the emoji / quick-phrase
     * panel is open — and nothing else; geometry, the pointer and its
     * conversion stay with the shell.
     */
    private final DrawPrimitives primitives = new DrawPrimitives(new DrawPrimitives.Host() {
        @Override
        public float frameDt() {
            return frameDt;
        }

        @Override
        public boolean toolPanelOpen() { return composerTools.active(); }

        @Override
        public boolean emojiPanelOpen() {
            return emojiPanel.isOpen();
        }

        @Override
        public boolean phrasePanelOpen() {
            return quickPhrasePanel.isOpen();
        }
    });
    /**
     * Scroll state, its scrollbar and the jump-to-latest pill (D11). The service
     * owns the four controllers and the pill's spring/hover/fade; this screen
     * hands it the frame clock, where the nav stack is (D24) and the drawing
     * primitives (D9). The wrappers below are the only entry points this shell
     * keeps, and the controllers it hands out are the same instances the pages
     * draw with.
     */
    private final ScrollSyncService scrollSync = new ScrollSyncService(new ScrollSyncService.Host() {
        @Override
        public long frameDt() {
            return frameDt;
        }

        @Override
        public AppPage topPage() {
            return AtomChatScreen.this.topPage();
        }

        @Override
        public PlayerRef activePrivateTarget() {
            return AtomChatScreen.this.activePrivateTarget();
        }

        @Override
        public DrawPrimitives primitives() {
            return primitives;
        }
    });
    /**
     * The image upload chain and the save-image path (D12): server-hosted media
     * with the external host behind it, the CICode it drops into the draft, and
     * the placeholder-hint state that goes with it. The pipeline owns the
     * uploader and the hint (D21 reads the hint back every frame); this screen
     * hands it the render-thread hop — its own client handle, never
     * MinecraftClient.getInstance() (D3's precedent) — D21's two composer
     * calls, D7's toast and D14's save dialog.
     */
    private final ImageUploadPipeline uploadPipeline =
            new ImageUploadPipeline(new ImageUploadPipeline.Host() {
                @Override
                public Minecraft client() {
                    return minecraft;
                }

                @Override
                public boolean composerEmpty() {
                    return composer.text().isEmpty();
                }

                @Override
                public void appendToComposer(String text) {
                    if (!composerTools.appendToParkedDraft(text)) composer.append(text);
                }

                @Override public boolean active() { return minecraft != null && minecraft.gui.screen() == AtomChatScreen.this; }

                @Override
                public ImageUploadPipeline.DraftTarget captureDraft() {
                    var ticket = DraftSessionStore.attachments().reserve(topNav());
                    if (ticket == null) return null;
                    return new ImageUploadPipeline.DraftTarget() {
                        public ImageUploadPipeline.AppendResult append(String code) {
                            if (!ticket.complete(code)) return ImageUploadPipeline.AppendResult.STALE;
                            flushUploadedAttachments();
                            return ticket.pending() ? ImageUploadPipeline.AppendResult.DEFERRED
                                    : ImageUploadPipeline.AppendResult.DELIVERED;
                        }
                        public void cancel() { ticket.cancel(); }
                    };
                }

                @Override
                public void toast(String key, boolean success) {
                    feedback(key, success);
                }

                @Override
                public Path pickSavePath(String suggestedName) {
                    Path target = FilePicker.pickSavePath(suggestedName,
                            AtomChatScreen.this::suppressAutoIconify, AtomChatScreen.this::restoreAutoIconify);
                    refocusWindow();
                    return target;
                }
            }, AtomChatScreen::tr);

    /**
     * File drops and clipboard pastes (D13): the window-wide drop callback's
     * lifetime and the two entry points that turn external bytes into an upload.
     * The domain owns the native slot and the clipboard read (both replaceable
     * offline); this screen hands it its own client handle — the window the
     * callback is installed on, never MinecraftClient.getInstance(), D3's
     * precedent — D24's page test and D12's uploader.
     */
    private final DragDropPasteUpload dragDropPaste =
            new DragDropPasteUpload(new DragDropPasteUpload.Host() {

                @Override
                public boolean worldChatPage() {
                    return isWorldChatPage() && !composerTools.searching();
                }

                @Override
                public ImageUploadPipeline uploads() {
                    return uploadPipeline;
                }
            });

    /**
     * The window plumbing every native picker needs (D14): suspend SDL's
     * auto-iconify while a dialog owns input, hand focus back when it closes,
     * and the clipboard write the menus report with. The bridge owns the
     * pairing, the clear-then-focus order and the "false, never throw" clipboard
     * contract; this screen hands it its own client handle — never
     * MinecraftClient.getInstance(), D3's precedent.
     */
    private final NativeDialogBridge dialogBridge = new NativeDialogBridge(new NativeDialogBridge.Host() {
        @Override
        public Minecraft client() {
            return minecraft;
        }
    });
    /**
     * Composer drafts per page, and the shared field they are loaded into. The
     * draft text lives in {@link DraftStore}; the port below is this shell's half
     * of it (the EditBox itself belongs to D21) — see {@link DraftStore.ComposerTextPort}
     * for why a missing composer is passed through as null rather than "".
     */
    private DraftStore draftStore;
    /** Connection-session token captured with the shared draft store. */
    private long draftGeneration;
    private final DraftStore.ComposerTextPort composerText = new DraftStore.ComposerTextPort() {
        @Override
        public String get() {
            return composer.text();
        }

        @Override
        public void set(String text) {
            if (input != null) {
                input.setValue(text);
            }
        }

        @Override
        public void moveCursorToStart() {
            if (input != null) {
                input.moveCursorToStart(false);
            }
        }
    };
    /**
     * Reply bar state per conversation ("" = public feed), keyed like
     * {@link HistoryFoldStore}'s windows. The bar belongs to a page, not to the screen, so the
     * state lives in {@link ReplySlotStore} (moved out of the screen); the four
     * wrappers below are the only entry points this shell keeps.
     */
    private final ReplySlotStore replySlots = new ReplySlotStore();
    /**
     * The send path (D3). Every fact and every side effect it needs from another
     * domain goes through this Host: D24's stack top, D1's reply slots, D21's
     * composer, D11's scroll controller, and the screen's own client handle —
     * the last one deliberately as a getter, so the pipeline sees the same
     * pre-{@code init()} null the old code saw.
     */
    private final SendPipeline sendPipeline = new SendPipeline(new SendPipeline.Host() {
        @Override
        public Minecraft client() {
            return minecraft;
        }

        @Override
        public NavPage topNav() {
            return navStack.topNav();
        }

        @Override
        public ReplySlotStore replySlots() {
            return replySlots;
        }

        @Override
        public void clearComposer() {
            composer.setText("");
        }

        @Override
        public void focusComposer() {
            composer.setFocused(true);
        }

        @Override
        public void stickToBottom() {
            currentScroll().stickToBottom();
        }

        @Override
        public boolean closeAfterSend() {
            return AtomChatConfig.get().closeAfterSend;
        }

        @Override
        public void requestClose() {
            AtomChatScreen.this.requestClose();
        }
    });

    /**
     * The right-click menu (D19a): its three modes, its animation state and its
     * drawing. The whole geometry — row count included — lives in
     * {@link ContextMenuController}, so this screen's two hit tests and the two
     * draw sites below all measure the same box; {@code M} is this screen's row
     * identity, carried so the "same row again closes" toggle still compares the
     * message itself. The menu's target crosses as a neutral subject, because the
     * message type's chat component is spelled differently per mapping.
     */
    private final ContextMenuController<ChatMessage> contextMenu =
            new ContextMenuController<>(new ContextMenuController.Host() {
        @Override public java.util.function.Supplier<String> visibleMessageBody(Object row) {
            if (!(row instanceof ChatMessage message)) return null;
            var page = topNav();
            return com.atom.chat.ui.MessageMenuActions.visibleBody(message, () ->
                    !closing && topNav() == page && messageListView.hasVisibleMessage(message)
                            && messageWiring.messagesForNav(page).contains(message));
        }
        @Override public boolean copyVisibleBody(String text) {
            boolean copied = copyToClipboard(text);
            feedback("atomchat.feedback.copied", copied);
            return copied;
        }
        @Override public boolean canReact(Object row) {
            return row instanceof ChatMessage message && com.atom.chat.reaction.ReactionClient.available(message);
        }
        @Override
        public String label(String key) {
            return tr(key);
        }

        @Override
        public boolean isPlayerOnline(PlayerRef player) {
            return contextActions.isOnlinePlayer(player);
        }

        @Override
        public UiLayout.Rect panelRect() {
            return layout().rect();
        }

        @Override
        public float frameDt() {
            return frameDt;
        }

        @Override
        public void drawIcon(Canvas canvas, io.github.humbleui.skija.Path icon, float cx, float cy,
                             float size, int color) {
            drawIconCentered(canvas, icon, cx, cy, size, color);
        }
    });

    /** The menu's neutral view of a message row: sender, image row, identity. */
    private static ContextMenuController.Subject<ChatMessage> menuSubjectOf(ChatMessage msg, boolean avatar) {
        return msg == null ? null
                : ContextMenuController.Subject.of(
                        msg.isIdentityUnknown() ? null : PlayerRef.of(msg.getSenderUuid(), msg.getProfileName()),
                        Cicodes.extractImageUrl(msg.getRawText()) != null, msg,
                        !avatar && AtomChatConfig.get().shareCardsEnabled
                                ? com.atom.chat.api.card.ItemCardActions.visible(msg.getCard()) : java.util.List.of());
    }

    /**
     * What a menu row does (D19b): the avatar menu's four actions, the player
     * card's three, the teleport command and the shared online test. The tab list
     * crosses as neutral facts (so the matching rule is testable and this screen
     * stays the only place that reads the tab list), the teleport probe stays here
     * because it needs the client object, and a message crosses as
     * {@link ContextMenuActions.MessageFacts} — the message type's chat component
     * is spelled differently per mapping.
     */
    private final ContextMenuActions contextActions = new ContextMenuActions(new ContextMenuActions.Host() {
        @Override
        public java.util.List<ContextMenuActions.OnlinePlayer> onlinePlayers() {
            if (minecraft == null || minecraft.getConnection() == null) {
                return java.util.List.of();
            }
            java.util.List<ContextMenuActions.OnlinePlayer> out = new java.util.ArrayList<>();
            for (PlayerInfo entry : minecraft.getConnection().getOnlinePlayers()) {
                out.add(ContextMenuActions.OnlinePlayer.of(entry.getProfile().id(),
                        entry.getProfile().name()));
            }
            return out;
        }

        @Override
        public boolean hasLocalPlayer() {
            return minecraft.player != null;
        }

        @Override
        public String teleportCommand() {
            // auto: probe the server command tree, fall back on failure replies.
            return TeleportCommands.commandFor(minecraft, AtomChatConfig.get().teleportCommandMode);
        }

        @Override
        public void sendCommand(String command) {
            minecraft.player.connection.sendCommand(command);
        }

        @Override
        public void appendToComposer(String text) {
            composer.append(text);
        }

        @Override
        public void privateChatWith(PlayerRef player) {
            AtomChatScreen.this.openPrivateChat(player);
        }

        @Override
        public void profileDetailFor(PlayerRef player) {
            AtomChatScreen.this.openProfileDetail(player);
        }

        @Override
        public PlayerRef currentOrLastPlayer() {
            return contextMenu.currentOrLastPlayer();
        }
    });

    /** The actions' neutral view of a message row (D19b): both names resolved here. */
    private static ContextMenuActions.MessageFacts menuMessageOf(ChatMessage msg) {
        return msg == null ? null
                : ContextMenuActions.MessageFacts.of(msg.getSenderUuid(), msg.getProfileName(),
                        msg.getSenderName(), msg.isOwn(), msg.isSystem());
    }
    // Root tab bar (D24b-1). The bar is the screen's: it draws, hit-tests and
    // tweens its own capsule (the deleted root-tab clock of the old
    // two-page choreography is gone — the capsule and the arriving page's
    // entrance overlay are independent animations now).
    private final BottomTabBar bottomTabBar = new BottomTabBar();
    private final ExtensionPages extensionPages = new ExtensionPages(new AddonPageContext());

    private final class AddonPageContext implements NavigationUi.Context {
        public String translate(String key) { return tr(key); }
        public int foregroundColor() { return textPrimary(); }
        public void drawLabel(Canvas canvas, String text, float x, float baselineY) {
            SkiaFontRenderer.drawText(canvas, FontManager.font(UiTokens.FONT_BODY), text, x, baselineY, textPrimary());
        }
        public void open(String pageId) {
            if (NavigationUi.page(pageId) != null) pushNav(NavPage.addonDetail(pageId));
        }
        public void back() { popPage(); }
    }
    private final com.atom.chat.ui.BottomChromeTransition bottomChrome = new com.atom.chat.ui.BottomChromeTransition();
    private Boolean navigationComposerFocus;
    private float pointerGuiX, pointerGuiY;
    private final com.atom.chat.render.CardBackdrop.WallpaperCache wallpaperGlass =
            new com.atom.chat.render.CardBackdrop.WallpaperCache();
    private long animationContextId;
    private Object animationWorld;


    /**
     * Public-feed view filter (all / system only / players only), cycled by the
     * header button. View-only: storage, unread counts and previews always see
     * the unfiltered feed. A fresh screen instance starts at ALL, so closing
     * and reopening the panel resets it by construction.
     */
    private final WorldFeedFilter worldFeed = new WorldFeedFilter();
    /** Hover wash behind the header filter button (world chat only). */
    private float filterButtonHover;
    private float settingsResetHover;
    /** Hover washes for the emoji panel tab strip (owned by {@link EmojiPanel}). */

    // Panel and HUD share a bounded timeline; page transitions remain independent.
    /** Truth3 诊断热键：F6；备用 Ctrl+Shift+F6，见交付报告。 */
    private static final int TRUTH3_KEY_F6 = InputConstants.KEY_F6;
    /** Slack around the panel in the fade layer, so bezel/shadow are not clipped. */
    private static final float LAYER_CHROME = 32.0F;
    private final long openStart = System.currentTimeMillis();
    private boolean closing;
    private List<ChatMessage> exitMessages;
    private UiLayout exitLayout;
    /** Last painted progress, shared by panel geometry, blur and HUD. */
    private float panelProgress = 0.0F;

    public float shortcutVisibility() { return Animations.enabled() ? 1F - PanelOpenMotion.fade(panelMotion.value(System.nanoTime())) : 0F; }
    /** Monotonic open/close timeline; page transitions keep their own clock. */
    private final com.atom.chat.ui.PanelTimeline panelMotion = new com.atom.chat.ui.PanelTimeline();
    private boolean blurDrawnThisFrame;

    // Per-frame animation state (smooth hover/popup transitions)
    private long frameDt = 16;
    private long lastFrameMs = System.currentTimeMillis();

    /**
     * The nav stack's port (D24a). One method per step the controller cannot take
     * itself, each a one-line call into the domain that already owns it: D1 reply
     * slots, D2 drafts, D11 scroll, D15 settings, D18 signature and subject, D19
     * online check, D21 composer, D25 transient bus — plus the two transition
     * state machines the shell still owns (D24b), asked for rather than moved.
     *
     * <p>The names are deliberately unlike this screen's own method names: the
     * source guards locate members by first textual occurrence, so a port that
     * borrowed one of them would capture the guard's anchor.
     */
    private final NavStackController.Host navHost = new NavStackController.Host() {
        @Override public void closeChannelFeed() { conversationListPage.channelFeed().close(); }
        @Override public void cancelPointerGesture() {
            avatarWiring.settlePendingAvatarClick(0, true);
            cancelScreenPointer();
        }
        @Override public boolean allowBackNavigation() {
            if (topPage() != AppPage.SERVER_CONFIG || serverConfigPage == null) return true;
            serverConfigPage.leave(settingsSectionPage.confirmation());
            return false;
        }

        @Override
        public boolean signatureEditLive() {
            return profilePage.isSignatureEditing();
        }

        @Override
        public void abortSignatureEdit() {
            profilePage.endSignatureEdit(false);
        }

        @Override
        public void persistCurrentDraft() {
            if (isWorldChatPage()) {
                navigationComposerFocus = composer.fieldFocused();
                if (input != null) input.setFocused(false);
                composer.setFocused(false);
                dismissSuggestor();
            }
            saveCurrentDraft();
        }

        @Override
        public void syncReplySlot() {
            AtomChatScreen.this.syncReplySlot();
        }

        @Override
        public void persistPrivateDraft(PlayerRef target, String text) {
            savePrivateDraft(target, text);
        }

        @Override
        public void adoptDraft(PlayerRef target) {
            loadDraft(target);
        }

        @Override
        public void adoptWorldDraft() {
            loadWorldDraft();
        }

        @Override
        public String composerTextNow() {
            return composer.text();
        }

        @Override
        public void armReplyFor(NavPage page) {
            loadReplyFor(page);
            if (isWorldChatPage() && navigationComposerFocus != null) {
                boolean restore = navigationComposerFocus;
                navigationComposerFocus = null;
                if (restore) composer.focusGuarded();
                else {
                    composer.setFocused(false);
                    if (input != null) input.setFocused(false);
                }
            }
        }

        @Override
        public void clearWorldScroll() {
            scrollSync.worldScroll().reset();
            // The list's entrance stagger arms at frame time from the
            // composite's arrival event, not here: a page re-enters on every
            // arrival, not only on this hook.
        }

        @Override
        public void clearDetailScroll() {
            scrollSync.detailScroll().reset();
        }

        @Override
        public void clearRootScroll() {
            scrollSync.rootScroll().reset();
        }

        @Override
        public void clearSettingsPageState() {
            resetSettingsUi();
            // The rows' entrance arms at frame time from the composite's
            // arrival event — a section switch re-stamps it too.
        }

        @Override
        public void clearTransientWorldUi() {
            resetTransientWorldUi();
        }

        @Override
        public boolean isPlayerOnline(PlayerRef target) {
            return contextActions.isOnlinePlayer(target);
        }

        @Override
        public void dropProfileSubject() {
            profilePage.resetSubject();
        }

        @Override
        public String copy(String key) {
            return tr(key);
        }

        @Override
        public void selectTabNow(AppPage root) {
            // The bar tweens its own capsule; motion off snaps inside
            // setSelectedIndex.
            bottomTabBar.setSelectedIndex(BottomTabBar.rootIndex(root));
        }

        @Override
        public void selectTabNow(NavPage root) {
            if (root.page().isAddon()) bottomTabBar.setSelectedIndex(BottomTabBar.rootIndex(root));
            else selectTabNow(root.page());
        }

        @Override
        public void initializeSelectedTab(NavPage root) {
            bottomTabBar.setSelectedImmediate(BottomTabBar.rootIndex(root));
        }
    };
    /**
     * The one holder of the nav stack. Built in the constructor, where every field
     * the port above reads is already initialised; the screen keeps one delegating
     * method per query and per cascade, so {@code PageHost} and
     * {@code NotificationJumpService.NavPort} stay implemented here and every
     * existing call site (this screen's own, and the pages handed {@code this})
     * is untouched.
     */
    private com.atom.chat.config.ServerConfigPage serverConfigPage;
    public com.atom.chat.config.ServerConfigPage serverConfigPage() { return serverConfigPage; }
    private com.atom.chat.ui.input.InputHandler serverConfigInput() {
        return new com.atom.chat.ui.input.InputHandler() {
            private boolean active() { return topPage() == AppPage.SERVER_CONFIG && serverConfigPage != null; }
            @Override public ClickTarget clickTarget(double x, double y, int button) {
                if (!active()) return null;
                float mx = toVirtualX(x), my = toVirtualY(y);
                if (button == 0 && headerChrome.isVisibleBackButtonHit(mx, my)) return backTarget();
                return serverConfigPage.clickTarget(mx, my, button);
            }
            public boolean onClick(double x, double y, int button) {
                return active() && serverConfigPage.click(toVirtualX(x), toVirtualY(y), button);
            }
            public boolean onKey(int key, int scan, int modifiers) {
                if (!active()) return false;
                if (key == 256) popPage(); else serverConfigPage.key(key, modifiers);
                return true;
            }
            public boolean onChar(char chr, int modifiers) { return active() && serverConfigPage.character(chr); }
            public boolean onScroll(double x, double y, double horizontal, double vertical) {
                return active() && serverConfigPage.scroll(toVirtualX(x), toVirtualY(y), vertical);
            }
            public boolean onRelease(double x, double y, int button) { if (!active()) return false; serverConfigPage.release(); return true; }
            public boolean onDrag(double x,double y,int button,double dx,double dy){return active() && serverConfigPage.drag(toVirtualX(x),toVirtualY(y));}
        };
    }
    public void closeServerConfig() {
        if (topPage() != AppPage.SERVER_CONFIG) return;
        cancelPublicAvatarPick();
        serverConfigPage = null;
        composite.navigationDirection(true);
        navStack.popPage();
    }
    public void openServerConfig(com.atom.chat.config.ServerConfigPage page) {
        closing = false;
        if (serverConfigPage != page) cancelPublicAvatarPick();
        serverConfigPage = page;
        page.bindConfirmation(settingsSectionPage.confirmation());
        page.bindNavigationDirection(composite::navigationDirection);
        if (topPage() == AppPage.SERVER_CONFIG) return;
        if (topPage() != AppPage.WORLD_CHAT && topPage() != AppPage.PRIVATE_CHAT) openWorldChat();
        pushPage(AppPage.SERVER_CONFIG);
    }

    private final NavStackController navStack;

    public AtomChatScreen(String originalChatText) {
        this(originalChatText, AtomChatOpenMode.DIRECT_WORLD);
    }

    public AtomChatScreen(String originalChatText, AtomChatOpenMode mode) {
        super(originalChatText, false);
        // First-open budget: claimed once per process; debug=off makes this a
        // single CAS with no clock read, no allocation and no output.
        FirstOpenBudget.beginFirstOpen(AtomChatConfig.get().debug);
        this.originalChatText = originalChatText;
        // The client watcher publishes hand edits even when the screen remains open.
        panelProgress = com.atom.chat.ui.PanelCloseOverlay.INSTANCE.takeProgress(Minecraft.getInstance().level, System.nanoTime());
        panelMotion.snapTo(panelProgress);
        this.draftGeneration = DraftSessionStore.generation();
        this.draftStore = AtomChatConfig.get().retainDraftOnClose
                ? DraftSessionStore.current() : new DraftStore();
        draftStore.seedWorld(originalChatText);
        // The stack, its queries and the three cascades live in the controller
        // (D24a), loading included: one screen opening replays the saved stack
        // (the AtomChat key) or pushes the public feed (the vanilla chat key),
        // and lands the tab bar and the two active stores on the top page.
        this.navStack = new NavStackController(navHost, mode == AtomChatOpenMode.RESTORE);
    }

    public AtomChatScreen withSettingsPage(String pageId) {
        if (pageId != null && NavigationUi.page(pageId) != null) {
            switchRoot(AppPage.SETTINGS);
            pushNav(NavPage.addonDetail(pageId));
        }
        return this;
    }

    private NavPage topNav() {
        return navStack.topNav();
    }

    @Override
    public AppPage topPage() {
        return navStack.topPage();
    }

    private boolean isPrivateReadOnly() {
        return navStack.isPrivateReadOnly();
    }

    /**
     * {@link #isPrivateReadOnly()} for one nav page. A transition composites two
     * pages in the same frame, so the check must never read whatever happens to
     * sit on top of the stack while the other page is drawn.
     */
    private boolean isPrivateReadOnlyFor(NavPage page) {
        return navStack.isPrivateReadOnlyFor(page);
    }

    /** Composer hint of a read-only private page, from that page's partner. */
    private String readOnlyHintForNav(NavPage page) {
        return navStack.readOnlyHintForNav(page);
    }

    @Override
    public PlayerRef activePrivateTarget() {
        return navStack.activePrivateTarget();
    }

    /**
     * Detail chat pages (public world or a private conversation) share the whole
     * composer/message-list UI. The method name is kept for historical call
     * sites but also covers PRIVATE_CHAT.
     */
    private boolean isWorldChatPage() {
        return navStack.isWorldChatPage();
    }

    private boolean isVanillaChatKey(int physicalKey) {
        return minecraft != null && minecraft.options.keyChat.matches(new KeyEvent(physicalKey, 0, 0));
    }

    /** Filter button: the back button's recipe, one slot to its right. */

    /**
     * The header's own chrome (D20): the back button's rect and hover, the fixed
     * header a pushed page draws, and every title the bar can carry. The back
     * button's rect is read back from here by the shell's header renders, and the
     * hover spring is stepped here by both the settled frame and the pushed
     * header — one value, the same positions as before.
     */
    private final HeaderChrome headerChrome = new HeaderChrome(new HeaderChrome.Host() {
        @Override
        public String label(String key) {
            return "atomchat.config.title".equals(key)&&serverConfigPage!=null?serverConfigPage.title():tr(key);
        }

        @Override
        public String activePrivateName() {
            return activePrivateTarget() == null ? null : activePrivateTarget().realName();
        }

        @Override
        public UiLayout.Rect headerRect() {
            return layout().header;
        }

        @Override
        public UiLayout.Rect pushedHeaderRect() {
            return detailLayout().header;
        }

        @Override
        public float frameDt() {
            return frameDt;
        }

        @Override
        public int textPrimary() {
            return AtomChatScreen.this.textPrimary();
        }
    });
    /**
     * The arrival composite (D24b-2a, one-stamp semantics): the stamp and the
     * entrance overlay live there; the screen contributes the
     * page identity and the arriving page's two draws — the same body dispatch
     * and header the settled frame had, now the only draws there are.
     */
    private final PageTransitionComposite composite = new PageTransitionComposite(new ScreenTransitionHost());
    private final com.atom.chat.ui.ThemeReveal themeReveal = settingsSectionPage.connectThemeReveal(composite::paintedBodyRect);
    private Canvas pageFrameCanvas;

    private final class ScreenTransitionHost implements PageTransitionComposite.Host {
        @Override
        public NavPage topNav() {
            return navStack.topNav();
        }

        @Override
        public void drawArrivingBody(Canvas canvas, UiLayout layout, int mouseX, int mouseY) {
            // Page pictures can outlive a frame's atlas. The direct paint already
            // borrows it within the current frame.
            if (canvas != pageFrameCanvas && (isWorldChatPage() || topPage() == AppPage.PRIVATE_CHAT)) {
                com.atom.chat.render.ItemIconRenderer.recordOwned(graphics.requireSurface(),
                        () -> paintArrivingBody(canvas, layout, mouseX, mouseY));
            } else {
                paintArrivingBody(canvas, layout, mouseX, mouseY);
            }
        }

        private void paintArrivingBody(Canvas canvas, UiLayout layout, int mouseX, int mouseY) {
            switch (topPage()) {
                case CHAT_LIST, PROFILE, SETTINGS -> drawRootBody(canvas, mouseX, mouseY, topPage());
                case ADDON_ROOT -> drawRootBody(canvas, mouseX, mouseY, topPage());
                case ADDON_DETAIL -> drawExtensionDetail(canvas, mouseX, mouseY);
                case SERVER_CONFIG -> drawServerConfigBody(canvas, mouseX, mouseY);
                case SETTINGS_SECTION -> drawSettingsSection(canvas, mouseX, mouseY, topNav().section());
                case PROFILE_DETAIL -> drawProfileDetail(canvas, mouseX, mouseY);
                default -> drawChatPageBody(canvas, layout, mouseX, mouseY, chatPageViewFor(topNav()));
            }
        }

        @Override
        public void drawArrivingHeader(Canvas canvas, UiLayout layout, int mouseX, int mouseY,
                                       float vmx, float vmy) {
            NavPage nav = topNav();
            Boolean online = nav.page() == AppPage.PRIVATE_CHAT ? contextActions.isOnlinePlayer(nav.target()) : null;
            headerChrome.drawNavigationHeader(canvas, layout.header, nav, vmx, vmy, online,
                    headerActionFor(nav), UiStagger.frameTimeMillis());
            if (nav.page() == AppPage.SETTINGS_SECTION) drawSettingsFixedChrome(canvas, vmx, vmy);
            if (nav.page() == AppPage.SERVER_CONFIG) drawServerConfigFixedChrome(canvas, vmx, vmy);
        }

        /**
         * The settings section and the profile detail are card lists:
         * they run the per-item stagger themselves, so the whole-page
         * envelope is skipped. The chat pages keep the envelope — their
         * message stack is not an item list to stagger.
         */
        @Override
        public boolean arrivalStaggersSurfaces() {
            return false;
        }
        @Override public float bodyClipTop(UiLayout layout) { return stationaryChromeBottom(); }
        @Override public int bodyVariant() {
            return topPage() == AppPage.SETTINGS_SECTION
                    ? settingsSectionPage.activeChipIndex(topNav().section()) : topPage()==AppPage.SERVER_CONFIG&&serverConfigPage!=null?serverConfigPage.bodyVariant():0;
        }
    }
    private UiLayout.Rect filterButton() {
        return headerChrome.adjacentButton();
    }

    private boolean isFilterButtonHit(float vmx, float vmy) {
        return filterButton().contains(vmx, vmy);
    }

    /** Cycles the feed filter and drops a selection that may span hidden rows. */
    private void cycleWorldFilter() {
        worldFeed.cycle();
        messageListView.clearSelection();
    }

    /**
     * Header action for the page a header is titled with: the feed filter on
     * the world chat only. Funnel = nothing filtered (plain text colour);
     * speaker/person = system/players only, tinted accent so the active filter
     * reads at a glance (same language as the emoji button when its panel is
     * open).
     */
    private ShellHeader.HeaderAction headerActionFor(NavPage page) {
        // The filter's state, icons and tint live in WorldFeedFilter; the button's
        // rect and hover wash are header chrome and stay here (D20).
        if (page.page() == AppPage.SETTINGS_SECTION && page.section() != null
                && settingsSectionPage.canResetActiveTab(page.section())) {
            return new ShellHeader.HeaderAction(headerChrome.adjacentButton(), settingsResetHover,
                    com.atom.chat.ui.EditorActionIcons.RESTORE, textPrimary());
        }
        return worldFeed.headerActionFor(page, filterButton(), filterButtonHover);
    }

    @Override
    public void pushPage(AppPage page) {
        pushNav(NavPage.of(page));
    }

    /** Pushes the public world chat (used by the root Public card). */
    public void openWorldChat() {
        pushPage(AppPage.WORLD_CHAT);
    }

    /** Pushes a private conversation page from a root player card. */
    public void openPrivateChat(PlayerRef target) {
        pushNav(NavPage.privateChat(target));
    }

    /** Pushes a settings sub-page from the settings home tile grid. */
    @Override
    public void openSettingsSection(SettingsSection section) {
        pushNav(NavPage.settingsSection(section));
    }

    private void pushNav(NavPage page) {
        composite.navigationDirection(false);
        navStack.pushNav(page);
                com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
    }

    @Override
    public void popPage() {
        composite.navigationDirection(true);
        navStack.popPage();
                com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
    }

    /** Applies a pending pop and restores the page underneath it. */
    private void popNow() {
        composite.navigationDirection(true);
        navStack.popNow();
    }

    /**
     * Clears the transient state of a settings sub-page when leaving it. The
     * three-part cleanup and the chip memory live in {@link SettingsDetailPage}
     * (D15b); this shell keeps the entry point the navigation paths call.
     */
    private void resetSettingsUi() {
        settingsDetailPage.resetSettingsUi();
    }

        /** Opens another player's profile as a pushed detail page. */
    public void openProfileDetail(PlayerRef player) {
        avatarWiring.openProfileDetail(player);
    }

    /** Opens the profile detail for a message's sender (avatar single click). */
    private void openProfileFor(ChatMessage msg) {
        avatarWiring.openProfileFor(factsOf(msg));
    }

    /**
     * The domain's neutral view of a message row. The message type itself is
     * spelled differently per mapping ({@code Component} vs {@code Text}), so the
     * shared layer never sees it — this screen converts, per click.
     */
    private static AvatarClickWiring.MessageFacts factsOf(ChatMessage msg) {
        return msg == null || msg.isIdentityUnknown() ? null
                : AvatarClickWiring.MessageFacts.of(msg.getSenderUuid(), msg.getProfileName(),
                        msg.getSenderName(), msg.isOwn(), msg.isSystem());
    }

    /** Opens the profile detail for a message's sender (avatar single click). */

    @Override
    public void switchRoot(AppPage root) {
        composite.navigationDirection(root.isRoot() && topPage().isRoot() && BottomTabBar.rootIndex(root) < BottomTabBar.rootIndex(topNav()));
        navStack.switchRoot(root);
                com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
    }

    private void switchRoot(NavPage root) {
        if (!root.page().isAddon()) {
            switchRoot(root.page());
            return;
        }
        composite.navigationDirection(topNav().isRoot() && BottomTabBar.rootIndex(root) < BottomTabBar.rootIndex(topNav()));
        navStack.switchRoot(root);
    }

    private ScrollController currentScroll() {
        return scrollSync.currentScroll();
    }

    private ScrollController scrollForNav(NavPage page) {
        return scrollSync.scrollForNav(page);
    }

    /**
     * Composer text of one page. The hidden EditBox is a single instance, so
     * only the page that currently owns it ({@link #ownsInputField}) may read it
     * live; every other page draws its own saved draft. This is what lets a
     * transition draw the leaving and the arriving composer side by side without
     * showing the same text twice.
     */
    private String draftForNav(NavPage page) {
        return draftStore.draftForNav(page, ownsInputField(page), composerText);
    }

    /**
     * True while the shared EditBox holds {@code page}'s draft. Push and pop load
     * the arriving page's draft into the field, so during a nav the field belongs
     * to the page on top of the stack — the destination on a push, the page being
     * left on a pop — and to the arriving page once the nav settles.
     */
    private boolean ownsInputField(NavPage page) {
        NavPage top = navStack.topNav();
        return top != null && top.equals(page);
    }

    /** Persists the armed reply to the page that is currently open. A page that
     *  is not a chat page has no reply bar to persist. */
    private void syncReplySlot() {
        replySlots.syncReplySlot(topPage(), topNav());
    }

    /** Arms {@code page}'s saved reply, so the live field belongs to that page. */
    private void loadReplyFor(NavPage page) {
        replySlots.loadReplyFor(page);
    }

    /** Armed reply of a page: the live field when it owns the composer, else its slot. */
    private ChatMessage replyForNav(NavPage page) {
        return replySlots.replyForNav(page, ownsInputField(page));
    }

    /**
     * True while a reply bar is on screen. Both pages of a nav share one layout,
     * so either side's armed reply must reserve the row — otherwise the other
     * side's bar would be painted into the zero-height rect
     * {@code UiLayout.of} leaves at the panel origin when {@code replyH == 0}.
     */
    private boolean replyBarVisible() {
        return replySlots.replyBarVisible(topNav());
    }

    /** Fold window for a conversation, created on first view and kept across in-place growth. */
    private HistoryWindow historyWindowForNav(NavPage page, int total) {
        return historyFold.historyWindowForNav(page, total);
    }

    /** Forgets every conversation's fold depth (world switch, history clear, disconnect). */
    private void resetHistoryWindows() {
        historyFold.resetHistoryWindows();
    }

    /**
     * Reveals one more batch when the button was clicked this frame, then
     * scrolls by exactly the height the reveal inserted above the row that was
     * topmost, so the previously visible content does not jump.
     */
    private void applyLoadEarlierRequest(NavPage page, List<ChatMessage> messages, HistoryWindow window,
                                         UiLayout.Rect list, ScrollController scroll) {
        historyFold.applyLoadEarlierRequest(page, messages, window, list, scroll, messageListView);
    }

    /** Persists the hidden EditBox draft to the page that is currently open. */
    private void saveCurrentDraft() {
        composerTools.close();
        boolean retain = AtomChatConfig.get().retainDraftOnClose;
        long savedGeneration = DraftSessionStore.saveForScreen(draftStore, topPage(),
                activePrivateTarget(), composerText, retain, draftGeneration);
        if (savedGeneration >= 0L) {
            draftGeneration = savedGeneration;
        }
    }

    private void savePrivateDraft(PlayerRef target, String text) {
        draftStore.savePrivateDraft(target, text);
    }

    private void loadDraft(PlayerRef target) {
        draftStore.loadDraft(target, composerText);
    }

    private void loadWorldDraft() {
        draftStore.loadWorldDraft(composerText);
    }

    /**
     * Clears world-chat-only ephemeral UI before navigating back to a root page,
     * so it cannot reappear when the world page is opened again. The chat draft
     * is preserved, but the message-list scroll state is reset so reopening the
     * channel starts fresh at the bottom.
     */
    private void resetTransientWorldUi() {
        scrollSync.worldScroll().reset();
        resetHistoryWindows();
        contextMenu.resetTransient();
        reactionTarget = null;
        emojiPanel.resetTransient();
        endPhraseEdit(false);
        quickPhrasePanel.resetTransient();
        replySlots.clearAll();
        messageListView.clearSelection();
        messageWiring.clearClick();
        dismissSuggestor();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        checkExternalChanges();
        syncPointerFocus();
        syncNativeMessages();
        rememberPointer(mouseX, mouseY);
        // First-open attribution: how long the first render() call takes.
        // The clock lives in the budget so the screen stays free of nanoTime.
        long firstDrawStart = FirstOpenBudget.markDrawStart();
        if (!AtomChatConfig.get().enabled) {
            FirstOpenBudget.abort();
            this.minecraft.gui.setScreen(null);
            return;
        }
        if (animationWorld != minecraft.level) {
            wallpaperGlass.close();
            themeReveal.resetContext();
            composite.reset(); bottomChrome.reset(); animationWorld = minecraft.level;
        }
        themeReveal.beginFrame();
        if (themeReveal.painting()) {
            if (closing || topPage() != AppPage.SETTINGS_SECTION || !Animations.enabled()) {
                themeReveal.close();
            } else if (themeReveal.active()) {
                var window = minecraft.getWindow();
                themeReveal.advance(System.nanoTime(), new UiLayout.Rect(ScreenMetrics.panelX(window),
                        ScreenMetrics.panelY(window), ScreenMetrics.panelWidth(window), ScreenMetrics.panelHeight(window)),
                        ScreenMetrics.uiDensity(window));
            }
        }
        com.atom.chat.wallpaper.WallpaperPresets.viewport((int)Math.ceil(panelWidth()*uiDensity()), (int)Math.ceil(panelHeight()*uiDensity()), System.currentTimeMillis());
        composite.deviceDensity(uiDensity());
        long pageFrameMs = System.currentTimeMillis();
        // Resolve the delayed avatar click before stamping and drawing the arriving page.
        avatarWiring.settlePendingAvatarClick(pageFrameMs, closing);
        composite.beginFrame(pageFrameMs);
        if (composite.needsCompaction()) {
            graphics.withContext(contextOwner -> {
                syncAnimationContext(io.github.humbleui.skija.impl.Native.getPtr(contextOwner));
                composite.compact(contextOwner);
                return null;
            });
        }
        // One monotonic clock drives the panel and its complementary HUD hint.
        long nowNanos = System.nanoTime();
        // Truth3: 独立帧间隔采样器 + 配置灌入。放在 drawPanel 之前、与其完全解耦，
        // 因此 C 档（不调用 drawPanel）仍出数。复用入口已取的 nowNanos，不额外取时钟。
        com.atom.chat.diagnostics.Truth3Probe probe = com.atom.chat.diagnostics.Truth3Probe.get();
        com.atom.chat.config.AtomChatConfig truth3Cfg = com.atom.chat.config.AtomChatConfig.get();
        String modeSwitch = probe.configure(truth3Cfg.debug, truth3Cfg.diagnosticRenderMode);
        if (modeSwitch != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", modeSwitch);
        String frameProbe = probe.onRenderFrame(nowNanos);
        if (frameProbe != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", frameProbe);
        // [Mode-D] blur_cadence 刷新率统计行：仅 debug=on 且 D 档输出；其余档
        // cadenceLine() 直接返回 null，产品默认（debug=off）零调用、零开销。
        if (truth3Cfg.debug) {
            String cadence = probe.cadenceLine();
            if (cadence != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", cadence);
        }
        // Sample elapsed time directly: hitches do not change the motion duration.
        panelMotion.target(closing ? 0.0F : 1.0F, nowNanos, Animations.enabled());
        panelProgress = panelMotion.value(nowNanos);
        boolean panelSettled = PanelOpenMotion.settled(panelProgress, closing);
        // Closing is cut at 6% left: past that the panel is a subpixel sliver
        // and the exponential tail would only delay setScreen(null) (see
        // PANEL_CLOSE_TAU_MS for why the close runs a shorter tau at all).
        if (PanelOpenMotion.closeDue(panelProgress, closing)) {
            FirstOpenBudget.abort();
            this.minecraft.gui.setScreen(null);
            return;
        }
        // The blur pre-pass is raw GL and must run before Skia paints the panel.
        // Load the shader first so drawPanel knows whether it may use the
        // translucent tint or must keep the solid fallback. The actual draw
        // result is tracked in blurDrawnThisFrame so a silent shader no-op can
        // never strip the solid background again.
        blurDrawnThisFrame = false;
        boolean blurWanted = AtomChatConfig.get().effectiveBlurEnabled() && !WallpaperStore.isSet();
        if (blurWanted) {
            long blurInitBudget = FirstOpenBudget.active() ? System.nanoTime() : 0L;
            PanelBlurRenderer.ensureLoaded();
            if (blurInitBudget != 0L) FirstOpenBudget.addBlurInit(System.nanoTime() - blurInitBudget);
        }

        graphics.checkFrameBufferId();
        // [Mode-D] D 档（Muonium 时序策略）：画面板 + 玻璃，背景采集/模糊按 30Hz 单调时间限频。
        // 非刷新帧复用上一代结果纹理；首次进入 D 时 blurRefreshDue 强制刷新一次，renderReuse
        // 内还有二级降级。A/B/C 档不进入 D 分支（reusePrevFrame 恒 false），A 路径一字不动。
        // 三条档位共用同一次 capture 推导：PanelShellWiringSourceTest 断言此处只能有一处
        // blurCapture(，复制第二份会让 capture 与 drawPhone 的变换悄悄漂移。
        com.atom.chat.diagnostics.Truth3Probe truth3Mode = com.atom.chat.diagnostics.Truth3Probe.get();
        boolean blurComposite = truth3Mode.blurComposite();
        Runnable preUi = null;
        if (blurWanted && PanelBlurRenderer.isAvailable()
                && (truth3Mode.blurPrepass() || blurComposite)) {
            // D 档每帧问一次限频（刷新计数与窗口都在 blurRefreshDue 里）；非 D 档不进这一步。
            // 只在面板已稳定（settled）且不在关闭中才复用旧档：开合动画期间 panel 矩形每帧
            // 都在变，复用旧尺寸的结果纹理会把背景拉伸错位（A 档每帧重采，此处必须与之一致）。
            // 动画期照常每帧刷新，D 与 A 的差别因此只落在稳态——正是本实验要测的那一段。
            final boolean resizing = panelEditor != null && panelEditor.resizing();
            final boolean reusePrevFrame = blurComposite && panelSettled && !resizing && !themeReveal.active()
                    && !truth3Mode.blurRefreshDue(nowNanos);
            preUi = () -> {
                try {
                    float strokeWidth = PanelBackground.renderOutlineInset();
                    // The capture rect must be the rect drawPhone paints: the
                    // inset panel rect carried through the same open transform
                    // (zoom around the panel centre, then the slide offset).
                    PanelOpenMotion.PanelRect capture = PanelOpenMotion.blurCapture(
                            panelProgress, AtomChatConfig.get().pageNavStyle,
                            panelX(), panelY(), panelWidth(), panelHeight(), strokeWidth,
                            uiDensity(), this.minecraft.getWindow().getGuiScale());
                    capture = themeReveal.blur(capture, strokeWidth, minecraft.getWindow().getGuiScale());
                    blurDrawnThisFrame = reusePrevFrame
                            ? PanelBlurRenderer.renderReuse(
                            com.atom.chat.render.GuiPose.asMatrix4(context.pose()),
                            capture.x(), capture.y(), capture.w(), capture.h(), capture.radius(),
                            panelProgress, AtomChatConfig.get().effectiveBlurStrength())
                            : PanelBlurRenderer.render(
                            com.atom.chat.render.GuiPose.asMatrix4(context.pose()),
                            capture.x(), capture.y(), capture.w(), capture.h(), capture.radius(),
                            panelProgress, AtomChatConfig.get().effectiveBlurStrength(), resizing);
                } catch (Throwable t) {
                    // One line, one stack trace, then the breaker: isAvailable()
                    // goes false, so the pre-pass is not even built on the next
                    // frame. Before this, a deterministic failure logged a full
                    // stack trace every frame for as long as the panel stayed
                    // open, which is how a real one-line cause turns into an
                    // unreadable log.
                    AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("network", "AtomChat panel blur pre-pass failed, using solid background"), t);
                    PanelBlurRenderer.disable(t.getClass().getSimpleName());
                    blurDrawnThisFrame = false;
                }
            };
        }

        // No super.render: ChatScreen/Screen would draw the vanilla input box and
        // widget chrome; our UI is fully Skia-drawn, the suggestor renders explicitly.
        Runnable blurPreUi = preUi;
        boolean batchVulkanBackdrop = blurPreUi != null && !closing
                && !AtomChatConfig.get().needsSeparateCardBlur(true);
        // Truth3: C 档整帧不调用 drawPanel（只留 MC 本体）；A / B 档照常调用。
        if (com.atom.chat.diagnostics.Truth3Probe.get().drawPanel()) {
            com.atom.chat.render.FrameTail.enqueue(context, () -> graphics.drawPanel(() -> {
                long segmentId = com.atom.chat.diagnostics.FrameSegments.current();
                if (blurPreUi != null) {
                    long started = com.atom.chat.diagnostics.FrameSegments.start(segmentId);
                    try { blurPreUi.run(); } finally { com.atom.chat.diagnostics.FrameSegments.end(segmentId, com.atom.chat.diagnostics.FrameSegments.Stage.BLUR, started); }
                }
                long started = com.atom.chat.diagnostics.FrameSegments.start(segmentId);
                long iconBudget = FirstOpenBudget.active() ? System.nanoTime() : 0L;
                try {
                    preparePanelFonts();
                    com.atom.chat.render.ItemIconRenderer.prepare();
                }
                finally {
                    com.atom.chat.diagnostics.FrameSegments.end(segmentId, com.atom.chat.diagnostics.FrameSegments.Stage.ICONS, started);
                    if (iconBudget != 0L) FirstOpenBudget.addIcons(System.nanoTime() - iconBudget);
                }
            }, uiDensity(), (canvas, worldSnapshot) -> {
                syncAnimationContext(graphics.contextIdentity());
                drawPhone(canvas, graphics.requireSurface(), worldSnapshot, mouseX, mouseY, delta, null);
                if (panelEditor != null && !panelEditorBlocked()) {
                    panelEditor.followPanel(panelX(), panelY(), panelWidth(), panelHeight(),
                            ScreenMetrics.vw(minecraft.getWindow()), ScreenMetrics.vh(minecraft.getWindow()));
                    panelEditor.render(canvas, ScreenMetrics.vw(minecraft.getWindow()), ScreenMetrics.vh(minecraft.getWindow()),
                            ScreenMetrics.toVirtualX(minecraft.getWindow(), mouseX), ScreenMetrics.toVirtualY(minecraft.getWindow(), mouseY), frameDt);
                    if (panelEditor.closed()) { panelEditor.cancel(); panelEditor = null; }
                }
                com.atom.chat.fun.NewYearFireworks.INSTANCE.draw(canvas,
                        ScreenMetrics.vw(minecraft.getWindow()), ScreenMetrics.vh(minecraft.getWindow()),
                        com.atom.chat.fun.ChatEffectPresentation.nowMs());
            }, blurPreUi != null, () -> blurDrawnThisFrame), batchVulkanBackdrop);
        }
        // Keep third-party chat additions in their original GUI coordinates.
        // The inherited input field remains only an IME carrier, never painted.
        if (foreignPointer.hasCapture() && !canUseForeignChatUi()) foreignPointer.cancelForReinit();
        if (canRenderForeignChatUi()) {
            boolean maskPointer = !canUseForeignChatUi() || foreignPointer.hoverMasked(suggestorWiring.hovered(mouseX, mouseY));
            int foreignMouseX = maskPointer ? Integer.MIN_VALUE : mouseX;
            int foreignMouseY = maskPointer ? Integer.MIN_VALUE : mouseY;
            for (var renderable : this.renderables) {
                if (renderable != input) renderable.extractRenderState(context, foreignMouseX, foreignMouseY, delta);
            }
        }
        // The hidden EditBox stays positioned so the IME floating window anchors
        // correctly; its text/cursor are drawn by Skia above. The suggestion popup
        // still renders through the vanilla pipeline on top. Root pages do not
        // show the composer, so none of this may run outside WORLD_CHAT — the
        // one exception is the signature editor, which borrows the field on the
        // profile page and needs the anchor to follow it (the suggestor stays
        // composer-only).
        boolean inputVisible = !closing && !settingsSectionPage.confirmation().isActive()
                && (isWorldChatPage() || profilePage.isSignatureEditing());
        boolean acceptsText = minecraft.isWindowActive() && !closing && !imagePreview.isActive()
                && !imageCropper.isActive()
                && (!settingsSectionPage.confirmation().isActive() || settingsSectionPage.confirmation().namedActive());
        UiLayout.Rect customText = acceptsText ? focusedCustomTextBounds() : null;
        if (customText != null) {
            composerIme.updateFocus(minecraft, this);
            float ratio = uiDensity() / minecraft.getWindow().getGuiScale();
            composerIme.extract(minecraft, context, Math.round(customText.x() * ratio),
                    Math.round(customText.y() * ratio), Math.round(customText.right() * ratio),
                    Math.round(customText.bottom() * ratio));
        } else {
            composerIme.updateFocus(minecraft, input,
                    acceptsText && inputVisible && !isPrivateReadOnly() && !colorPicker.isActive());
        }
        if (inputVisible && input != null) {
            var customEditor = activeEditor();
            if (customEditor == null) composerPointer.positionField(layout());
            else {
                var caret = customEditor.ime(editorHost);
                if (caret != null) composerPointer.positionBorrowedCaret(new UiLayout.Rect(caret.x(),caret.y(),caret.width(),caret.height()));
            }
            composerIme.extract(minecraft, context, input, imeAdvance);
            suggestorWiring.setSuppressed(composerTools.searching() || composerIme.composing());
            suggestorWiring.render(context, mouseX, mouseY, canUseCompletions());
        }



        // Hover tooltips are drawn through the vanilla pipeline after the Skia
        // panel and the suggestion popup so they stay readable on top of both.
        // Whether a span is hovered at all is the domain's answer (D22), and it
        // answers null on a root page so a stale world span cannot show there.
        ClickableSpan hoveredSpan = messageWiring.hoverSpan(isWorldChatPage() && !composerTools.active(),
                toVirtualX(mouseX), toVirtualY(mouseY));
        Style hovered = hoveredSpan != null ? hoveredSpan.style() : null;
        if (hovered == null && isWorldChatPage() && !composerTools.active()
                && !contextMenu.hasMessageMenu() && !contextMenu.hasPlayerCardMenu()
                && !emojiPanel.isOpen() && !quickPhrasePanel.isOpen())
            hovered = messageListView.cardHoverStyleAt(toVirtualX(mouseX), toVirtualY(mouseY));
        if (hovered != null && hovered.getHoverEvent() != null && !foreignChatUiHovered(mouseX, mouseY)
                && !imagePreview.isActive() && !imageCropper.isActive() && !colorPicker.isActive()) {
            context.componentHoverEffect(this.font, hovered, mouseX, mouseY);
        }
        FirstOpenBudget.addFirstDraw(firstDrawStart);
        String firstOpenLine = FirstOpenBudget.endFrame();
        if (firstOpenLine != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", firstOpenLine);
    }

    /**
     * Pushes the decorative-motion flag into every live scroll controller once
     * per frame. The controllers stay pure (no config reads of their own), so
     * the flag has to be handed to them; private controllers are created on
     * demand and therefore have to be refreshed too.
     */
    // SDL must add back exactly the advance subtracted by ComposerPointer.
    private int imeAdvance;

    /**
     * The composer's hidden field and the pointer around it (D21b): the IME
     * anchor, the virtual-point→index hit test, the selection highlight and the
     * drag state. It reads D21a's composer surface and writes nothing back, so the
     * dependency runs one way; every {@code EditBox} call and the IMBlocker bridge
     * sit behind {@link ComposerPointer.Field}, which keeps the anchor arithmetic
     * testable without a game and this screen the only place that knows the field.
     */
    private final ComposerPointer composerPointer = new ComposerPointer(composer,
            new ComposerPointer.Host() {
        public boolean commandModeAllowed() { return !composerTools.searching(); }
        @Override
        public double density() {
            return uiDensity();
        }

        @Override
        public double guiScale() {
            return minecraft.getWindow().getGuiScale();
        }

        @Override
        public int vanillaPrefixWidth(String prefix) {
            imeAdvance = minecraft.font.width(prefix);
            return imeAdvance;
        }

        @Override
        public ProfilePage.SignatureAnchor signatureAnchor() {
            return profilePage.signatureImeAnchor(listLayout(), listScroll().getScrollY());
        }

        @Override
        public int clampInt(int value, int lo, int hi) {
            return Mth.clamp(value, lo, hi);
        }
    }, new ComposerPointer.Field() {
        @Override public Object imeWidget() { return input; }
        @Override public int displayStart() { return input.displayPos; }

        @Override
        public boolean present() {
            return input != null;
        }

        @Override
        public void setFieldX(int x) {
            input.setX(x);
        }

        @Override
        public void setFieldY(int y) {
            input.setY(y);
        }

        @Override
        public void setFieldWidth(int w) {
            input.setWidth(w);
        }

        @Override
        public void setFieldHeight(int h) {
            input.setHeight(h);
        }

        @Override
        public int cursorPosition() {
            return input.getCursorPosition();
        }

        @Override
        public int highlightPosition() {
            return input.highlightPos;
        }

        @Override
        public void setCommandMode(boolean commandMode) {
            com.atom.chat.compat.IMBlockerCompat.setCommandMode(input, commandMode);
        }
    });

    private void syncScrollMotion() {
        scrollSync.syncScrollMotion();
    }

    /** Collapses the suggestion popup and clears the gray ghost suffix. */
    private void dismissSuggestor() {
        suggestorWiring.dismiss();
    }

    /**
     * The typing hint for one nav page: the hint belongs to the page
     * whose composer is drawn, not to whatever is on top of the stack. The
     * decision and the WATUT query live in {@link TypingIndicatorSource};
     * whether the page is read-only is D24's rule
     * ({@link #isPrivateReadOnlyFor}) and goes in as a fact.
     */
    private boolean partnerTypingFor(NavPage page) {
        return TypingIndicatorSource.partnerTypingFor(page, isPrivateReadOnlyFor(page));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // World stays fully visible, same as vanilla chat; the panel provides its own background.
    }

    @Override
    protected void init() {
        ClientHotReload.attach(this, emojiPanel.bindStickerUpload(uploadPipeline::uploadSticker));
        com.atom.chat.chat.NativeMessageSync.listen(nativeDeletionListener);
        tutorial.initialize(com.atom.chat.util.CacheDirs.clientRoot().resolve("onboarding.json"));
        composite.reset();
        bottomChrome.reset();
        com.atom.chat.wallpaper.WallpaperPresets.viewport((int)Math.ceil(panelWidth()*uiDensity()), (int)Math.ceil(panelHeight()*uiDensity()), System.currentTimeMillis());
        com.atom.chat.wallpaper.WallpaperPresets.ensureFirstUse(AtomChatConfig.get());
        String previousText = input != null ? input.getValue() : null;
        super.init();
        String restoredText = previousText != null ? previousText
                : draftStore.draftForNav(topNav(), false, null);
        foreignPointer.cancelForReinit();
        chatEffects.install();
        if (!feedbackOpened) {
            feedbackOpened = true;
            com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.PANEL_OPEN);
        }
        // Route incoming remote pokes to this screen while it is open.
        avatarWiring.poke().install();
        // Swap the vanilla suggestor for our anchored one on the same chat field;
        // ChatScreen's changed listener drives whatever sits in chatInputSuggestor.
        // The popup and its anchors live in the D8 wiring; this shell publishes it
        // into the vanilla field so that listener keeps driving it, and switches
        // the "may this popup be left" flag the way vanilla's own wiring does.
        this.commandSuggestions = suggestorWiring.install(this.minecraft, this, this.minecraft.font);
        input.setValue(restoredText);
        dismissSuggestor();
        this.commandSuggestions.setAllowHiding(false);
        // init() also runs on every resize, hence the guard inside.
        if (com.atom.chat.settings.contract.SettingsContractResources.takeCompatibilityWarning()) {
            String key = "atomchat.feedback.settings_compatibility";
            feedback(key, tr(key, com.atom.chat.compat.AtomLibDependencyCheck.requiredVersion()), false);
        }
    }

    // ---- quick-phrase edit borrows the composer field (the IME carrier) ----

    /**
     * Begins adding or editing a phrase. The read-only guard, committing whatever
     * edit was already running, the parking ticket and the load-focus-caret
     * sequence live in {@link QuickPhraseWiring} (D16); this shell keeps the
     * entry point the panel's own callbacks use.
     */
    private void beginPhraseEdit(int target) {
        quickPhraseWiring.beginPhraseEdit(target);
    }

    /** Ends a phrase add/edit; commit=true saves the field text as the phrase. */
    private void endPhraseEdit(boolean commit) {
        quickPhraseWiring.endPhraseEdit(commit);
    }

    /** Closes the phrase panel; an in-progress edit commits (blur applies). */
    private void closePhrasePanel() {
        quickPhraseWiring.closePhrasePanel();
    }

    /**
     * Turns a panel click into the screen-level side effects. The five action types —
     * including the server rows' read-only insert-then-close — live in
     * {@link QuickPhraseWiring} (D16).
     */
    private void handlePhraseAction(QuickPhrasePanel.Action action) {
        quickPhraseWiring.handlePhraseAction(action);
        if (action.type() != QuickPhrasePanel.Action.NONE) com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
    }

    // The canvas save-stack leak probe -- its debug gate, its leak gate and its
    // log throttle -- lives in CanvasLeakWatch (D25); this screen is one of its
    // two callers.

    /**
     * Banners and action toasts (D7). The draw order — banners painted after the
     * page body, the toast last, both inside the panel layer — lives with
     * {@link NotificationJumpService#drawNotificationBanners}; the modal flag,
     * the layout and the panel-space pointer are this shell's facts.
     */
    private void drawNotificationBanners(Canvas canvas, int mouseX, int mouseY) {
        notificationJump.drawNotificationBanners(canvas,
                imageCropper.isActive() || colorPicker.isActive() || imagePreview.isActive() || settingsSectionPage.confirmation().isActive() || composerTools.active(),
                layout(), toVirtualX(mouseX), toVirtualY(mouseY));
    }

    /**
     * Banner clicks jump to the message behind the notification. Registered
     * after the modals, so a cropper or colour picker still swallows the click
     * while it is open.
     */
    private final class BannerInput implements InputHandler {
        @Override
        public ClickTarget clickTarget(double mouseX, double mouseY, int button) {
            return composerTools.active() ? null : notificationJump.bannerClickTarget(button,
                    toVirtualX(mouseX), toVirtualY(mouseY), isPrivateReadOnly(), layout(), messageListView);
        }
    }

    private void syncAnimationContext(long contextId) {
        if (animationContextId != contextId) {
            wallpaperGlass.close();
            themeReveal.resetContext();
            composite.reset(); bottomChrome.reset(); animationContextId = contextId;
        }
    }

    private void drawPhone(Canvas canvas, io.github.humbleui.skija.Surface target, Image worldSnapshot, int mouseX, int mouseY, float delta, Canvas exitBackground) {
        float x = panelX();
        float y = panelY();
        float progress = panelProgress;
        // The one open transform, shared with the blur pre-pass's capture rect
        // The panel and its blurred backdrop use the same translation.
        float scale = PanelOpenMotion.openScale(progress, AtomChatConfig.get().pageNavStyle);
        var slide = PanelOpenMotion.panelSlide(progress, AtomChatConfig.get().pageNavStyle,
                AtomChatConfig.get().halfScreenMode);
        // Settled state: expApproach snaps to its target, so progress never
        // lingers in [0.999, 1) — past this point the fade is fully opaque and
        // scale/slide are exactly 1/0, so the full-panel layer is pure
        // overdraw and the panel draws directly (same call as the nav branch).
        if (PanelOpenMotion.layerSkippable(PanelOpenMotion.fade(progress), scale)) {
            int probeBefore = canvas.getSaveCount();
            clickRipples.begin(settingsSectionPage.confirmation().isActive() ? settingsSectionPage.confirmation()
                    : imagePreview.isActive() ? imagePreview : imageCropper.isActive() ? imageCropper
                    : colorPicker.isActive() ? colorPicker : this);
            if (themeReveal.painting()) {
                themeReveal.paint(canvas, target, layout().rect(), uiDensity(),
                        layer -> drawPanel(layer, target, x, y, worldSnapshot, mouseX, mouseY, delta, exitBackground, true));
            } else {
                drawPanel(canvas, target, x, y, worldSnapshot, mouseX, mouseY, delta, exitBackground, true);
            }
            drawNotificationBanners(canvas, mouseX, mouseY);
            suggestorWiring.renderSkia(canvas, mouseX, mouseY, canUseCompletions(), frameDt);
            composerTools.render(canvas, toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            if (composerTools.active()) notificationJump.drawActionFeedback(canvas, layout());
            settingsSectionPage.confirmation().render(canvas, layout().rect(), toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            tutorial.render(canvas, layout(), rootLayout(), bottomChrome.paintedRect(), toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            clickRipples.end(canvas, frameDt);
            CanvasLeakWatch.probe("drawPanel+banners", probeBefore, canvas);
            return;
        }
        canvas.save();
        try (Paint layer = new Paint()) {
            // expApproach never overshoots; the clamp keeps the fade safe anyway.
            float fade = PanelOpenMotion.fade(progress);
            layer.setColor(Color.makeARGB((int) (255.0F * fade), 0, 0, 0));
            boolean glass = target != null && AtomChatConfig.get().needsSeparateCardBlur(blurDrawnThisFrame)
                    && (worldSnapshot != null || WallpaperStore.isSet())
                    && (com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan()
                        || com.atom.chat.render.CardBackdrop.preserveFramebufferAlpha(layer));
            // The layer must cover the scaled panel plus its slide excursion
            // (LAYER_CHROME slack for the bezel/shadow), otherwise the fade
            // clips the bezel while the panel is still in flight.
            float cx = x + panelWidth() / 2.0F;
            float cy = y + panelHeight() / 2.0F;
            PanelOpenMotion.LayerRect layerRect = PanelOpenMotion.fadeLayer(progress,
                    AtomChatConfig.get().pageNavStyle, x, y, panelWidth(), panelHeight(), Math.max(LAYER_CHROME, com.atom.chat.render.SoftShadow.panelPad()));
            canvas.saveLayer(Rect.makeXYWH(layerRect.x(), layerRect.y(), layerRect.w(), layerRect.h()),
                    layer);
            // Scale around the panel centre, then slide: the exact transform
            // the capture-rect math above mirrors.
            canvas.translate(cx + slide.x(), cy + slide.y());
            canvas.scale(scale, scale);
            canvas.translate(-cx, -cy);
            // The world snapshot sits inside the saveLayer/transform stack so it
            // fades in with the panel and rides the same motion — no special handling.
            int probeBefore = canvas.getSaveCount();
            clickRipples.begin(settingsSectionPage.confirmation().isActive() ? settingsSectionPage.confirmation()
                    : imagePreview.isActive() ? imagePreview : imageCropper.isActive() ? imageCropper
                    : colorPicker.isActive() ? colorPicker : this);
            drawPanel(canvas, glass ? target : null, x, y, worldSnapshot, mouseX, mouseY, delta, exitBackground, false);
            drawNotificationBanners(canvas, mouseX, mouseY);
            suggestorWiring.renderSkia(canvas, mouseX, mouseY, canUseCompletions(), frameDt);
            composerTools.render(canvas, toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            if (composerTools.active()) notificationJump.drawActionFeedback(canvas, layout());
            settingsSectionPage.confirmation().render(canvas, layout().rect(), toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            tutorial.render(canvas, layout(), rootLayout(), bottomChrome.paintedRect(), toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
            clickRipples.end(canvas, frameDt);
            CanvasLeakWatch.probe("drawPanel+banners", probeBefore, canvas);
            canvas.restore();
        }
        canvas.restore();
    }

    private void requestClose() {
        if (closing) return;
        themeReveal.close();
        closing = true;
        // Freeze draw commands once; teardown and game input resume in this event.
        // No live Screen or mutable page state is retained by the HUD exit.
        var exit = com.atom.chat.ui.PanelCloseOverlay.INSTANCE;
        long captureStart = com.atom.chat.diagnostics.FrameProfile.screenStage("PANEL_EXIT_CAPTURE");
        boolean captured = false;
        try {
            if (Animations.enabled() && panelProgress > 0F && minecraft.level != null) {
                graphics.record(() -> {
                    var visibleItems = new LinkedHashSet<HoverEvent.ShowItem>();
                    preparePanelResources(visibleItems);
                    com.atom.chat.render.ItemIconRenderer.prepareExit(visibleItems);
                }, uiDensity(), (canvas, snapshot) -> {
                    float previous = panelProgress;
                    long previousDt = frameDt;
                    float viewportW = ScreenMetrics.vw(minecraft.getWindow());
                    float viewportH = ScreenMetrics.vh(minecraft.getWindow());
                    boolean cardGlass = AtomChatConfig.get().needsSeparateCardBlur(blurDrawnThisFrame);
                    var cull = Rect.makeWH(viewportW, viewportH);
                    var environment = new com.atom.chat.ui.PanelCloseOverlay.Environment(minecraft.level,
                            graphics.contextIdentity(), (float) uiDensity(), viewportW, viewportH);
                    Picture picture = null, backgroundPicture = null, masks = null;
                    panelProgress = 1F;
                    frameDt = 0;
                    try (var recorder = new io.github.humbleui.skija.PictureRecorder();
                         var backgroundRecorder = cardGlass ? new io.github.humbleui.skija.PictureRecorder() : null) {
                        Canvas recording = recorder.beginRecording(cull);
                        Canvas background = backgroundRecorder == null ? null : backgroundRecorder.beginRecording(cull);
                        masks = com.atom.chat.render.CardBackdrop.recordMasks(cull, cardGlass, () ->
                                com.atom.chat.render.ItemIconRenderer.recordOwned(graphics.requireSurface(), () ->
                                        drawPhone(recording, null, null, (int) pointerGuiX, (int) pointerGuiY, 0F, background)));
                        backgroundPicture = backgroundRecorder == null ? null : backgroundRecorder.finishRecordingAsPicture();
                        picture = recorder.finishRecordingAsPicture();
                        exit.begin(picture, backgroundPicture, masks, layout().rect(), AtomChatConfig.get().pageNavStyle,
                                environment, previous,
                                blurDrawnThisFrame, System.nanoTime());
                        picture = backgroundPicture = masks = null;
                    } finally {
                        panelProgress = previous;
                        frameDt = previousDt;
                        try (var unclaimedPicture = picture; var unclaimedBackground = backgroundPicture;
                             var unclaimedMasks = masks) {
                            // The overlay closes the pictures after ownership has transferred.
                        }
                    }
                });
                captured = true;
            } else exit.clear();
        } catch (RuntimeException | LinkageError failure) {
            exit.clear();
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("render", "Panel exit capture failed"), failure);
        } finally {
            exitMessages = null;
            exitLayout = null;
            com.atom.chat.diagnostics.FrameProfile.screenStageEnd("PANEL_EXIT_CAPTURE", captureStart, captured);
            FirstOpenBudget.abort();
            this.minecraft.gui.setScreen(null);
        }
    }

    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (!tutorial.active() && !closing && !settingsSectionPage.confirmation().isActive()
                && !imageCropper.isActive() && !imagePreview.isActive() && !colorPicker.isActive()) {
            dragDropPaste.onFilesDropped(files);
        }
    }

    @Override
    public void removed() {
        editors.close();
        themeReveal.close();
        composerIme.updateFocus(minecraft, input, false);
        conversationListPage.channelFeed().close();
        cancelScreenPointer();
        com.atom.chat.chat.NativeMessageSync.unlisten(nativeDeletionListener);
        if (panelEditor != null) { panelEditor.cancel(); panelEditor = null; }
        ClientHotReload.detach(this);
        if(!tutorial.suspended())tutorial.reset();
        composite.close();
        com.atom.chat.render.ItemIconRenderer.clearOwnedImages();
        extensionPages.close();
        bottomChrome.close();
        composerTools.close();
        clickRipples.clear();
        settingsSectionPage.closeHistoryContract();
        if (serverConfigPage != null) serverConfigPage.closeHostingContract();
        settingsSectionPage.confirmation().reset();
        com.atom.chat.wallpaper.WallpaperThumbnails.release();
        chatEffects.close();
        avatarWiring.poke().uninstall();
        // Hygiene on screen teardown: release the borrowed field so the parked
        // composer draft state cannot outlive the page that borrowed it.
        if (profilePage.isSignatureEditing()) {
            profilePage.endSignatureEdit(false);
        }
        endPhraseEdit(false);
        saveCurrentDraft();
        if (topPage() == AppPage.PRIVATE_CHAT) {
            PrivateChatStore.clearActive();
        }
        ChatStore.setPublicActive(false);
        if(!tutorial.suspended())AtomChatState.save(navStack.snapshot());
        // Give back the GPU texture the panel blur was sampling.
        wallpaperGlass.close();
        graphics.releaseWorldSnapshot();
        messageListView.dispose();
        // Natives the screen owns: the emote grid's decoded cells and pack
        // icon, and the cropper's decoded bitmap if it was closed mid-crop.
        emojiPanel.dispose();
        cancelPublicAvatarPick();
        imageCropper.release();
        super.removed();
    }

    private void flushUploadedAttachments() {
        if (minecraft == null || minecraft.gui.screen() != this || quickPhrasePanel.isEditing() || profilePage.isSignatureEditing()) return;
        if (!isWorldChatPage() && topPage() != AppPage.PRIVATE_CHAT) return;
        int added = DraftSessionStore.attachments().drain(topNav(), composerTools.draftPort(composerText));
        if (added > 0 && !composerTools.searching()) composer.focus();
    }

    private void drawPanel(Canvas canvas, io.github.humbleui.skija.Surface target, float x, float y, Image worldSnapshot, int mouseX, int mouseY, float delta, Canvas exitBackground, boolean mainTarget) {
        if (com.atom.chat.diagnostics.FrameProfile.enabled()) com.atom.chat.diagnostics.FaultTrace.focus(
                topPage().name(),composer.focused(),composer.fieldFocused(),isPrivateReadOnly(),
                imagePreview.isActive() || imageCropper.isActive() || colorPicker.isActive() || settingsSectionPage.confirmation().isActive(),tutorial.active());
        composer.syncFocusedFromField();
        composer.blurOnReadOnlyPage(isPrivateReadOnly() && !composerTools.searching());
        chatEffects.session();
        long nowMs = System.currentTimeMillis();
        frameDt = PanelOpenMotion.domainFrameDtMs(nowMs, lastFrameMs);
        lastFrameMs = nowMs;
        String reactionFailure = com.atom.chat.reaction.ReactionClient.takeError();
        if (reactionFailure != null) feedback("atomchat.reaction." + reactionFailure, false);
        if (!PanelOpenMotion.animating(panelProgress, closing)
                && com.atom.chat.util.DataMigration.takeWarning()) {
            feedback("atomchat.data.migration_warning", false);
        }
        com.atom.chat.diagnostics.FrameProfile.surface(
                settingsSectionPage.confirmation().isActive() ? com.atom.chat.diagnostics.FrameProfile.Surface.CONFIRMATION
                : emojiPanel.isOpen() ? switch (emojiPanel.diagnosticTab()) {
                    case 1 -> com.atom.chat.diagnostics.FrameProfile.Surface.KAOMOJI;
                    case 2 -> com.atom.chat.diagnostics.FrameProfile.Surface.EMOTES;
                    default -> com.atom.chat.diagnostics.FrameProfile.Surface.EMOJI;
                }
                : quickPhrasePanel.isOpen() ? com.atom.chat.diagnostics.FrameProfile.Surface.PHRASES
                : composerTools.searching() ? com.atom.chat.diagnostics.FrameProfile.Surface.SEARCH
                : composerTools.active() ? com.atom.chat.diagnostics.FrameProfile.Surface.TOOLS
                : isWorldChatPage() ? com.atom.chat.diagnostics.FrameProfile.Surface.CHAT
                : com.atom.chat.diagnostics.FrameProfile.Surface.OTHER);
        emojiPanel.update(frameDt);
        quickPhrasePanel.update(frameDt);
        UiLayout layout = exitLayout != null ? exitLayout : layout();
        UiLayout.Rect panel = layout.rect();
        Canvas backdropCanvas = exitBackground == null ? canvas : exitBackground;
        boolean settledPanel = mainTarget && target != null && exitBackground == null && panelEditor == null;
        if (!themeReveal.painting()) PanelBackground.drawShadow(backdropCanvas, panel, settledPanel);
        // A custom wallpaper owns the panel background and beats the blur: one
        // shows the world through, the other covers it, so they never stack.
        WallpaperImage.observeViewport(panel.w(), panel.h());
        Image wallpaper = WallpaperImage.current(WallpaperStore.current());
        if (wallpaper != null) {
            // Solid base first, then the image on top at the configured
            // opacity — so the dark panel colour always shows through a little
            // and text stays readable over a bright photo.
            themeReveal.tint(backdropCanvas, panel, PanelBackground.opaque(AtomChatConfig.get().panelBgColor));
            backdropCanvas.save();
            try {
                if (!themeReveal.painting()) PanelBackground.clipBackdrop(backdropCanvas, panel);
                com.atom.chat.render.CardBackdrop.drawWallpaper(backdropCanvas, wallpaper, panel, AtomChatConfig.get().panelOpacity);
            } finally {
                backdropCanvas.restore();
            }
        } else {
            // The raw-GL blur pre-pass already painted the rounded blurred image
            // on the main framebuffer, so this layer is only the tint over it.
            // Both paths use the configured panel colour — the blur branch used
            // to hardcode 0xFF16191F, which made the background impossible to
            // recolour with blur enabled (0.2.5 report). A blur that was asked
            // for but did not land this frame falls back to an OPAQUE panel; see
            // PanelBackground for why the translucent tint is only safe when the
            // blur is deliberately off.
            int tint = PanelBackground.tintFor(AtomChatConfig.get().effectiveBlurEnabled(), blurDrawnThisFrame,
                    AtomChatConfig.get().panelBgColor, AtomChatConfig.get().panelOpacity);
            themeReveal.tint(backdropCanvas, panel, tint);
        }

        boolean separateGlass = target != null && AtomChatConfig.get().needsSeparateCardBlur(blurDrawnThisFrame);
        if (!separateGlass) wallpaperGlass.close();
        try (var cardBackdrop = !separateGlass
                ? null : com.atom.chat.render.CardBackdrop.begin(
                target, canvas, panel, worldSnapshot, wallpaper, AtomChatConfig.get(),
                mainTarget && !themeReveal.capturing() && !com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan(), wallpaperGlass)) {
            ShellHeader.drawBackdrop(canvas, layout.header, settledPanel);

            float vmx = toVirtualX(mouseX);
            float vmy = toVirtualY(mouseY);
            long arrivalMs = System.currentTimeMillis();
            if (isWorldChatPage() && exitLayout == null) layout = composer.updateLayout(layout);
            if (composite.consumeArrivalEvent()) {
                switch (topPage()) {
                    case CHAT_LIST -> conversationListPage.markEntered(composite.entrance().enteredAtMs());
                    case SETTINGS -> settingsHomePage.markEntered(composite.entrance().enteredAtMs());
                    case PROFILE, PROFILE_DETAIL -> profilePage.markEntered(composite.entrance().enteredAtMs());
                    case SETTINGS_SECTION -> settingsSectionPage.markEntered(composite.entrance().enteredAtMs());
                    case SERVER_CONFIG -> {if(serverConfigPage!=null)serverConfigPage.markEntered(composite.entrance().enteredAtMs());}
                    default -> { }
                }
            }
            com.atom.chat.ui.BottomChromeTransition.Mode chromeMode = isWorldChatPage()
                    ? com.atom.chat.ui.BottomChromeTransition.Mode.CHAT
                    : topPage().isRoot() ? com.atom.chat.ui.BottomChromeTransition.Mode.NAV
                    : com.atom.chat.ui.BottomChromeTransition.Mode.HIDDEN;
            bottomChrome.beginFrame(chromeMode, layout.inputBar, rootLayout().tabBar, arrivalMs,
                    com.atom.chat.ui.Animations.enabled());
            filterButtonHover = UiMotion.approach(filterButtonHover,
                    topPage() == AppPage.WORLD_CHAT && isFilterButtonHit(vmx, vmy) ? 1 : 0,
                    frameDt, UiMotion.HOVER_MS);
            settingsResetHover = UiMotion.approach(settingsResetHover,
                    topPage() == AppPage.SETTINGS_SECTION && headerChrome.adjacentButton().contains(vmx, vmy) ? 1 : 0,
                    frameDt, UiMotion.HOVER_MS);
            bottomChrome.drawBackdrop(canvas, settledPanel);
            Canvas previousPageFrameCanvas = pageFrameCanvas;
            pageFrameCanvas = canvas;
            try {
                composite.drawArrivingFrame(canvas, layout, mouseX, mouseY, vmx, vmy, arrivalMs, settledPanel);
            } finally {
                pageFrameCanvas = previousPageFrameCanvas;
            }
            if (topPage() == AppPage.SETTINGS && composite.overlaySettled(arrivalMs)) {
                settingsSectionPage.warmAppearanceTheme(detailLayout());
            }
            UiLayout chromeLayout = layout;
            bottomChrome.draw(canvas, content -> {
                if (isWorldChatPage()) drawChatComposer(content, chromeLayout, mouseX, mouseY, chatPageViewFor(topNav()));
                else if (topPage().isRoot()) {
                    UiLayout root = rootLayout();
                    bottomTabBar.update(frameDt, toVirtualX(mouseX), toVirtualY(mouseY), root.tabBar);
                    bottomTabBar.renderContents(content, root.tabBar, BottomTabBar.rootIndex(topNav()), textPrimary(), accent());
                }
            });
            // The overlays live above the envelope, untransformed: they belong to
            // the screen, not to the entering page.
            if (isWorldChatPage()) {
                messageListView.drawReactionHover(canvas, vmx, vmy,
                        com.atom.chat.ui.ReactionChips.tooltipSuppressed(
                                emojiPanel.isOpen(), quickPhrasePanel.isOpen(),
                                contextMenu.hasMessageMenu(), contextMenu.hasPlayerCardMenu(),
                                imagePreview.isActive()));
                emojiPanel.render(canvas, layout, vmx, vmy, frameDt);
                quickPhrasePanel.render(canvas, layout, vmx, vmy, frameDt);
            }
            contextMenu.draw(canvas, vmx, vmy);
            // Screen-owned overlays stay outside the page recordings and advance once per frame.
            if (publicAvatarPickOwner != null && !ownsPublicAvatarPick(publicAvatarPickOwner)) cancelPublicAvatarPick();
            colorPicker.render(canvas, layout.rect(), vmx, vmy, accent());
            imageCropper.render(canvas, layout.rect(), vmx, vmy);
            imagePreview.render(canvas, layout.rect(), vmx, vmy);

            com.atom.chat.fun.ChatEffectRenderer.draw(canvas, layout, chatEffects.session(),
                    com.atom.chat.fun.ChatEffectPresentation.nowMs());
            // Bezel ring last: nothing at the panel edge can sit on top of it.
            if (!themeReveal.painting()) drawBezel(canvas, layout);
        }
    }

    /**
     * Render state of a chat page (the E group's record, now screen-local since
     * the composite no longer composites two pages): the draft, read-only hint,
     * reply bar and scroll the page is drawn with, resolved per page against the
     * one shared {@code EditBox}. {@code null} means the page has no composer.
     */
    private record ChatPageView(NavPage page, String draft, boolean readOnly, String readOnlyHint,
                                boolean partnerTyping, ChatMessage reply, ScrollController scroll,
                                boolean ownsField) {
    }

    /**
     * Everything {@link #drawChatPageBody} needs that the single hidden EditBox
     * makes shared: the composer text, the read-only and typing hints, the reply
     * bar and the scroll controller all belong to one {@link NavPage}. One page
     * draws per frame, and the view is resolved from its own entry so a page
     * never reads another page's render state.
     */
    private ChatPageView chatPageViewFor(NavPage page) {
        if (page == null || (page.page() != AppPage.WORLD_CHAT && page.page() != AppPage.PRIVATE_CHAT)) {
            return null;
        }
        boolean readOnly = isPrivateReadOnlyFor(page);
        return new ChatPageView(page, draftForNav(page), readOnly,
                readOnly ? readOnlyHintForNav(page) : "",
                partnerTypingFor(page), replyForNav(page), scrollForNav(page),
                ownsInputField(page));
    }

    /**
     * The whole chat page body — messages, reply bar, composer, scrollbar,
     * jump-to-latest — drawn for one page view, inside the arriving page's
     * entrance overlay when one is playing. The header and the emoji/context
     * overlays stay with the caller: the header belongs to the arriving page's
     * envelope, and the overlays belong to the screen, not the page.
     */
    private void preparePanelFonts() {
        preparePanelResources(null);
    }

    private void preparePanelResources(Set<HoverEvent.ShowItem> exitItems) {
        flushUploadedAttachments();
        syncScrollMotion();
        composerTools.update();
        if (exitItems != null) {
            UiLayout frame = layout();
            long previousDt = frameDt;
            try {
                frameDt = PanelOpenMotion.domainFrameDtMs(System.currentTimeMillis(), lastFrameMs);
                exitLayout = isWorldChatPage() ? composer.updateLayout(frame) : frame;
            } finally {
                frameDt = previousDt;
            }
        }
        com.atom.chat.render.NativeFontRenderer.beginFrame();
        prepareVisibleMessageResources(exitItems);
        com.atom.chat.notification.NotificationBanner.INSTANCE.requestFonts();
        com.atom.chat.render.NativeFontRenderer.prepare();
    }

    private void prepareVisibleMessageResources(Set<HoverEvent.ShowItem> exitItems) {
        var view = chatPageViewFor(topNav());
        if (view == null) return;
        var messages = messageWiring.messagesForNav(view.page());
        if (exitItems != null) exitMessages = messages;
        var window = historyWindowForNav(view.page(), messages.size());
        messageListView.setVisibleStart(window.visibleStart());
        UiLayout frame = exitLayout != null ? exitLayout : layout();
        messageListView.requestVisibleResources(frame.list.w(), frame.list.h(), messages, view.scroll(), exitItems);
    }

    private void drawChatPageBody(Canvas canvas, UiLayout layout, int mouseX, int mouseY,
                                  ChatPageView view) {
        if (view == null) {
            return;
        }
        NavPage page = view.page();
        int probeBefore = canvas.getSaveCount();
        List<ChatMessage> messages = exitMessages != null ? exitMessages : messageWiring.messagesForNav(page);
        HistoryWindow window = historyWindowForNav(page, messages.size());
        messageListView.setVisibleStart(window.visibleStart());
        messageListView.setLoadEarlierHovered(toVirtualX(mouseX), toVirtualY(mouseY));
        long listSegmentId = com.atom.chat.diagnostics.FrameSegments.current();
        long listStarted = com.atom.chat.diagnostics.FrameSegments.start(listSegmentId);
        try {
            messageListView.draw(canvas, layout.list.x(), layout.list.y(), layout.list.w(), layout.list.h(),
                    messages, view.scroll());
        } finally { com.atom.chat.diagnostics.FrameSegments.end(listSegmentId, com.atom.chat.diagnostics.FrameSegments.Stage.LIST, listStarted); }
        CanvasLeakWatch.probe("messageListView.draw", probeBefore, canvas);
        applyLoadEarlierRequest(page, messages, window, layout.list, view.scroll());

        // Reply bar floats above the input bar. It is drawn after the message
        // list so it always sits on top; the layout keeps an 8px gap below it.
        ChatMessage reply = view.reply();
        if (reply != null) {
            UiLayout.Rect replyRect = layout.replyBar;
            float replyH = s(26);
            CornerGeometry.drawRoundedRect(canvas, replyRect.x(), replyRect.y(), replyRect.w(), replyH,
                    UiTokens.radius(8, AtomChatAppearance.theme()), UiTokens.quoteAccent(accent()));
            Font replyFont = FontManager.font(UiTokens.FONT_NAME);
            String replyLabel = tr("atomchat.reply.to", messageSenderName(reply),
                    abbreviate(reply.getContentText(), 26));
            SkiaFontRenderer.drawText(canvas, replyFont, replyLabel, replyRect.x() + UiTokens.QUOTE_PAD_X,
                    SkiaFontRenderer.centerBaselineY(replyFont, replyRect.y() + s(13)), textPrimary());
        }

        // Scrollbar (e33chat style): fades in near/hinting scroll, draggable, highlights.
        drawScrollbar(canvas, layout, toVirtualX(mouseX), toVirtualY(mouseY), view.scroll());
        drawJumpLatest(canvas, layout, toVirtualX(mouseX), toVirtualY(mouseY), view.scroll(), view.ownsField());
    }

    private void drawChatComposer(Canvas canvas, UiLayout layout, int mouseX, int mouseY, ChatPageView view) {
        if (view == null) return;
        // Input bar: one button row (image / emoji … send), text row below.
        // The list layout already ends at this bar's top, so the translucent
        // card never has message content underneath it.
        UiLayout.Rect bar = layout.inputBar;
        boolean readOnly = view.readOnly() && !composerTools.searching();
        if (quickPhrasePanel.isEditing() || composerTools.searching()) {
            // The composer is borrowed as the phrase editor: ring it with the
            // accent so the mode is unmistakable.
            try (Paint border = new Paint().setMode(PaintMode.STROKE).setAntiAlias(true)
                    .setColor(accent()).setStrokeWidth(s(1.5F))) {
                CornerGeometry.drawRRect(canvas, CornerGeometry.circularRect(
                        bar.x(), bar.y(), bar.w(), bar.h(),
                        ChromeMaterial.cornerRadius(bar, UiTokens.shellChromeRadius(AtomChatAppearance.theme()))), border);
            }
        }
        if (!readOnly) {
            // Draw the pointer's button last: its scale-up then reads as growth
            // instead of being overlapped by the next button in the row.
            int[] order = {0, 3, 1, 2};
            int last = -1;
            if (layout.builtInComposerButton(ComposerUi.TOOLS_BUTTON)
                    && inputButtonHovered(layout.imageBtn.x(), layout.imageBtn.y(),
                    UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE, mouseX, mouseY)) {
                last = 0;
            } else if (layout.builtInComposerButton(ComposerUi.QUICK_PHRASES_BUTTON)
                    && inputButtonHovered(layout.phraseBtn.x(), layout.phraseBtn.y(),
                    UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE, mouseX, mouseY)) {
                last = 3;
            } else if (layout.builtInComposerButton(ComposerUi.EMOJI_BUTTON)
                    && inputButtonHovered(layout.emojiBtn.x(), layout.emojiBtn.y(),
                    UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE, mouseX, mouseY)) {
                last = 1;
            } else if (layout.builtInComposerButton(ComposerUi.SEND_BUTTON)
                    && inputButtonHovered(layout.sendBtn.x(), layout.sendBtn.y(),
                    UiTokens.BUTTON_W, UiTokens.BUTTON_H, mouseX, mouseY)) {
                last = 2;
            }
            if (last >= 0) {
                int at = 0;
                for (int i = 0; i < order.length; i++) {
                    if (order[i] == last) {
                        at = i;
                        break;
                    }
                }
                int tmp = order[at];
                for (int i = at; i < order.length - 1; i++) {
                    order[i] = order[i + 1];
                }
                order[order.length - 1] = tmp;
            }
            for (int id : order) {
                switch (id) {
                    case 0 -> {
                        if (layout.builtInComposerButton(ComposerUi.TOOLS_BUTTON))
                            drawIconButton(canvas, layout.imageBtn.x(), layout.imageBtn.y(), 0, mouseX, mouseY);
                    }
                    case 3 -> {
                        if (layout.builtInComposerButton(ComposerUi.QUICK_PHRASES_BUTTON))
                            drawIconButton(canvas, layout.phraseBtn.x(), layout.phraseBtn.y(), 3, mouseX, mouseY);
                    }
                    case 1 -> {
                        if (layout.builtInComposerButton(ComposerUi.EMOJI_BUTTON))
                            drawIconButton(canvas, layout.emojiBtn.x(), layout.emojiBtn.y(), 1, mouseX, mouseY);
                    }
                    default -> {
                        if (layout.builtInComposerButton(ComposerUi.SEND_BUTTON))
                            drawSendButton(canvas, layout.sendBtn, mouseX, mouseY);
                    }
                }
            }
            composerTools.renderExtensionButtons(canvas, layout, toVirtualX(mouseX), toVirtualY(mouseY), primitives);
        }

        // Input text: rendered by Skia at fixed density; the hidden EditBox is the
        // input backend (IME/keys) only. It wraps onto a second line (the bar has
        // already grown for it) and scrolls past INPUT_MAX_LINES. The text comes
        // from the page's own view: the field is live for one page at a time, so
        // the leaving page keeps its own draft while the arriving page's sits in
        // the shared EditBox.
        Font inputFont = FontManager.font(UiTokens.FONT_INPUT);
        float lineH = composer.lineHeight();
        String current = view.draft();
        float textX = layout.inputTextX();
        float clipTop = layout.inputTextCenterY - lineH / 2.0F;
        float clipBottom = bar.bottom() - UiTokens.INPUT_ROW_PAD;
        canvas.save();
        CornerGeometry.clip(canvas, textX, clipTop, layout.inputTextMaxWidth(), Math.max(0.0F, clipBottom - clipTop), 0.0F);
        var drawnEditor = !readOnly && view.ownsField() ? activeEditor() : null;
        if (drawnEditor != null) {
            try {
                drawnEditor.draw(editorHost, canvas, new ChatEditor.Area(textX,clipTop,layout.inputTextMaxWidth(),Math.max(0,clipBottom-clipTop)));
            } finally { canvas.restore(); }
        } else if (readOnly) {
            SkiaFontRenderer.drawText(canvas, inputFont, view.readOnlyHint(), textX,
                    SkiaFontRenderer.centerBaselineY(inputFont, layout.inputTextCenterY), textSecondary());
            canvas.restore();
        } else {
            List<String> lines = composer.wrappedInput(current, layout.inputTextMaxWidth());
            int total = lines.size();
            // Caret and selection belong to the page that owns the field; the
            // other side draws its text without them instead of borrowing the
            // live caret position.
            boolean ownComposer = view.ownsField();
            int caretRow = ownComposer && total > 0 ? ComposerInput.caretLine(lines, composer.caretIndex()) : 0;
            if (ownComposer) {
                composer.scrollToCaret(caretRow, total);
            }
            int shown = Math.min(UiTokens.INPUT_MAX_LINES, total);
            int from = total == 0 ? 0
                    : Math.min(ownComposer ? composer.scrollLine() : 0, Math.max(0, total - shown));
            // Placeholder stays visible while the field is focused: ChatScreen
            // focuses the chat field the moment the screen opens, so a hint gated
            // on "not focused" was literally never on screen. It doubles as the
            // upload progress readout, which is the only feedback a file drop can
            // give while the operating system transfers the file.
            if (current.isEmpty() && (!ownComposer || !canUseCompletions() || suggestorWiring.ghostSuffix()==null || suggestorWiring.ghostSuffix().isEmpty())) {
                String hintText;
                if (composerTools.searching()) {
                    hintText = tr("atomchat.tools.search.hint");
                } else if (quickPhrasePanel.isEditing()) {
                    hintText = tr("atomchat.input.phrase_hint");
                } else if (uploadPipeline.uploading()) {
                    hintText = tr("atomchat.input.uploading");
                } else if (view.partnerTyping()) {
                    // QQ-style: WATUT reports the partner composing a message
                    // (only the private page asks; silent no-op without WATUT).
                    hintText = tr("atomchat.private.typing");
                } else if (uploadPipeline.transientHint() != null
                        && System.currentTimeMillis() - uploadPipeline.transientHintSetAt() < 4000L) {
                    hintText = uploadPipeline.transientHint();
                } else {
                    hintText = tr("atomchat.input.placeholder");
                }
                String hint = Cicodes.truncateToWidth(inputFont, hintText, layout.inputTextMaxWidth());
                SkiaFontRenderer.drawText(canvas, inputFont, hint, textX,
                        SkiaFontRenderer.centerBaselineY(inputFont, layout.inputTextCenterY), textSecondary());
            } else {
                if (ownComposer) {
                    composerPointer.drawSelection(canvas, inputFont, lines, from, shown, textX, layout.inputTextCenterY, lineH);
                }
                int lineOffset=0;
                for(int i=0;i<from;i++) lineOffset+=lines.get(i).length();
                for (int i = from; i < from + shown && i < total; i++) {
                    float cy = layout.inputTextCenterY + (i - from) * lineH;
                    var visibleLine=ownComposer && canUseCompletions()
                            ? suggestorWiring.formattedInputLine(lines.get(i),lineOffset) : com.atom.chat.render.FormattedLine.plain(lines.get(i));
                    visibleLine.drawOnSurface(canvas,inputFont,textX,SkiaFontRenderer.centerBaselineY(inputFont,cy),textPrimary(),UiTokens.cardCutout(AtomChatAppearance.theme()));
                    lineOffset+=lines.get(i).length();
                }
            }
            if (ownComposer && canUseCompletions()) {
                composerPointer.drawGhostSuffix(canvas,inputFont,lines,from,shown,textX,layout.inputTextCenterY,lineH,
                        suggestorWiring.ghostSuffix(),textSecondary());
            }
            if (ownComposer && composer.focused() && composer.fieldFocused()
                    && Animations.caretVisible(System.currentTimeMillis())) {
                int caret = composer.caretIndex();
                float cursorY;
                String measure;
                if (total == 0) {
                    // Empty draft: caret sits at the start of the first visible line.
                    cursorY = layout.inputTextCenterY;
                    measure = "";
                } else {
                    int lineStart = 0;
                    for (int i = 0; i < caretRow; i++) {
                        lineStart += lines.get(i).length();
                    }
                    int col = Mth.clamp(caret - lineStart, 0, lines.get(caretRow).length());
                    cursorY = layout.inputTextCenterY + (caretRow - from) * lineH;
                    measure = lines.get(caretRow).substring(0, col);
                }
                float cursorX = textX + com.atom.chat.render.PlainText.width(inputFont, measure) + 2.0F;
                float cursorH = SkiaFontRenderer.textHeight(inputFont);
                CornerGeometry.drawRoundedRect(canvas, cursorX, cursorY - cursorH / 2.0F, 2.0F, cursorH, 1.0F, textPrimary());
            }
            canvas.restore();
        }

    }

    /**
     * Ring around the panel. Drawn last on both world-chat and root pages so
     * no component can sit on top of the clean edge. Painted with the user's
     * {@code panelOutlineColor} verbatim — a hand-picked ring is always
     * respected, even when its contrast against the panel is low.
     */
    private void drawBezel(Canvas canvas, UiLayout layout) {
        PanelBackground.drawBezel(canvas, layout.rect());
    }

    private UiLayout rootLayout() {
        return ScreenMetrics.rootLayout(minecraft.getWindow());
    }

    /** A pushed settings sub-page: no composer, no tab bar, tallest possible list. */
    private UiLayout detailLayout() {
        if (themeReveal.active()) return UiLayout.ofDetail(panelX(), panelY(), panelWidth(), panelHeight(),
                AtomChatConfig.get().halfScreenMode);
        return ScreenMetrics.detailLayout(minecraft.getWindow());
    }

    /** Layout and scroll controller of whatever list the top page is showing. */
    private UiLayout listLayout() {
        if (themeReveal.active() && topPage() == AppPage.SETTINGS_SECTION) return detailLayout();
        return ScreenMetrics.listLayout(minecraft.getWindow(), topPage());
    }

    private ScrollController listScroll() {
        return scrollSync.listScroll();
    }

    private float measureRootContent(UiLayout root, AppPage page) {
        return switch (page) {
            case CHAT_LIST -> conversationListPage.measureContent(root);
            case PROFILE -> profilePage.measureContent(root);
            case SETTINGS -> settingsHomePage.measureContent(root);
            case ADDON_ROOT -> extensionPages.measure(topNav(), root.list);
            default -> 0.0F;
        };
    }

    /**
     * Body of a pushed settings sub-page: scroll state, then the card list, then
     * the scrollbar. Deliberately header-free — the shell header (with the back
     * affordance) is drawn fixed on top so it never slides with the list.
     */
    private void drawServerConfigBody(Canvas canvas, int mouseX, int mouseY) {
        if (serverConfigPage != null) {
            serverConfigPage.renderBody(canvas, detailLayout(), toVirtualX(mouseX), toVirtualY(mouseY), frameDt);
        }
    }

    private void drawSettingsFixedChrome(Canvas canvas, float x, float y) {
        settingsSectionPage.renderFixedChipBar(canvas, detailLayout(), topNav().section(), x, y, accent());
    }

    private void drawServerConfigFixedChrome(Canvas canvas, float x, float y) {
        if (serverConfigPage != null) {
            serverConfigPage.renderFixedChrome(canvas, detailLayout(), x, y, frameDt);
        }
    }

    private void drawSettingsSection(Canvas canvas, int mouseX, int mouseY, SettingsSection section) {
        settingsDetailPage.drawSettingsSection(canvas, mouseX, mouseY, section);
    }

    /**
     * Feeds the signature editor the borrowed field's live text and focus
     * state, once per profile-page frame — the page draws the line but the
     * field (and the IME behind it) lives here.
     */
    private void syncProfileSignatureDraft() {
        profileWiring.syncProfileSignatureDraft();
    }

    /** Body of a pushed profile detail page (another player's profile). */
    private void drawProfileDetail(Canvas canvas, int mouseX, int mouseY) {
        profileWiring.drawProfileDetail(canvas, mouseX, mouseY);
    }

    private void drawExtensionDetail(Canvas canvas, int mouseX, int mouseY) {
        UiLayout layout = detailLayout();
        ScrollController scroll = listScroll();
        float mx = toVirtualX(mouseX);
        float my = toVirtualY(mouseY);
        scroll.setContent(extensionPages.measure(topNav(), layout.list), layout.list.h());
        scroll.updateAnimation(System.currentTimeMillis());
        extensionPages.draw(canvas, topNav(), layout.list, mx, my, scroll.getScrollY(), scroll.getMaxScroll());
        drawScrollbar(canvas, layout, mx, my, scroll);
    }

    private void drawRootBody(Canvas canvas, int mouseX, int mouseY, AppPage rootPage) {
        UiLayout root = rootLayout();
        rootMouseX = toVirtualX(mouseX);
        rootMouseY = toVirtualY(mouseY);
        scrollSync.rootScroll().setContent(measureRootContent(root, rootPage), root.list.h());
        scrollSync.rootScroll().updateAnimation(System.currentTimeMillis());
        drawRootPageBody(canvas, root, rootPage, 0);
        drawScrollbar(canvas, root, rootMouseX, rootMouseY, scrollSync.rootScroll());
    }

    /** Renders the full root screen (header + page body + bottom tab bar). */
    private void drawRootScreen(Canvas canvas, int mouseX, int mouseY, AppPage rootPage) {
        UiLayout root = rootLayout();
        float vmx = toVirtualX(mouseX);
        float vmy = toVirtualY(mouseY);
        bottomTabBar.update(frameDt, vmx, vmy, root.tabBar);
        ShellHeader.render(canvas, layout().header, headerChrome.shellTitleFor(topNav()), false, null, 0.0F,
                textPrimary());
        rootMouseX = vmx;
        rootMouseY = vmy;
        scrollSync.rootScroll().setContent(measureRootContent(root, rootPage), root.list.h());
        scrollSync.rootScroll().updateAnimation(System.currentTimeMillis());
        com.atom.chat.render.DotTexture.drawEdge(canvas, root.tabBar,
                ChromeMaterial.cornerRadius(root.tabBar, UiTokens.shellChromeRadius(AtomChatAppearance.theme())), true,
                AtomChatConfig.get().textSecondaryColor);
        drawRootPage(canvas, root, rootPage);
        drawScrollbar(canvas, root, vmx, vmy, scrollSync.rootScroll());
        drawBottomTabBar(canvas, root, rootPage);
    }

    /**
     * The root page body. Root pages are lists, so they run the per-item
     * stagger (each card/tile/block fades and rises off its own slot inside the
     * page) and deliberately do NOT ride the whole-page envelope: page drift
     * plus row rise was the reported "the cards jump up on arrival". The clip
     * is square on purpose: the list sits inside the panel's rounded corners,
     * so the hard edges never show.
     */
    private void drawRootPage(Canvas canvas, UiLayout layout, AppPage rootPage) {
        drawRootPageBody(canvas, layout, rootPage, 0.0F);
    }

    /** Renders any root page body at an optional horizontal offset inside the root layout. */
    private void drawRootPageBody(Canvas canvas, UiLayout layout, AppPage page, float dx) {
        canvas.save();
        canvas.translate(dx, 0.0F);
        try {
            switch (page) {
                case CHAT_LIST -> conversationListPage.render(canvas, layout, rootMouseX, rootMouseY, scrollSync.rootScroll().getScrollY());
                case PROFILE -> {
                    syncProfileSignatureDraft();
                    profilePage.render(canvas, layout, rootMouseX, rootMouseY, scrollSync.rootScroll().getScrollY());
                }
                case SETTINGS -> settingsHomePage.render(canvas, layout, rootMouseX, rootMouseY,
                        scrollSync.rootScroll().getScrollY());
                case ADDON_ROOT -> extensionPages.draw(canvas, topNav(), layout.list, rootMouseX, rootMouseY,
                        scrollSync.rootScroll().getScrollY(), scrollSync.rootScroll().getMaxScroll());
                case WORLD_CHAT, PRIVATE_CHAT ->
                        throw new IllegalStateException("Root page body cannot render chat/detail pages");
            }
        } finally {
            canvas.restore();
        }
    }

            private void drawBottomTabBar(Canvas canvas, UiLayout layout, AppPage rootPage) {
        int selectedIndex = BottomTabBar.rootIndex(topNav());
        bottomTabBar.render(canvas, layout.tabBar, selectedIndex, textPrimary(), accent());
    }

    private ClickTarget bottomTabTarget(float mx, float my) {
        int index = BottomTabBar.hitTest(mx, my, rootLayout().tabBar);
        if (index < 0) return null;
        NavPage root = BottomTabBar.rootNavForIndex(index);
        if (root == null) return null;
        return new ClickTarget(new ScreenClick(topNav(), "bottomTab", root),
                () -> bottomTabBar.setPressedTab(index), () -> bottomTabBar.setPressedTab(-1), () -> {
                    boolean changed = !topNav().equals(root);
                    switchRoot(root);
                    if (changed) playPointerSound();
                });
    }

    private static float s(float v) {
        return UiTokens.s(v);
    }

    /** Minecraft language lookup for all AtomChat UI copy. */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    /**
     * Composer button drawing (D9). The geometry comes from the layout and the
     * pointer is converted here — both belong to the screen — while the
     * primitives, their press/hover state and the icon set live in
     * {@link DrawPrimitives}.
     */
    private void drawIconButton(Canvas canvas, float bx, float by, int id, int mouseX, int mouseY) {
        primitives.drawIconButton(canvas, bx, by, id, toVirtualX(mouseX), toVirtualY(mouseY));
    }

    /**
     * True when the pointer is inside a composer button rect (virtual coords).
     * The box is passed in because the row carries two shapes: the square
     * composer keys and the wider Send capsule.
     */
    private boolean inputButtonHovered(float bx, float by, float w, float h,
                                       int mouseX, int mouseY) {
        return primitives.inputButtonHovered(bx, by, w, h, toVirtualX(mouseX), toVirtualY(mouseY));
    }

    private void drawSendButton(Canvas canvas, UiLayout.Rect button, int mouseX, int mouseY) {
        primitives.drawSendButton(canvas, button, toVirtualX(mouseX), toVirtualY(mouseY), !composerTools.searching());
    }

    /** Draws an icon centered on an arbitrary point; used by toolbar and menus. */
    private void drawIconCentered(Canvas canvas, io.github.humbleui.skija.Path icon, float cx, float cy,
                                  float size, int color) {
        primitives.drawIconCentered(canvas, icon, cx, cy, size, color);
    }

    /**
     * Draws the hidden EditBox's selection as Skia highlight blocks over the
     * wrapped input lines. AtomChat renders its own text, so the vanilla field's
     * selection highlight would otherwise be invisible.
     */
    /**
     * Rounded scrollbar: fades in only while the pointer is near the track or
     * while dragged, and fades straight back out otherwise.
     * Thumb maps scrollY to the track; drag maps 1:1 with clamping.
     */
    private void drawScrollbar(Canvas canvas, UiLayout layout, float vmx, float vmy,
                               ScrollController controller) {
        scrollSync.drawScrollbar(canvas, layout, vmx, vmy, controller);
    }

    private boolean overScrollbarTrack(UiLayout layout, float vmx, float vmy,
                                       ScrollController controller) {
        return scrollSync.overScrollbarTrack(layout, vmx, vmy, controller);
    }


    /**
     * The floating jump-to-latest pill.
     *
     * @param scroll  the drawn page's own scroll controller — the pill belongs to
     *                its page and must never read another page's scroll while a
     *                transition composites both
     * @param advance true for the page that owns the composer field: the fade,
     *                hover and spring values are shared screen state, so they are
     *                stepped once per frame and the second page of a transition
     *                only re-draws them
     */
    private void drawJumpLatest(Canvas canvas, UiLayout layout, float vmx, float vmy,
                                ScrollController scroll, boolean advance) {
        scrollSync.drawJumpLatest(canvas, layout, vmx, vmy, scroll, advance);
    }

    /**
     * Straight sRGB blend of two opaque ARGB colours, {@code t} in [0,1] — the
     * hover wash's own interpolation, so a fade can be drawn without stacking a
     * translucent overlay on a fixed grey.
     */
    private static int lerpArgb(int from, int to, float t) {
        return DrawPrimitives.lerpArgb(from, to, t);
    }

    private boolean overJumpLatest(UiLayout layout, float vmx, float vmy) {
        return scrollSync.overJumpLatest(layout, vmx, vmy);
    }

    /**
     * Opens the image picker (same one as the image button) and copies
     * the chosen file into the emote store. The picker blocks its own worker
     * thread; the store mutation hops back to the render thread.
     */
    private void pickEmoteFile() {
        KeyMapping.releaseAll();
        if (this.minecraft.mouseHandler != null) {
            ((MouseHandlerAccessor) this.minecraft.mouseHandler).atomchat$setActiveButton(null);
        }
        emojiWiring.pickEmoteFile();
    }

    /**
     * Puts a message's text on the clipboard. The failure contract — false
     * instead of a throw, so a refused clipboard cannot leave the context menu
     * stuck open — lives in {@link NativeDialogBridge} (D14); this shell keeps
     * the entry point the menu handlers and the colour picker call.
     */
    private boolean copyToClipboard(String text) {
        return dialogBridge.copyToClipboard(text);
    }

    /** Raises a transient action acknowledgement in the panel's floating layer. */
    private void checkExternalChanges() {
        ClientHotReload.editing(quickPhrasePanel.isEditing() || profilePage.isSignatureEditing()
                || panelEditor != null || settingsSectionPage.isDraggingSlider()
                || settingsSectionPage.isEditingNumber() || colorPicker.isActive() || imageCropper.isActive());
        if (com.atom.chat.onboarding.TutorialSandbox.active()) return;
        var issue = ClientHotReload.takeIssue();
        if (issue != null) {
            String key = "atomchat.feedback.preset.import." + issue.key();
            feedback(key, tr(key, issue.label()), false);
        }
        var dialog = settingsSectionPage.confirmation();
        if (!dialog.isActive() && ClientHotReload.conflict()) {
            dialog.openConflict(tr("atomchat.reload.conflict"), tr("atomchat.reload.description"),
                    tr("atomchat.reload.external"), tr("atomchat.reload.overwrite"),
                    ClientHotReload::discardDraft, () -> {
                        if (!ClientHotReload.overwrite()) feedback("atomchat.reload.failed", false);
                    });
        }
    }

    private void feedback(String key, boolean success) {
        notificationJump.feedback(key, success);
    }

    /** Raises an acknowledgement whose text carries an argument (a player name). */
    private void feedback(String key, String label, boolean success) {
        notificationJump.feedback(key, label, success);
    }

    /** The test-poke command's door: {@code /atomchat test poke} lands here. */
    public void onTestPoked(UUID target, String targetName) {
        avatarWiring.poke().tested(target, targetName);
    }

    /** A player's display name from the tab list, falling back to the raw uuid. */
    private String displayNameFor(UUID uuid) {
        if (minecraft.getConnection() != null) {
            net.minecraft.client.multiplayer.PlayerInfo entry =
                    minecraft.getConnection().getPlayerInfo(uuid);
            if (entry != null) {
                return entry.getProfile().name();
            }
        }
        return uuid.toString();
    }

    /**
     * True while the open/close progress is still in flight. The panel is
     * drawn through the open transform (zoom/slide) but hit tests run on the
     * settled virtual layout, so a click mid-animation would land somewhere
     * other than where it looks — swallowed whole until the panel settles,
     * same rule as the page nav's hidden-side skip. The gate owns that rule;
     * this answers it.
     */

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        syncNativeMessages();
        rememberPointer(mouseX, mouseY);
        Boolean direct = gate.scroll(mouseX, mouseY, horizontalAmount, verticalAmount);
        if (direct != null) {
            return direct;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = SdlScreenInput.pointerButton(event.button());
        syncPointerFocus();
        syncNativeMessages();
        rememberPointer(mouseX, mouseY);

        // Completes the input trio next to keyPressed:/charTyped:. The whole UI is
        // Skia-drawn, so without this line a "the button does nothing" report has
        // no way to tell "the click never arrived" from "it arrived somewhere
        // else" — and the virtual pair is what decides which element was under
        // the pointer. Debug-gated: one line per click is fine to opt into.
        if (AtomChatConfig.get().debug) {
            com.atom.chat.diagnostics.AtomChatLog.diagnostic("network",
                    "click: gui=(" + (int) mouseX + ", " + (int) mouseY
                            + ") virtual=(" + (int) toVirtualX(mouseX) + ", " + (int) toVirtualY(mouseY)
                            + ") button=" + button);
        }
        // Quark reads raw mouse state while painting; observe even presses the
        // animation gate will consume, and retain the mask until raw release.
        foreignPointer.press(button, canUseForeignChatUi(), suggestorWiring.hovered(mouseX, mouseY));
        com.atom.chat.audio.FeedbackSoundController.beginAction();
        try {
            if (button == 0 && !imageCropper.isActive() && !colorPicker.isActive() && !imagePreview.isActive()
                    && !PanelOpenMotion.animating(panelProgress, closing))
                clickRipples.click(toVirtualX(mouseX), toVirtualY(mouseY));
            Boolean direct = gate.click(mouseX, mouseY, button);
            syncMessagePointerLayer();
            if (direct != null) return direct;
            return super.mouseClicked(event, doubleClick);
        } finally {
            com.atom.chat.audio.FeedbackSoundController.endAction();
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x(), mouseY = event.y();
        int button = SdlScreenInput.pointerButton(event.button());
        syncNativeMessages();
        rememberPointer(mouseX, mouseY);
        if (foreignPointer.owns(button)) {
            syncPointerFocus();
            var child = foreignPointer.target(button, children(), canUseForeignChatUi());
            if (child != null) child.mouseDragged(event, dragX, dragY);
            return true;
        }
        Boolean direct = gate.drag(mouseX, mouseY, button, dragX, dragY);
        if (direct != null) {
            return direct;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = SdlScreenInput.pointerButton(event.button());
        syncPointerFocus();
        syncNativeMessages();
        rememberPointer(mouseX, mouseY);
        foreignPointer.release(button);
        com.atom.chat.audio.FeedbackSoundController.beginAction();
        try {
            if (foreignPointer.owns(button)) {
                var child = foreignPointer.finish(button, children(), canUseForeignChatUi());
                if (child != null) child.mouseReleased(event);
                return true;
            }
            Boolean direct = gate.release(mouseX, mouseY, button);
            if (direct != null) return direct;
            return super.mouseReleased(event);
        } finally {
            com.atom.chat.audio.FeedbackSoundController.endAction();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        syncNativeMessages();
        com.atom.chat.audio.FeedbackSoundController.beginAction();
        try { return handleKeyPressed(event); }
        finally { com.atom.chat.audio.FeedbackSoundController.endAction(); }
    }

    private boolean handleKeyPressed(KeyEvent event) {
        if (composerIme.handlesCompositionKey(minecraft, event)) return true;
        int keyCode = event.key();
        int modifiers = SdlScreenInput.modifiers(event);
        // Truth3 诊断热键（仅 debug=on 生效）：裸 F6 循环 A→B→C→D→A；备用 Ctrl+Shift+F6；
        // Shift+F6（E0）翻转运行时 measureOnly（全仪表 ↔ 仅帧探针），不写配置。
        // Alt / Super 组合留给第三方 mod，避免抢键。
        com.atom.chat.diagnostics.Truth3Probe truth3 = com.atom.chat.diagnostics.Truth3Probe.get();
        if (keyCode == TRUTH3_KEY_F6 && (modifiers & 15) == 2 && truth3.isDebug()) {
            boolean capturing = com.atom.chat.diagnostics.RawChatCapture.get().toggle();
            feedback(capturing ? "atomchat.diagnostic.capture.started" : "atomchat.diagnostic.capture.stopped", capturing);
            return true;
        }
        boolean truth3Key = keyCode == TRUTH3_KEY_F6
                && (((modifiers & 15) == 0) || ((modifiers & 3) == 3 && (modifiers & 12) == 0));
        if (truth3Key && truth3.isDebug()) {
            String line = truth3.cycle();
            if (line != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", line);
            return true;
        }
        // Shift+F6：只认「仅 Shift」这一种修饰（裸 F6 / Ctrl+Shift+F6 已在上方分支处理）。
        boolean measureKey = keyCode == TRUTH3_KEY_F6 && (modifiers & 15) == 1;
        if (measureKey && truth3.isDebug()) {
            String line = truth3.toggleMeasureOnly();
            if (line != null) com.atom.chat.diagnostics.AtomChatLog.diagnostic("probe", line);
            return true;
        }
        // Focus may have moved since the last draw. Enter belongs to the actual native
        // child now, even if the composer has not synchronized its focus flag yet.
        var focusedChild = getFocused();
        if (focusedChild != null && focusedChild != input && (SdlScreenInput.logicalKey(event) == 257 || SdlScreenInput.logicalKey(event) == 335)
                && canUseForeignChatUi()) {
            if (focusedChild.isFocused() && children().contains(focusedChild)) focusedChild.keyPressed(event);
            return true;
        }
        syncMessagePointerLayer();
        Boolean direct = gate.key(SdlScreenInput.logicalKey(event), event.key(), modifiers);
        if (direct != null) {
            return direct;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        if (composerIme.update(event, font)) return true;
        return getFocused() != input && super.preeditUpdated(event);
    }

    private UiLayout.Rect focusedCustomTextBounds() {
        if (settingsSectionPage.confirmation().isActive()) return settingsSectionPage.confirmation().focusedTextBounds();
        if (colorPicker.isActive()) return colorPicker.focusedTextBounds(layout().rect());
        if (topPage() == AppPage.SERVER_CONFIG && serverConfigPage != null) {
            return serverConfigPage.focusedTextBounds();
        }
        return null;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        syncNativeMessages();
        if (!Character.isBmpCodePoint(event.codepoint()) && settingsSectionPage.confirmation().isActive()) {
            return settingsSectionPage.confirmation().type(event.codepoint());
        }
        if (!Character.isBmpCodePoint(event.codepoint())) return super.charTyped(event);
        Boolean direct = gate.charTyped((char) event.codepoint(), 0);
        if (direct != null) {
            return direct;
        }
        return super.charTyped(event);
    }



    private com.atom.chat.config.ServerConfigPage publicAvatarPickOwner;
    private java.util.function.Consumer<byte[]> pendingPublicAvatarPick;

    private boolean ownsPublicAvatarPick(com.atom.chat.config.ServerConfigPage owner) {
        return minecraft != null && minecraft.gui.screen() == this && !closing && serverConfigPage == owner
                && topPage() == AppPage.SERVER_CONFIG;
    }

    private void cancelPublicAvatarPick() {
        if (publicAvatarPickOwner == null) return;
        publicAvatarPickOwner = null;
        var pending = pendingPublicAvatarPick;
        pendingPublicAvatarPick = null;
        if (pending != null) pending.accept(null);
        else imageCropper.release();
    }

    public void pickPublicChatAvatar(com.atom.chat.config.ServerConfigPage owner,
                                     java.util.function.Consumer<byte[]> receive) {
        if (!ownsPublicAvatarPick(owner) || publicAvatarPickOwner != null || imageCropper.isActive()) {
            receive.accept(null);
            return;
        }
        publicAvatarPickOwner = owner;
        pendingPublicAvatarPick = receive;
        pickServerConfigImage(file -> com.atom.chat.net.Host.execute(() -> {
            if (pendingPublicAvatarPick != receive) return;
            if (!ownsPublicAvatarPick(owner) || file == null) {
                cancelPublicAvatarPick();
                return;
            }
            pendingPublicAvatarPick = null;
            imageCropper.openPublicChatAvatar(file, png -> {
                publicAvatarPickOwner = null;
                receive.accept(ownsPublicAvatarPick(owner) ? png : null);
            });
        }));
    }

    public void pickServerConfigImage(java.util.function.Consumer<java.nio.file.Path> receive) {
        // The native dialog grabs OS input; release MC's held keys/button so
        // the UI does not think the image button is still pressed when it returns.
        KeyMapping.releaseAll();
        if (this.minecraft.mouseHandler != null) {
            ((MouseHandlerAccessor) this.minecraft.mouseHandler).atomchat$setActiveButton(null);
        }
        Thread picker=new Thread(()->{
            var file=FilePicker.pickImage(this::suppressAutoIconify,this::restoreAutoIconify,
                name->name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpg|jpeg|gif)"));
            refocusWindow();receive.accept(file);
        },"AtomChat-ServerImagePicker");
        picker.setDaemon(true);picker.start();
    }

    private void pickAndUploadImage() {
        // The native dialog grabs OS input; release MC's held keys/button so
        // the UI does not think the image button is still pressed when it returns.
        KeyMapping.releaseAll();
        if (this.minecraft.mouseHandler != null) {
            ((MouseHandlerAccessor) this.minecraft.mouseHandler).atomchat$setActiveButton(null);
        }
        Thread worker = new Thread(() -> {
            Path file = FilePicker.pickImage(this::suppressAutoIconify, this::restoreAutoIconify);
            // The dialog owned OS focus while it was open; hand it back to the
            // game or the first click after picking lands on nothing.
            refocusWindow();
            if (file == null) {
                return;
            }
            uploadAndAppend(file);
        }, "AtomChat-ImagePicker");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Saves another player's CICode image to a local file. Url extraction, the
     * dialog, the download and both failure surfaces live in
     * {@link ImageUploadPipeline} (D12); this shell keeps the entry point the
     * context menu calls.
     */
    private void saveImage(ChatMessage message) {
        uploadPipeline.saveImage(message);
    }

    /**
     * Uploads an image and drops its CICode into the draft. Shared by the file
     * picker and by Ctrl+V pastes; the chain itself (server media → uguu
     * fallback, CICode assembly, the hop back to the render thread) lives in
     * {@link ImageUploadPipeline} (D12).
     */
    private void uploadAndAppend(Path file) {
        uploadPipeline.uploadAndAppend(file);
    }

    /**
     * Ctrl+V with a picture on the clipboard. The payload is read off the render
     * thread — a screenshot is several megabytes and converting it is not free —
     * then uploaded and appended. The worker, the read and the D12 hand-off live
     * in {@link DragDropPasteUpload} (D13); this shell keeps the entry point the
     * Ctrl+V interception calls.
     */
    private void pasteFromClipboard(DataFlavor flavor) {
        dragDropPaste.pasteFromClipboard(flavor);
    }

    /**
     * SDL may minimize exclusive fullscreen when a native picker takes focus. Suspension
     * lasts exactly as long as the picker is open. The pairing (and the hop onto
     * the render thread) lives in {@link NativeDialogBridge} (D14); this shell
     * keeps the two halves the picker workers pass as method references.
     */
    private void suppressAutoIconify() {
        dialogBridge.suppressAutoIconify();
    }

    private void restoreAutoIconify() {
        dialogBridge.restoreAutoIconify();
    }

    /**
     * Returns OS focus to the game window after the native picker closes, and
     * clears any key/button state the dialog left behind. The clear-then-focus
     * order and the hop onto the render thread live in
     * {@link NativeDialogBridge} (D14); this shell keeps the entry point the
     * picker workers call.
     */
    private void refocusWindow() {
        dialogBridge.refocusWindow();
    }

    /** Sends whatever the composer holds; the pipeline owns the whole order. */
    private void sendMessage(String text) {
        if(editors.temporary()) return;
        if (!composerTools.searching()) sendPipeline.sendMessage(text);
    }

    /** The local player's name, or the "(me)" stand-in outside a world. */
    private String ownName() {
        return sendPipeline.ownName();
    }
        /**
     * Display name for a message row. Own messages use the local player; other
     * messages prefer the structured sender name from the capture pipeline and
     * only fall back to the old hard-coded label when identity is unavailable.
     */
    private String messageSenderName(ChatMessage msg) {
        return sendPipeline.messageSenderName(msg);
    }
    /** Head-truncates with an ellipsis — the reply bar formats its quote with it. */
    private static String abbreviate(String text, int maxChars) {
        return SendPipeline.abbreviate(text, maxChars);
    }
    private int accent() {
        return primitives.accent();
    }

    private int textPrimary() {
        return primitives.textPrimary();
    }

    private int textSecondary() {
        return primitives.textSecondary();
    }

    // Unit V: the panel rect's edges snap to the device grid. A fractional
    // density leaves the settled panel on an arbitrary subpixel phase, and
    // every edge of the shell (bezel, blur backdrop, capture rect) reads soft
    // exactly there. Snapping the INPUT rect keeps the two derivations that
    // share it — the painted shell and PanelOpenMotion.blurCapture — on one
    // set of edges by construction, so the capture==painted contract cannot
    // drift. Width/height are edge differences (snap(x+w) - snap(x)), not
    // independent snaps, so the right/bottom edges stay glued to the panel.
    private float panelWidth() {
        if (themeReveal.active()) return themeReveal.frame().panel().w();
        return UiPixelSnap.snapToDevice(ScreenMetrics.panelX(minecraft.getWindow()) + ScreenMetrics.panelWidth(minecraft.getWindow()))
                - UiPixelSnap.snapToDevice(ScreenMetrics.panelX(minecraft.getWindow()));
    }

    private float panelHeight() {
        if (themeReveal.active()) return themeReveal.frame().panel().h();
        return UiPixelSnap.snapToDevice(ScreenMetrics.panelY(minecraft.getWindow()) + ScreenMetrics.panelHeight(minecraft.getWindow()))
                - UiPixelSnap.snapToDevice(ScreenMetrics.panelY(minecraft.getWindow()));
    }

    /** Content zoom (D10): see {@link ScreenMetrics#contentScale()} for the clamp and why it cancels on the frame. */
    private float contentScale() {
        return ScreenMetrics.contentScale();
    }

    /** Design density (D10): the 1080p-anchored funnel every conversion goes through. */
    private float uiDensity() {
        if (themeReveal.active()) return themeReveal.frame().density();
        return ScreenMetrics.uiDensity(minecraft.getWindow());
    }

    private float vw() {
        return ScreenMetrics.vw(minecraft.getWindow());
    }

    private float vh() {
        return ScreenMetrics.vh(minecraft.getWindow());
    }

    /** Panel anchor (D10): contentScale-invariant, see {@link ScreenMetrics#panelX()}. */
    private float panelX() {
        if (themeReveal.active()) return themeReveal.frame().panel().x();
        return UiPixelSnap.snapToDevice(ScreenMetrics.panelX(minecraft.getWindow()));
    }

    private float panelY() {
        if (themeReveal.active()) return themeReveal.frame().panel().y();
        return UiPixelSnap.snapToDevice(ScreenMetrics.panelY(minecraft.getWindow()));
    }

    // The one progress->shape mapping of the open/close animation, and the
    // capture rect that mirrors it, live in PanelOpenMotion (D25): one
    // derivation for both sides, so the blurred region cannot drift off the
    // panel mid-flight.

    /**
     * The one and only way to build the layout. Rendering and every hit test go
     * through it so the input bar's animated height can never desync a click
     * from what was drawn. The frame itself comes from {@link ScreenMetrics};
     * the two facts it adds here — the animated bar height (D21) and whether a
     * reply bar is reserved (D1) — stay in this shell, so the assembly is
     * unchanged.
     */
    private UiLayout layout() {
        float replyH = replyBarVisible() ? s(34) : 0.0F;
        float width = panelWidth();
        return UiLayout.of(panelX(), panelY(), width, panelHeight(), composer.extraH(), replyH,
                AtomChatConfig.get().halfScreenMode, composerTools.searching());
    }

    // ---------------------------------------------------------------- input box

    /**
     * Wraps the draft text, then eases the bar's extra height toward what that
     * wrap needs (0 for one line, one line height for two — never more).
     *
     * <p>Must run before the message list is measured: the bar is bottom-anchored,
     * so whatever it gains the list gives up. When the list shrinks under a view
     * that was pinned to the bottom, re-stick it, otherwise the newest message
     * would slide out of sight.</p>
     *
     * @return a layout rebuilt with the updated height.
     */
    /** Extra input-bar height a page's own draft needs (read-only pages need none). */
    private void rememberPointer(double x, double y) {
        pointerGuiX = (float) x; pointerGuiY = (float) y;
    }

    private boolean motionPointerExcluded() {
        return messagePointerCovered() || composerTools.searching();
    }

    private boolean messagePointerCovered() {
        return imagePreview.isActive() || imageCropper.isActive() || colorPicker.isActive()
                || (contextMenu.hasMessageMenu() || contextMenu.hasPlayerCardMenu()) || settingsSectionPage.confirmation().isActive() || composerTools.menuOpen();
    }

    private boolean pointerInBottom(float y) {
        if (!isWorldChatPage() && !topPage().isRoot()) return false;
        UiLayout.Rect rest = isWorldChatPage() ? layout().inputBar : rootLayout().tabBar;
        return y >= Math.min(rest.y(), bottomChrome.paintedRect().y());
    }

    private com.atom.chat.ui.StaggerHitMap.Point bodyPointer(float x, float y) {
        float bx = composite.bodyX(x), by = composite.bodyY(y);
        var hits = switch (topPage()) {
            case CHAT_LIST -> conversationListPage.staggerHits();
            case SETTINGS -> settingsHomePage.staggerHits();
            case PROFILE, PROFILE_DETAIL -> profilePage.staggerHits();
            case SETTINGS_SECTION -> settingsSectionPage.staggerHits();
            default -> null;
        };
        return hits == null ? new com.atom.chat.ui.StaggerHitMap.Point(bx, by) : hits.inverse(bx, by);
    }

    private float stationaryChromeBottom() {
        return topPage() == AppPage.SETTINGS_SECTION && settingsSectionPage.chipBarHeight(topNav().section()) > 0
                ? detailLayout().chipBar.bottom() : topPage()==AppPage.SERVER_CONFIG&&serverConfigPage!=null?serverConfigPage.chromeBottom(detailLayout()):layout().header.bottom();
    }

    private float toVirtualX(double guiX) {
        float x = ScreenMetrics.toVirtualX(minecraft.getWindow(), guiX);
        float y = ScreenMetrics.toVirtualY(minecraft.getWindow(), pointerGuiY);
        if (themeReveal.active()) {
            float density = ScreenMetrics.uiDensity(minecraft.getWindow());
            x = themeReveal.pointer(x, density);
            y = themeReveal.pointer(y, density);
        }
        if (motionPointerExcluded()) return x;
        if(topPage()==AppPage.SERVER_CONFIG&&serverConfigPage!=null&&serverConfigPage.stationaryPointer(detailLayout(),y))return x;
        if (pointerInBottom(y)) return bottomChrome.inverseX(x);
        return y > stationaryChromeBottom() ? bodyPointer(x, y).x() : x;
    }

    private float toVirtualY(double guiY) {
        float x = ScreenMetrics.toVirtualX(minecraft.getWindow(), pointerGuiX);
        float y = ScreenMetrics.toVirtualY(minecraft.getWindow(), guiY);
        if (themeReveal.active()) {
            float density = ScreenMetrics.uiDensity(minecraft.getWindow());
            x = themeReveal.pointer(x, density);
            y = themeReveal.pointer(y, density);
        }
        if (motionPointerExcluded()) return y;
        if(topPage()==AppPage.SERVER_CONFIG&&serverConfigPage!=null&&serverConfigPage.stationaryPointer(detailLayout(),y))return y;
        if (pointerInBottom(y)) return bottomChrome.inverseY(y);
        return y > stationaryChromeBottom() ? bodyPointer(x, y).y() : y;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }


    // ------------------------------------------------------------------ input handlers
    //
    // Ordered by the registration sequence in `gate`. Each handler owns
    // one interaction domain and answers events with consume/pass; nothing may
    // ever be inserted "into the middle of a chain" again.

    /** Consumes input while the close animation runs; clears message selection on any non-closing click. */
    private final class ClosingStateInput implements InputHandler {
        @Override
        public boolean onClick(double mouseX, double mouseY, int button) {
            if (closing) {
                return true;
            }
            // Any non-modal click clears message text selection. This used to
            // run after the modal checks; a modal can never be open together
            // with a message selection, so checking it first is equivalent.
            if (messageListView.hasSelection() || messageListView.isSelecting()) {
                messageListView.clearSelection();
            }
            return false;
        }

        @Override
        public boolean onKey(int keyCode, int scanCode, int modifiers) {
            return closing;
        }

        @Override
        public boolean onChar(char chr, int modifiers) {
            return closing;
        }
    }

    /**
     * The picture preview, the avatar cropper and the colour picker own modal input.
     * The public avatar cropper releases the keyboard while fading out.
     */
    private final class ModalInput implements InputHandler {
        private boolean modalActive() {
            return imagePreview.isActive() || imageCropper.isActive() || colorPicker.isActive();
        }

        @Override
        public ClickTarget clickTarget(double mouseX, double mouseY, int button) {
            float x = toVirtualX(mouseX), y = toVirtualY(mouseY);
            UiLayout.Rect panel = layout().rect();
            ClickTarget target;
            if (imagePreview.isActive()) target = imagePreview.clickTarget(x, y, button, panel);
            else if (imageCropper.isActive()) target = imageCropper.clickTarget(x, y, button, panel);
            else if (colorPicker.isActive()) target = colorPicker.clickTarget(x, y, button, panel);
            else return null;
            if (target == null || target.id() == null) return target;
            return new ClickTarget(target.id(), target.press(), target.clear(), () -> {
                target.activate().run();
                if (!modalActive()) playPointerSound();
            });
        }

        @Override
        public boolean onClick(double mouseX, double mouseY, int button) {
            float x = toVirtualX(mouseX), y = toVirtualY(mouseY);
            UiLayout.Rect panel = layout().rect();
            if (imagePreview.isActive()) imagePreview.onClick(x, y, panel);
            else if (imageCropper.isActive()) imageCropper.onClick(x, y, panel);
            else if (colorPicker.isActive()) colorPicker.onClick(x, y, panel);
            else return false;
            return true;
        }

        @Override
        public boolean onDrag(double mouseX, double mouseY, int button, double dragX, double dragY) {
            // The preview owns the gesture; the list underneath stays still.
            if (imagePreview.isActive()) {
                if (button == 0) imagePreview.onDrag(toVirtualX(mouseX), toVirtualY(mouseY), layout().rect());
                return true;
            }
            // Pan the avatar-crop image while the modal cropper is open.
            if (imageCropper.isActive()) {
                imageCropper.onDrag(toVirtualX(mouseX), toVirtualY(mouseY), layout().rect());
                return true;
            }
            if (colorPicker.isActive()) {
                colorPicker.onDrag(toVirtualX(mouseX), toVirtualY(mouseY), layout().rect());
                return true;
            }
            return false;
        }

        @Override
        public boolean onRelease(double mouseX, double mouseY, int button) {
            if (imagePreview.isActive()) {
                if (button == 0) imagePreview.endDrag();
                return true;
            }
            if (imageCropper.isActive()) {
                if (button == 0) imageCropper.releasePointer(layout().rect());
                return true;
            }
            if (colorPicker.isActive()) {
                colorPicker.endDrag();
                return true;
            }
            return false;
        }

        @Override
        public boolean onScroll(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
            // Wheel zoom belongs exclusively to the preview while it is open.
            if (imagePreview.isActive()) {
                imagePreview.onScroll(toVirtualX(mouseX), toVirtualY(mouseY), layout().rect(), verticalAmount);
                return true;
            }
            // Wheel zooms the crop image around the circle centre while active.
            if (imageCropper.isActive()) {
                imageCropper.onScroll(layout().rect(), verticalAmount);
                return true;
            }
            if (colorPicker.isActive()) {
                colorPicker.onScroll(layout().rect(), verticalAmount);
                return true;
            }
            return false;
        }

        @Override
        public boolean onKey(int keyCode, int scanCode, int modifiers) {
            // The preview is modal: Esc dismisses it, every other key is swallowed.
            if (imagePreview.isActive()) {
                if (keyCode == 256) {
                    imagePreview.close();
                }
                return true;
            }
            // Esc cancels the crop; the server form can then receive the next key.
            if (imageCropper.capturesKeyboard()) {
                if (keyCode == 256) {
                    imageCropper.cancel();
                }
                return true;
            }
            if (colorPicker.isActive()) {
                if (colorPicker.isInputFocused()) {
                    // Focused hex input: Esc leaves the input (auto-applying a
                    // legal buffer), Backspace deletes, Ctrl+C/V copy and paste
                    // the hex; every other key stays swallowed by the modal.
                    if (keyCode == 256) {
                        colorPicker.blurInput();
                    } else if (keyCode == 259) {
                        colorPicker.onBackspace();
                    } else if (keyCode == SdlScreenInput.COPY && (modifiers & 2) != 0) {
                        feedback("atomchat.feedback.copied", copyToClipboard(colorPicker.copyHex()));
                    } else if (keyCode == SdlScreenInput.PASTE && (modifiers & 2) != 0) {
                        colorPicker.pasteHex(AtomChatScreen.this.minecraft.keyboardHandler.getClipboard());
                    }
                } else if (keyCode == 256) {
                    colorPicker.cancel();
                }
                return true;
            }
            return false;
        }

        @Override
        public boolean onChar(char chr, int modifiers) {
            // Nothing typed reaches the composer while the preview is up.
            if (imagePreview.isActive()) {
                return true;
            }
            if (imageCropper.capturesKeyboard()) return true;
            if (colorPicker.isActive()) {
                colorPicker.onChar(chr);
                return true;
            }
            return false;
        }
    }

    private InputHandler borrowedTextInput() {
        return new InputHandler() {
            @Override
            public boolean onKey(int keyCode, int scanCode, int modifiers) {
                // The profile signature editor borrows the composer field exactly
                // like the quick-phrase editor: Esc cancels, Enter commits,
                // everything else falls through to the normal chain (typing, IME
                // and backspace keep working on the borrowed field).
                if (profilePage.isSignatureEditing()) {
                    if (keyCode == 256) {
                        profilePage.endSignatureEdit(false);
                    } else if (keyCode == 257 || keyCode == 335) {
                        profilePage.endSignatureEdit(true);
                    } else {
                        return false;
                    }
                    return true;
                }
                // The quick-phrase panel borrows the composer field for text input,
                // so its key handling is narrow: while editing, Esc cancels and
                // Enter commits; everything else falls through to the normal
                // composer chain (typing, IME, backspace and history keep working).
                // Open but not editing, only Esc (close) is intercepted.
                if (quickPhrasePanel.isOpen()) {
                    if (quickPhrasePanel.isEditing()) {
                        if (keyCode == 256) {
                            endPhraseEdit(false);
                        } else if (keyCode == 257 || keyCode == 335) {
                            endPhraseEdit(true);
                        } else {
                            return false;
                        }
                        return true;
                    }
                    if (keyCode == 256) {
                        closePhrasePanel();
                    }
                    return keyCode == 256;
                }
                return false;
            }
        };
    }

    /**
     * Esc closes the whole AtomChat screen with its animated close — from any
     * page, including pushed sub-pages. Closing everything at once is the
     * intended design (confirmed by the author 2026-09-06); do not "fix" it
     * into a per-page pop.
     */
    private final class ScreenEscInput implements InputHandler {
        @Override
        public boolean onKey(int keyCode, int scanCode, int modifiers) {
            if (keyCode == 256 && editors.temporary()) { editors.close(); return true; }
            if (keyCode == 256) { // Esc: animated close
                dismissSuggestor();
                requestClose();
                return true;
            }
            return false;
        }
    }

    private record ScreenClick(NavPage page, Object action, Object detail) {}

    private static void playPointerSound() {
        com.atom.chat.audio.FeedbackSoundController.play(com.atom.chat.audio.FeedbackCue.BUTTON);
    }

    private ClickTarget screenClick(Object action, Object detail, Runnable activate) {
        return ClickTarget.action(new ScreenClick(topNav(), action, detail), activate);
    }

    private ClickTarget backTarget() {
        return new ClickTarget(new ScreenClick(topNav(), "back", null),
                ShellHeader::armBackPress, () -> {}, this::popPage);
    }

    private ClickTarget settingsClickTarget(float mx, float my, UiLayout pageLayout, ScrollController pageScroll) {
        SettingsSection section = topNav().section();
        int activeChip = settingsSectionPage.activeChipIndex(section);
        if (headerChrome.isActionVisible(topNav()) && headerChrome.adjacentButton().contains(mx, my)) {
            return new ClickTarget(new ScreenClick(topNav(), "settingsReset", activeChip),
                    ShellHeader::armActionPress, () -> {}, () -> {
                        settingsSectionPage.requestTabReset(section, (key, failed) -> feedback(key, failed), () -> {
                            if (panelEditor != null) {
                                panelEditor.followPanel(panelX(), panelY(), panelWidth(), panelHeight(),
                                        ScreenMetrics.vw(minecraft.getWindow()), ScreenMetrics.vh(minecraft.getWindow()));
                                panelEditor.finishAfterSettingsReset();
                            }
                        });
                        playPointerSound();
                    });
        }
        if (headerChrome.isVisibleBackButtonHit(mx, my)) return backTarget();

        int chip = settingsSectionPage.chipAt(section, mx, my, pageLayout);
        if (chip >= 0) {
            return new ClickTarget(new ScreenClick(topNav(), "settingsTab", chip),
                    () -> settingsSectionPage.setPressedChip(chip), () -> settingsSectionPage.setPressedChip(-1), () -> {
                        if (chip != settingsSectionPage.activeChipIndex(section))
                            composite.navigationDirection(chip < settingsSectionPage.activeChipIndex(section));
                        settingsSectionPage.selectChip(section, chip);
                        playPointerSound();
                    });
        }
        float scroll = pageScroll.getScrollY();
        if (!pageLayout.list.contains(mx, my)
                || settingsSectionPage.themesUnderPointer(mx, my, pageLayout, section, scroll)) return null;
        SettingsSectionPage.SliderHit slider = settingsSectionPage.sliderHit(mx, my, pageLayout, section, scroll);
        if (slider != null) {
            var setting = slider.row().slider();
            if (SettingsSectionPage.isInlineNumberSlider(setting.id()))
                return screenClick("numericSetting", setting.id(), () -> settingsSectionPage.beginNumberEdit(setting));
            if (slider.onKnob(mx, my, setting.normalize(setting.value()))) return null;
            int direction = mx < slider.track().x() + slider.track().w() / 2.0F ? -1 : 1;
            return screenClick("stepSetting", java.util.List.of(setting.id(), direction),
                    () -> settingsSectionPage.nudgeSlider(slider, direction));
        }
        SettingsSectionPage.ColorHit color = settingsSectionPage.colorHit(mx, my, pageLayout, section, scroll);
        if (color != null) {
            return settingsRowTarget(activeChip, color.color().id(), color.rowIndex(), () -> {
                colorPicker.open(color.color());
                playPointerSound();
            });
        }
        return SettingsDetailPage.rowClickTarget(settingsSectionPage, section, pageLayout, scroll, mx, my,
                AtomChatScreen::playPointerSound);
    }

    private ClickTarget settingsRowTarget(int chip, Object action, int index, Runnable activate) {
        return new ClickTarget(new ScreenClick(topNav(), "settingsRow", java.util.List.of(chip, action)),
                () -> settingsSectionPage.setPressedRow(index),
                () -> settingsSectionPage.setPressedRow(-1), activate);
    }

    private boolean pressSettingsControl(float mx, float my, UiLayout pageLayout, ScrollController pageScroll, int button) {
        if (button != 0) return true;
        SettingsSection section = topNav().section();
        float scroll = pageScroll.getScrollY();
        if (settingsSectionPage.themesPress(mx, my, pageLayout, section, scroll)) return true;
        SettingsSectionPage.SliderHit slider = settingsSectionPage.sliderHit(mx, my, pageLayout, section, scroll);
        if (slider != null && slider.onKnob(mx, my, slider.row().slider().normalize(slider.row().slider().value()))) {
            settingsSectionPage.beginSliderDrag(slider.index(), slider.row().slider(), slider.rowRect(), mx);
        }
        return true;
    }

    /** Root pages (conversation list / profile / settings): no composer, own scroll and rows. */
    private boolean overPageScrollbarTrack(UiLayout layout, float x, float y, ScrollController scroll) {
        // Fixed chips are painted above the scroll track in a settings section.
        if (topPage() == AppPage.SETTINGS_SECTION && y <= stationaryChromeBottom()) return false;
        return overScrollbarTrack(layout, x, y, scroll);
    }

    private final class RootPageInput implements InputHandler {
        @Override
        public ClickTarget clickTarget(double mouseX, double mouseY, int button) {
            if (isWorldChatPage()) return null;
            float mx = toVirtualX(mouseX), my = toVirtualY(mouseY);
            UiLayout pageLayout = listLayout();
            ScrollController pageScroll = listScroll();
            if (contextMenu.hasPlayerCardMenu()) {
                int visualRow = contextMenu.hitPlayerCardRow(mx, my);
                if (visualRow >= 0 && button == 0) {
                    var addonAction = contextMenu.addonActionAt(visualRow);
                    if (addonAction != null) return screenClick("playerMenuAddon",
                            java.util.List.of(addonAction.id(), contextMenu.currentOrLastPlayer()), () -> {
                                contextMenu.close();
                                addonAction.run();
                                playPointerSound();
                            });
                    int row = contextMenu.hostActionAt(visualRow);
                    if (row < 0) return ClickTarget.blocked();
                    return screenClick("playerMenu", java.util.List.of(row, contextMenu.currentOrLastPlayer()), () -> {
                        contextActions.performPlayerCardAction(row);
                        playPointerSound();
                        contextMenu.close();
                    });
                }
            }
            if (button == 0 && overPageScrollbarTrack(pageLayout, mx, my, pageScroll)) return null;
            if (topPage() == AppPage.SETTINGS_SECTION)
                return button == 0 ? settingsClickTarget(mx, my, pageLayout, pageScroll) : null;
            if (topPage() == AppPage.ADDON_DETAIL && button == 0
                    && headerChrome.isVisibleBackButtonHit(mx, my)) return backTarget();
            if (topPage() == AppPage.PROFILE_DETAIL) {
                if (button == 0 && headerChrome.isVisibleBackButtonHit(mx, my)) return backTarget();
                return profilePage.clickTarget(mx, my, detailLayout(), scrollSync.detailScroll().getScrollY(), button);
            }
            if (button == 0) {
                ClickTarget tab = bottomTabTarget(mx, my);
                if (tab != null) return tab;
                if (topPage() == AppPage.SETTINGS) {
                    NavPage page = settingsHomePage.hitEntry(mx, my, pageLayout, pageScroll.getScrollY());
                    if (page != null) return screenClick("settingsSection", page, () -> {
                        if (page.section() != null) openSettingsSection(page.section());
                        else pushNav(page);
                    });
                }
            }
            if (topPage() == AppPage.PROFILE)
                return profilePage.clickTarget(mx, my, pageLayout, pageScroll.getScrollY(), button);
            if (topPage() != AppPage.CHAT_LIST) return null;
            var channelFeed = conversationListPage.channelFeed();
            var activeChannel = channelFeed.active();
            if (activeChannel != null) {
                if (button != 0 || !channelFeed.hitBack(pageLayout, mx, my, pageScroll.getScrollY())) return null;
                return screenClick("channelBack", activeChannel.entry().key(), () -> {
                    channelFeed.close();
                    pageScroll.scrollTo(0, false);
                });
            }
            var hit = conversationListPage.hit(mx, my, pageLayout, pageScroll.getScrollY());
            if (hit == null) return null;
            Runnable action = switch (hit.row().kind()) {
                case DIVIDER -> button == 0 ? () -> {
                    conversationListPage.toggleGroup(hit.row());
                    playPointerSound();
                } : null;
                case PUBLIC -> button == 0 ? AtomChatScreen.this::openWorldChat : null;
                case CHANNEL -> button == 0 ? () -> {
                    if (channelFeed.open(hit.row().channel().entry().key())) pageScroll.scrollTo(0, false);
                } : null;
                case ADDON -> button == 0 ? () -> {
                    if (hit.row().contribution() instanceof com.atom.chat.api.ui.ConversationUi.Channel addon
                            && addon.available()) pushNav(NavPage.addonDetail(addon.pageId()));
                } : null;
                case PLAYER -> switch (button) {
                    case 0 -> () -> openPrivateChat(hit.row().player());
                    case 1 -> () -> {
                        contextMenu.openPlayerCard(hit.row().player(), mx, my);
                        playPointerSound();
                    };
                    default -> null;
                };
                default -> null;
            };
            if (action == null) return ClickTarget.blocked();
            return new ClickTarget(new ScreenClick(topNav(), "conversation", hit.row().clickIdentity()),
                    () -> conversationListPage.pulseRow(hit.index()), () -> {}, () -> {
                        contextMenu.close();
                        action.run();
                    });
        }

        @Override
        public boolean onClick(double mouseX, double mouseY, int button) {
            if (isWorldChatPage()) return false;
            float mx = toVirtualX(mouseX), my = toVirtualY(mouseY);
            UiLayout pageLayout = listLayout();
            ScrollController pageScroll = listScroll();
            if (contextMenu.hasPlayerCardMenu()) contextMenu.close();
            if (button == 0 && overPageScrollbarTrack(pageLayout, mx, my, pageScroll)) {
                pageScroll.beginDrag(my);
                return true;
            }
            if (topPage() == AppPage.SETTINGS_SECTION) return pressSettingsControl(mx, my, pageLayout, pageScroll, button);
            if (topPage().isAddon())
                return extensionPages.clicked(topNav(), pageLayout.list, mx, my, pageScroll.getScrollY(), button);
            return true;
        }

        @Override
        public boolean onDrag(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (isWorldChatPage()) {
                return false;
            }
            // Root pages have no world-chat selection state, but they do share the
            // scrollbar drag model; do not forward drags to the hidden composer.
            // An active slider drag owns the pointer until release; the value
            // follows the pointer's X even outside the row.
            if (settingsSectionPage.isDraggingThemeStrip()) {
                settingsSectionPage.dragThemeStrip(toVirtualX(mouseX), toVirtualY(mouseY),
                        settingsSectionPage.themesRowRect(listLayout(), topNav().section(),
                                listScroll().getScrollY()));
                if (!settingsSectionPage.isDraggingThemeStrip()) {
                    // The strip released a vertical flick: hand the gesture to
                    // the page list, starting from the current pointer.
                    listScroll().beginDrag(toVirtualY(mouseY));
                }
                return true;
            }
            if (settingsSectionPage.isDraggingSlider()) {
                UiLayout layout = listLayout();
                settingsSectionPage.dragSlider(layout, topNav().section(),
                        listScroll().getScrollY(), toVirtualX(mouseX));
                return true;
            }
            if (button == 0 && listScroll().isDragging()) {
                listScroll().dragTo(toVirtualY(mouseY), listLayout().list.h());
                return true;
            }
            return false;
        }

        @Override
        public boolean onRelease(double mouseX, double mouseY, int button) {
            if (isWorldChatPage()) {
                return false;
            }
            if (button == 0 && settingsSectionPage.isDraggingThemeStrip()) {
                settingsSectionPage.endThemeStrip(toVirtualX(mouseX), toVirtualY(mouseY), listLayout());
                return true;
            }
            if (button == 0 && settingsSectionPage.isDraggingSlider()) {
                settingsSectionPage.endSliderDrag();
                return true;
            }
            settingsSectionPage.setPressedRow(-1);
            settingsSectionPage.setPressedChip(-1);
            bottomTabBar.setPressedTab(-1);
            if (button == 0 && listScroll().isDragging()) {
                listScroll().endDrag();
                return true;
            }
            return false;
        }

        @Override
        public boolean onScroll(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
            if (isWorldChatPage()) {
                return false;
            }
            float mx = toVirtualX(mouseX);
            float my = toVirtualY(mouseY);
            if (contextMenu.scrollAt(mx, my, verticalAmount)) return true;
            // Dragging a slider must not scroll the list underneath it.
            if (settingsSectionPage.isDraggingSlider()) {
                return true;
            }
            if (topPage() == AppPage.SETTINGS_SECTION
                    && settingsSectionPage.scrollCardStrip(mx, my, listLayout(), topNav().section(),
                            listScroll().getScrollY(), (float) horizontalAmount, (float) verticalAmount)) {
                return true;
            }
            UiLayout.Rect pageList = listLayout().list;
            if (pageList.contains(mx, my)) {
                listScroll().wheel((float) verticalAmount);
                return listScroll().getMaxScroll() > 0.0F;
            }
            return false;
        }

        @Override
        public boolean onKey(int keyCode, int scanCode, int modifiers) {
            if (isWorldChatPage()) {
                return false;
            }
            // The profile signature editor borrows the composer field: while it
            // is active, key events fall through to the focused field (Esc and
            // Enter are handled earlier by ModalInput, so they never get here).
            if (profilePage.isSignatureEditing()) {
                return false;
            }
            // Root pages have no world-chat composer keyboard handling yet. The
            // vanilla chat key still opens the World Chat page from any root page:
            // replace with CHAT_LIST then push WORLD_CHAT so back returns to the
            // conversation list. All other keys are consumed so they never reach the
            // hidden ChatScreen chat field/history. (Esc is handled earlier by
            // ScreenEscInput: it closes the whole screen from any page by design.)
            if (isVanillaChatKey(scanCode)) {
                switchRoot(AppPage.CHAT_LIST);
                pushPage(AppPage.WORLD_CHAT);
            }
            return true;
        }

        @Override
        public boolean onChar(char chr, int modifiers) {
            // The signature editor borrows the composer field: typed characters
            // must reach it. Only possible on a root page, where the default
            // behaviour below is to swallow them.
            if (profilePage.isSignatureEditing()) {
                return false;
            }
            // Root pages do not own the composer, so typing must not reach the
            // hidden ChatScreen chat field.
            return !isWorldChatPage();
        }
    }

    /** World chat and private chats: composer, emoji panel, message list, context menus. */
    private final class WorldChatInput implements InputHandler {
        @Override
        public ClickTarget clickTarget(double mouseX, double mouseY, int button) {
            if ((button != 0 && button != 1) || !isWorldChatPage()) return null;
            float mx = toVirtualX(mouseX), my = toVirtualY(mouseY);
            UiLayout layout = layout();
            if (button == 1) {
                ClickTarget popup = popupTarget(layout, mx, my, button);
                if (popup != null) return popup;
                ClickTarget message = messageTarget(layout, mx, my, button);
                if (message != null) return message;
                return contextMenu.hasMessageMenu()
                        ? screenClick("dismissMessageMenu", contextMenu.currentRow().getId(), contextMenu::close)
                        : null;
            }
            if (headerChrome.isVisibleBackButtonHit(mx, my)) return backTarget();
            var custom = headerChrome.customAt(mx,my);
            if (custom != null) return new ClickTarget(new ScreenClick(topNav(), "headerSlot", custom),
                    () -> headerChrome.press(custom), () -> headerChrome.press(null), custom.button().action());
            if (topPage() == AppPage.WORLD_CHAT && headerChrome.isActionVisible(topNav()) && isFilterButtonHit(mx, my)) {
                return new ClickTarget(new ScreenClick(topNav(), "worldFilter", null), ShellHeader::armActionPress, () -> {}, () -> {
                    cycleWorldFilter();
                    playPointerSound();
                });
            }
            if (isPrivateReadOnly() && !composerTools.searching() && (layout.inputBar.contains(mx, my)
                    || layout.imageBtn.contains(mx, my) || layout.emojiBtn.contains(mx, my)
                    || layout.phraseBtn.contains(mx, my) || layout.sendBtn.contains(mx, my))) {
                return ClickTarget.blocked();
            }
            if (layout.builtInComposerButton(ComposerUi.EMOJI_BUTTON)
                    && layout.emojiBtn.contains(mx, my)) return composerButton(1, "emoji", emojiPanel.isOpen(), () -> {
                composer.setFocused(true);
                closePhrasePanel();
                reactionTarget = null;
                emojiPanel.toggle();
                playPointerSound();
            });
            if (layout.builtInComposerButton(ComposerUi.QUICK_PHRASES_BUTTON)
                    && layout.phraseBtn.contains(mx, my)) return composerButton(3, "quickPhrase", quickPhrasePanel.isOpen(), () -> {
                composer.setFocused(true);
                emojiPanel.close();
                if (quickPhrasePanel.isOpen()) closePhrasePanel();
                else quickPhrasePanel.open();
                playPointerSound();
            });
            ClickTarget popup = popupTarget(layout, mx, my, button);
            if (popup != null) return popup;
            ClickTarget menu = contextMenuTarget(mx, my);
            if (menu != null) return menu;
            if (overJumpLatest(layout, mx, my)) {
                return new ClickTarget(new ScreenClick(topNav(), "latestMessage", null),
                        scrollSync::pressJumpLatest, scrollSync::releaseJumpLatest, () -> {
                            dismissMessagePopups();
                            currentScroll().scrollToBottom(true);
                            playPointerSound();
                        });
            }
            for(var liveHit:messageListView.hits()) {
                var live=liveHit.message().liveBody();
                if(live!=null && messageListView.bubbleContains(liveHit,mx,my))
                    return screenClick("liveBody",liveHit.message().getId(),live::activate);
            }
            ClickTarget reaction = messageListView.reactionClickTarget(mx, my, () -> {
                dismissMessagePopups();
                playPointerSound();
            });
            if (reaction != null) return reaction;
            if (layout.builtInComposerButton(ComposerUi.SEND_BUTTON) && layout.sendBtn.contains(mx, my)) {
                return composerButton(2, "send", quickPhrasePanel.isEditing(), () -> {
                    dismissMessagePopups();
                    if (quickPhrasePanel.isEditing()) endPhraseEdit(true);
                    else if(editors.temporary()) {
                        var session=activeEditor();
                        if(session!=null && editors.temporary()) session.send();
                    } else sendMessage(composer.text());
                });
            }
            if (messageListView.loadEarlierHitAt(mx, my)) {
                return new ClickTarget(new ScreenClick(topNav(), "earlierMessages", null),
                        () -> messageListView.setLoadEarlierPressed(true),
                        () -> messageListView.setLoadEarlierPressed(false), () -> {
                            dismissMessagePopups();
                            messageListView.requestLoadEarlier();
                        });
            }
            ClickTarget card = cardActionTarget(mx, my);
            return card != null ? card : messageTarget(layout, mx, my, button);
        }

        private ClickTarget cardActionTarget(float x, float y) {
            var hit = messageListView.cardHitAt(x, y);
            if (hit == null) return null;
            var state = com.atom.chat.api.card.CardStateStore.get(hit.card().cardId());
            if (state != hit.state()) return ClickTarget.blocked();
            if (!com.atom.chat.card.CardActionExecutor.actionEnabled(hit.action(), state)) return ClickTarget.blocked();
            var id = new ScreenClick(topNav(), "shareCard", java.util.List.of(hit.messageId(), hit.action()));
            return new ClickTarget(id, () -> messageListView.setPressedCard(hit.messageId(), hit.action()),
                    () -> messageListView.setPressedCard(0, null), () -> {
                dismissMessagePopups();
                if (com.atom.chat.card.CardActionExecutor.execute(hit.card(), state, hit.action(), shareCardFeedback))
                    playPointerSound();
            });
        }

        private final com.atom.chat.card.CardActionExecutor.FeedbackSink shareCardFeedback =
                new com.atom.chat.card.CardActionExecutor.FeedbackSink() {
                    public void toast(String message) {
                        notificationJump.feedback("atomchat.card.notice", message, true);
                    }
                    public void suggestInComposer(String text) {
                        composer.setText(text);
                        composer.focus();
                    }
                    public void openUrl(String url) {
                        clickStyle(net.minecraft.network.chat.ClickEvent.Action.OPEN_URL, url);
                    }
                    public void runComponentCommand(String command) {
                        clickStyle(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, command);
                    }
                    private void clickStyle(net.minecraft.network.chat.ClickEvent.Action action, String value) {
                        defaultHandleGameClickEvent(action == net.minecraft.network.chat.ClickEvent.Action.OPEN_URL
                                ? new net.minecraft.network.chat.ClickEvent.OpenUrl(java.net.URI.create(value))
                                : new net.minecraft.network.chat.ClickEvent.RunCommand(value), minecraft, AtomChatScreen.this);
                    }
                };

        private ClickTarget popupTarget(UiLayout layout, float x, float y, int button) {
            var emoji = emojiPanel.clickTarget(layout, x, y, button, inserted -> {
                if (inserted == null || inserted.isEmpty()) return;
                if (reactionTarget != null) {
                    com.atom.chat.reaction.ReactionClient.toggle(reactionTarget, inserted);
                    emojiPanel.close();
                    reactionTarget = null;
                } else composer.append(inserted);
                playPointerSound();
            });
            return emoji != null ? emoji : quickPhrasePanel.clickTarget(layout, x, y, button, AtomChatScreen.this::handlePhraseAction);
        }

        private ClickTarget contextMenuTarget(float mx, float my) {
            ChatMessage selected = contextMenu.currentRow();
            if (selected == null) return null;
            int visualRow = contextMenu.hitRow(mx, my);
            if (visualRow < 0) return null;
            var addonAction = contextMenu.addonActionAt(visualRow);
            if (addonAction != null) return screenClick("messageMenuAddon",
                    java.util.List.of(selected.getId(), addonAction.id()), () -> {
                        contextMenu.close();
                        addonAction.run();
                        playPointerSound();
                    });
            boolean avatar = contextMenu.isAvatarMode();
            var itemAction = contextMenu.itemActionAt(visualRow);
            if (itemAction != null) {
                return screenClick("itemCardAction", java.util.List.of(selected.getId(), itemAction.id()), () -> {
                    contextMenu.close();
                    if (AtomChatConfig.get().shareCardsEnabled
                            && com.atom.chat.api.card.ItemCardActions.activate(selected.getCard(), itemAction.id())) {
                        playPointerSound();
                    }
                });
            }
            int row = contextMenu.hostActionAt(visualRow);
            if (row < 0) return ClickTarget.blocked();
            return screenClick("messageMenu", java.util.List.of(selected.getId(), avatar, row), () -> {
                if (avatar) {
                    contextActions.performAvatarMenuAction(row, menuMessageOf(selected));
                    playPointerSound();
                } else if (row == 0) {
                    boolean copied = copyToClipboard(selected.getContentText());
                    feedback("atomchat.feedback.copied", copied);
                    if (copied) playPointerSound();
                } else if (row == 1) {
                    replySlots.arm(selected);
                    playPointerSound();
                    composer.focus();
                } else if (row == ContextMenuController.rows(ContextMenuController.ContextMenuMode.BUBBLE,
                        Cicodes.extractImageUrl(selected.getRawText()) != null)
                        && com.atom.chat.reaction.ReactionClient.available(selected)) {
                    reactionTarget = selected;
                    closePhrasePanel();
                    emojiPanel.openReaction();
                    playPointerSound();
                } else {
                    saveImage(selected);
                    playPointerSound();
                }
                contextMenu.close();
            });
        }

        private ClickTarget messageTarget(UiLayout layout, float mx, float my, int button) {
            if (!layout.list.contains(mx, my)) return null;
            if (button == 0) {
                var picture = messageListView.imageHitAt(mx, my);
                if (picture != null && ImageLoader.get().get(picture.imageUrl(), false) != null) {
                    return screenClick("messageImage", java.util.List.of(picture.message().getId(), picture.imageUrl()), () -> {
                        Image bitmap = ImageLoader.get().get(picture.imageUrl(), false);
                        if (bitmap == null) return;
                        dismissMessagePopups();
                        imagePreviewMessage = picture.message();
                        imagePreview.open(bitmap);
                        messageWiring.clearClick();
                    });
                }
            }
            for (var hit : messageListView.hits()) {
                if (my < hit.y() || my > hit.bottom()) continue;
                ChatMessage message = hit.message();
                if (message == null) continue;
                boolean avatar = hit.avatarSize() > 0F && mx >= hit.avatarX()
                        && mx <= hit.avatarX() + hit.avatarSize() && my >= hit.avatarY()
                        && my <= hit.avatarY() + hit.avatarSize();
                if (button == 0 && avatar) {
                    return screenClick("avatarPoke", message.getId(), () -> {
                        dismissMessagePopups();
                        avatarWiring.handleAvatarClick(System.currentTimeMillis(), factsOf(message), hit.index());
                    });
                }
                if (button != 1) continue;
                if (avatar && ContextMenuActions.canOpenAvatarMenu(menuMessageOf(message)) && !message.isIdentityUnknown()) {
                    return screenClick("avatarMenu", message.getId(), () -> toggleMessageMenu(message, true, mx, my));
                }
                if (!message.isSystem() && messageListView.bubbleContains(hit, mx, my)) {
                    return screenClick("bubbleMenu", message.getId(), () -> toggleMessageMenu(message, false, mx, my));
                }
            }
            return null;
        }

        private void toggleMessageMenu(ChatMessage message, boolean avatar, float mx, float my) {
            ChatMessage previous = contextMenu.currentRow();
            boolean sameMenu = previous != null && previous.getId() == message.getId()
                    && (!avatar || contextMenu.isAvatarMode());
            dismissMessagePopups();
            if (!sameMenu) {
                if (avatar) contextMenu.openAvatar(menuSubjectOf(message, true), mx, my);
                else contextMenu.openBubble(menuSubjectOf(message, false), mx, my);
            }
            playPointerSound();
        }

        private ClickTarget composerButton(int index, Object action, Object detail, Runnable activate) {
            return new ClickTarget(new ScreenClick(topNav(), action, detail), () -> {
                primitives.pressButton(index);
                primitives.setButtonHeld(index);
            }, () -> primitives.setButtonHeld(-1), activate);
        }

        private void dismissMessagePopups() {
            if (emojiPanel.isOpen()) {
                emojiPanel.close();
                reactionTarget = null;
            }
            if (quickPhrasePanel.isOpen()) closePhrasePanel();
            if (contextMenu.hasMessageMenu()) contextMenu.close();
        }

        @Override
        public boolean onClick(double mouseX, double mouseY, int button) {
            if (!isWorldChatPage()) {
                return false;
            }
            float mx = toVirtualX(mouseX);
            float my = toVirtualY(mouseY);
            float panelX = panelX();
            float panelY = panelY();
            UiLayout layout = layout();

            // Vanilla suggestion layer gets first pick on clicks too (prevents click-through).
            if (suggestorWiring.mouseClicked((int) mouseX, (int) mouseY, button)) {
                return true;
            }

            // Private read-only pages (offline/blocked) must not let the composer
            // buttons or the text field take focus.
            if (isPrivateReadOnly() && !composerTools.searching()
                    && (layout.inputBar.contains((float) mx, (float) my)
                    || layout.imageBtn.contains((float) mx, (float) my)
                    || layout.emojiBtn.contains((float) mx, (float) my)
                    || layout.phraseBtn.contains((float) mx, (float) my)
                    || layout.sendBtn.contains((float) mx, (float) my))) {
                return true;
            }

            boolean dismissingCompletion = button == 0 && composer.focused() && suggestorWiring.hasVisiblePopup();
            dismissMessagePopups();
            dismissSuggestor();
            if (button == 0 && layout.inputBar.contains((float) mx, (float) my)) {
                if (activeEditor() != null) {
                    editorHost.focus(true);
                    return editorPointer(ChatEditor.Phase.DOWN,(float)mx,(float)my);
                }
                composer.setFocused(true);
                setFocused(input);
                input.setFocused(true);
                // Click-to-position / drag-select on the multi-line Skia input:
                // map the virtual point to a text index ourselves (the hidden
                // EditBox geometry is caret-shifted and single-line, useless here).
                int idx = composerPointer.caretIndexAt(layout, (float) mx, (float) my);
                if ((InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                        || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) && composerPointer.dragAnchor() >= 0) {
                    input.setHighlightPos(idx);
                } else {
                    composerPointer.setDragAnchor(idx);
                    input.moveCursorTo(idx, false);
                }
                composerPointer.setDragging(true);
                return true;
            }
            // Scrollbar drag start
            if (button == 0 && overScrollbarTrack(layout, mx, my, currentScroll())) {
                clearComposerFocus();
                currentScroll().beginDrag(my);
                return true;
            }

            // Arm a click candidate for every left press before message interactions.
            // This covers clickable sender names and any clickable span outside bubble
            // text; the text-line branch below may overwrite it with the same result.
            if (button == 0) {
                messageWiring.armClickAt(mx, my);
            }

            for (MessageListView.MessageHit hit : messageListView.hits()) {
                if (my < hit.y() || my > hit.bottom()) {
                    continue;
                }
                if (button == 0) {
                    List<MessageListView.MessageTextLine> textLines = messageListView.textLinesForHit(hit);
                    for (MessageListView.MessageTextLine line : textLines) {
                        if (line.contains(mx, my)) {
                            // Remember any clickable run under the mouse before the
                            // selection anchor is armed. Dragging from this point will
                            // select text instead of firing the click; a clean click
                            // (no drag) will fire it on mouse release.
                            messageWiring.armClickAt(mx, my);
                            clearComposerFocus();
                            messageListView.beginSelection(hit, line, mx);
                            return true;
                        }
                    }
                }
            }
            if (dismissingCompletion && layout.rect().contains(mx, my) && !messageWiring.hasPendingClick()) {
                return true;
            }
            clearComposerFocus();
            return false;
        }

        private void clearComposerFocus() {
            composer.setFocused(false);
            setFocused(null);
            input.setFocused(false);
        }

        @Override
        public boolean onDrag(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!isWorldChatPage()) {
                return false;
            }
            // Input drag selection: extend from the press anchor to the pointer.
            if (button == 0 && editorPointer(ChatEditor.Phase.DRAG,toVirtualX(mouseX),toVirtualY(mouseY))) return true;
            if (composerPointer.dragging() && button == 0 && input != null) {
                int idx = composerPointer.caretIndexAt(layout(), toVirtualX(mouseX), toVirtualY(mouseY));
                input.setHighlightPos(idx);
                return true;
            }
            // Any drag while a click is pending must suppress the click-on-release,
            // including drags that do not start a text selection (e.g. name bars).
            if (button == 0 && messageWiring.hasPendingClick()) {
                messageWiring.markMoved();
            }
            if (button == 0 && messageListView.isSelecting()) {
                float mx = toVirtualX(mouseX);
                float my = toVirtualY(mouseY);
                // Consumed on every drag while selecting (matching the original
                // block, which always returned true); the view keeps the focus
                // update and selectionMoved bookkeeping internally.
                if (messageListView.dragSelection(mx, my)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean onRelease(double mouseX, double mouseY, int button) {
            if (button == 0 && editorPointer(ChatEditor.Phase.UP,toVirtualX(mouseX),toVirtualY(mouseY))) return true;
            if (!isWorldChatPage()) {
                return false;
            }
            // The composer buttons live in THIS handler, so their held-press state
            // is cleared here: parked in RootPageInput.onRelease it never ran (the two
            // guards are opposites) and the button stayed squashed at 0.92.
            primitives.setButtonHeld(-1);
            // Same for the folded-history capsule and the jump-to-latest FAB: both
            // are armed on press and must be released here, or the bounce never
            // gets its release half.
            messageListView.setLoadEarlierPressed(false);
            scrollSync.releaseJumpLatest();
            if (button == 0) {
                float mx = toVirtualX(mouseX);
                float my = toVirtualY(mouseY);
                boolean wasSelecting = messageListView.isSelecting();
                ClickableSpan pending = messageWiring.takePending();
                boolean shouldClick = messageWiring.shouldFireClick(pending, mx, my);
                if (wasSelecting) {
                    messageListView.endSelection();
                }
                messageWiring.clearMoved();
                if (composerPointer.dragging()) {
                    composerPointer.setDragging(false);
                }
                if (shouldClick) {
                    if (pending.style().getClickEvent() != null)
                    defaultHandleGameClickEvent(pending.style().getClickEvent(), minecraft, AtomChatScreen.this);
                    return true;
                }
                if (wasSelecting) {
                    return true;
                }
            }
            if (currentScroll().isDragging() && button == 0) {
                currentScroll().endDrag();
                return true;
            }
            return false;
        }

        @Override
        public boolean onScroll(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
            if (!isWorldChatPage()) {
                return false;
            }
            float mx = toVirtualX(mouseX);
            float my = toVirtualY(mouseY);
            if (contextMenu.scrollAt(mx, my, verticalAmount)) return true;
            // Suggestion popup scrolls first when open.
            if (suggestorWiring.mouseScrolled(mouseX,mouseY,verticalAmount)) {
                return true;
            }
            if (emojiPanel.isOpen() && emojiPanel.overPanel(layout(), mx, my)) {
                emojiPanel.scroll(layout(), verticalAmount);
                return true;
            }
            if (quickPhrasePanel.isOpen() && quickPhrasePanel.overPanel(layout(), mx, my)) {
                quickPhrasePanel.scroll(layout(), verticalAmount);
                return true;
            }
            UiLayout.Rect list = layout().list;
            if (list.contains(mx, my)) {
                currentScroll().wheel((float) verticalAmount);
                return true;
            }
            return false;
        }

        @Override
        public boolean onKey(int keyCode, int scanCode, int modifiers) {
            if (composerTools.searching()) return false;
            var editor = activeEditor();
            if (editor != null) {
                if (editors.temporary() || editorHost.focused()) editor.key(editorHost,keyCode,scanCode,modifiers);
                return true;
            }
            if (!isWorldChatPage()) {
                return false;
            }
            if (isPrivateReadOnly()) {
                return true;
            }
            // Copy selected message text before the vanilla field/suggestion layer
            // consumes Ctrl+C. An empty result (endpoints scrolled out of the
            // drawn window and nothing in the feed) falls through to the input
            // field's own copy instead of swallowing the key.
            if (keyCode == SdlScreenInput.COPY && (modifiers & 2) != 0 && messageListView.hasSelection()) {
                String copied = messageListView.copySelection();
                if (!copied.isEmpty()) {
                    feedback("atomchat.feedback.copied", copyToClipboard(copied));
                    return true;
                }
                return false;
            }
            // Ctrl+V with a picture on the clipboard. MC's clipboard API only hands
            // out strings, so the vanilla field would paste nothing at all; that
            // flavour has to be intercepted before it gets that far.
            if (keyCode == SdlScreenInput.PASTE && (modifiers & 2) != 0) {
                DataFlavor flavor = ClipboardImages.peek();
                if (flavor != null) {
                    pasteFromClipboard(flavor);
                    return true;
                }
            }
            // Vanilla suggestion layer gets first pick (Tab/arrows over the popup).
            if (suggestorWiring.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            if (keyCode == 257 || keyCode == 335) { // Enter
                if (composer.focused()) {
                    sendMessage(composer.text());
                }
                return true;
            }
            // Up/Down become caret navigation as soon as the text wraps onto a second
            // line (>= INPUT_MAX_LINES). Once multiline, Up/Down never fall back to
            // vanilla chat history — that remains a single-line behaviour.
            if (composer.focused() && composer.fieldFocused() && (keyCode == 265 || keyCode == 264)) {
                List<String> lines = composer.wrappedInput(layout().inputTextMaxWidth());
                if (lines.size() >= UiTokens.INPUT_MAX_LINES) {
                    int caret = composer.caretIndex();
                    int row = ComposerInput.caretLine(lines, caret);
                    int target = (keyCode == 265) ? row - 1 : row + 1;
                    if (target >= 0 && target < lines.size()) {
                        int rowStart = 0;
                        for (int i = 0; i < row; i++) {
                            rowStart += lines.get(i).length();
                        }
                        int targetStart = 0;
                        for (int i = 0; i < target; i++) {
                            targetStart += lines.get(i).length();
                        }
                        // Move straight up/down at the same visual column, clamped to
                        // the target line's length (standard text-editor behaviour).
                        int col = Mth.clamp(caret - rowStart, 0, lines.get(row).length());
                        int pos = targetStart + Math.min(col, lines.get(target).length());
                        input.moveCursorTo(pos, false);
                    }
                    return true;
                }
            }
            // Falls through to super (ChatScreen): the focused chatField consumes
            // backspace/ctrl+v/arrows/IME input; up/down drive vanilla chat history.
            return false;
        }

        @Override
        public boolean onChar(char chr, int modifiers) {
            var editor = activeEditor();
            if (editor != null) {
                if (editorHost.focused()) editor.character(editorHost,chr,modifiers);
                return true;
            }
            if (!isWorldChatPage()) {
                return false;
            }
            return false;
        }
    }
}
