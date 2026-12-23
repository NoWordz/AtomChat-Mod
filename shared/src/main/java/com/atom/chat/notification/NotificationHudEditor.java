package com.atom.chat.notification;

import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.ChatHudPreview;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.ClientHotReload;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.LayoutTokens;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.types.Rect;
import java.util.function.Function;

/** Full-viewport layout editor. Its preview never enqueues or renews a real notice. */
public final class NotificationHudEditor {
    public enum Action { NONE, SAVE, CANCEL }
    private final Function<String,String> translate;
    private NotificationHudEditorModel model;
    private NotificationHudEditorModel chatModel;
    private Placement originalBanner, originalChat;
    private record Placement(NotificationHudLayout.Anchor anchor, float x, float y, float scale) {
        static Placement of(NotificationHudEditorModel model, float units) {
            return new Placement(model.anchor(), model.offsetX() / units, model.offsetY() / units, model.scale());
        }
    }

    private Placement chatPlacement() {
        return chatCustomized ? Placement.of(chatModel, chatModelRatio) : new Placement(null, 0, 0, 1);
    }
    private ChatHudPlacement.Metrics chatMetrics;
    private ChatHudPreview chatPreview;
    private float guiToCanvas = 1F;
    private float chatModelWidth, chatModelHeight, chatModelRatio = 1F;
    private boolean chatSelected, chatCustomized, chatLoaded;
    private String shortcut = "";
    private float baseWidth;
    private float progress;
    private boolean closing;
    public void requestClose(){closing=true;}
    public boolean closing(){return closing;}
    public boolean closed(){return closing&&progress<=.001f;}
    private long lastFrame;
    private float frameDt=16;
    private final com.atom.chat.ui.ConfirmationSurface.Button[] buttons = java.util.stream.IntStream.range(0, 5)
            .mapToObj(i -> new com.atom.chat.ui.ConfirmationSurface.Button())
            .toArray(com.atom.chat.ui.ConfirmationSurface.Button[]::new);
    private final float baseHeight=NotificationBanner.bannerHeight();
    public NotificationHudEditor(Function<String,String> translate) { this.translate=translate; }
    public void selectChat() { chatSelected = true; }

    public void configureChat(ChatHudPlacement.Metrics metrics, float guiToCanvas, String shortcut) {
        this.chatMetrics = metrics;
        this.guiToCanvas = guiToCanvas;
        this.shortcut = shortcut;
    }

    private boolean hasComponents() {
        return chatMetrics != null && !com.atom.chat.onboarding.TutorialSandbox.active();
    }

    private NotificationHudEditorModel selected() {
        return chatSelected && chatModel != null && hasComponents() ? chatModel : model;
    }

    private NotificationHudEditorLayout layout(float width, float height) {
        var current = selected();
        var other = hasComponents() ? (current == model ? chatModel : model).bounds(width, height).rect() : null;
        return NotificationHudEditorLayout.of(width, height, current.bounds(width, height).rect(), other, hasComponents());
    }

    private void ensureModel(float width) {
        float next=NotificationBanner.hudBaseWidth(width);
        var cfg=AtomChatConfig.get();
        if (model == null || next != baseWidth) {
            var anchor=model==null?cfg.notificationHudPosition:model.anchor();
            float x=model==null?UiTokens.s(cfg.notificationHudOffsetX):model.offsetX();
            float y=model==null?UiTokens.s(cfg.notificationHudOffsetY):model.offsetY();
            float scale=model==null?cfg.notificationHudScale:model.scale();
            baseWidth=next;
            model=new NotificationHudEditorModel(baseWidth,baseHeight,UiTokens.PANEL_TOP_GAP,anchor,x,y,scale);
            if (originalBanner == null) {
                ClientHotReload.editing(true);
                originalBanner = Placement.of(model, UiTokens.SCALE);
            }
        }
        if (!hasComponents()) return;
        if (!chatLoaded) {
            chatCustomized = cfg.chatHudPosition != null;
            chatLoaded = true;
        }
        var defaults = chatMetrics.defaultBounds();
        float chatWidth = defaults.w() * guiToCanvas;
        float chatHeight = defaults.h() * guiToCanvas;
        if (chatModel == null || chatWidth != chatModelWidth || chatHeight != chatModelHeight || chatModelRatio != guiToCanvas) {
            var anchor = chatModel != null ? chatModel.anchor() : cfg.chatHudPosition;
            float x = chatModel != null ? chatModel.offsetX() / chatModelRatio : cfg.chatHudOffsetX;
            float y = chatModel != null ? chatModel.offsetY() / chatModelRatio : cfg.chatHudOffsetY;
            float margin = LayoutTokens.HUD_MARGIN_GUI;
            if (!chatCustomized) {
                anchor = NotificationHudLayout.Anchor.BOTTOM_LEFT;
                x = defaults.x() - margin;
                y = 0F;
            }
            chatModel = new NotificationHudEditorModel(chatWidth, chatHeight, margin * guiToCanvas,
                    anchor, x * guiToCanvas, y * guiToCanvas,
                    chatModel != null ? chatModel.scale() : chatCustomized ? cfg.chatHudScale : 1F);
            chatModelWidth = chatWidth;
            chatModelHeight = chatHeight;
            chatModelRatio = guiToCanvas;
            if (originalChat == null) originalChat = chatPlacement();
        }
        if (chatPreview == null) chatPreview = new ChatHudPreview(translate);
    }
    public void render(Canvas canvas,float width,float height,float mouseX,float mouseY) {
        long now=System.nanoTime();float dt=lastFrame==0?16:Math.min(50,(now-lastFrame)/1_000_000f);lastFrame=now;
        render(canvas,width,height,mouseX,mouseY,dt);
    }
    public void render(Canvas canvas,float width,float height,float mouseX,float mouseY,float dt) {
        ensureModel(width);frameDt=Math.max(0,dt);
        progress=com.atom.chat.ui.UiMotion.approach(progress,closing?0:1,frameDt,com.atom.chat.ui.Animations.ms(com.atom.chat.ui.UiMotion.POPUP_MS));
        int saved=canvas.save();
        try(Paint opacity=new Paint().setAlphaf(progress)) {
        canvas.saveLayer(Rect.makeXYWH(0,0,width,height),opacity);
        CornerGeometry.drawRoundedRect(canvas,0,0,width,height,0,0x66000000);
        var placement=model.bounds(width,height);
        var current = selected();
        var box = current.bounds(width, height).rect();
        try(Paint guide=new Paint().setAntiAlias(true).setColor(0x667AC8FF).setStrokeWidth(1).setMode(PaintMode.STROKE)) {
            canvas.drawLine(width/2,0,width/2,height,guide);
            canvas.drawLine(0,height/2,width,height/2,guide);
            for(var anchor:NotificationHudLayout.Anchor.values()) {
                float margin = current == model ? UiTokens.PANEL_TOP_GAP : LayoutTokens.HUD_MARGIN_GUI * guiToCanvas;
                var r=NotificationHudLayout.rect(width,height,box.w(),box.h(),margin,anchor,0,0);
                float x=r.x()+r.w()/2, y=r.y()+r.h()/2;
                canvas.drawCircle(x,y,UiTokens.EDGE_CONTROL_INSET,guide);
            }
        }
        canvas.save();
        try {
            canvas.translate(placement.rect().x(), placement.rect().y());
            canvas.scale(placement.scale(),placement.scale());
            NotificationBanner.INSTANCE.renderPreview(canvas,baseWidth);
        } finally { canvas.restore(); }
        if (hasComponents()) {
            var chat = chatModel.bounds(width, height);
            var chatBox = chat.rect();
            var guiBounds = new UiLayout.Rect(chatBox.x() / guiToCanvas, chatBox.y() / guiToCanvas,
                    chatBox.w() / guiToCanvas, chatBox.h() / guiToCanvas);
            chatPreview.draw(canvas, chatMetrics, ChatHudPlacement.forBounds(guiBounds, chatMetrics.width(), chat.scale()),
                    guiToCanvas, shortcut, chatCustomized);
        }
        int accent=AtomChatConfig.get().accentColor;
        try(Paint border=new Paint().setAntiAlias(true).setColor(accent).setMode(PaintMode.STROKE).setStrokeWidth(1)) {
            canvas.drawRect(Rect.makeXYWH(box.x(),box.y(),box.w(),box.h()),border);
        }
        var layout=layout(width,height);
        for (int i = current == model ? 3 : 0; i < 4; i++) {
            var handle = layout.corner(box, i);
            CornerGeometry.drawRoundedRect(canvas,handle.x(),handle.y(),handle.w(),handle.h(),UiTokens.EDGE_CONTROL_INSET,accent);
        }
        var toolbar=layout.toolbar();
        int fill=UiTokens.floatSurfaceFill(AtomChatAppearance.theme()), ink=UiTokens.onFloatSurface(fill);
        com.atom.chat.ui.ConfirmationSurface.surface(canvas,toolbar,progress);
        fill=0xFF20242E;ink=0xFFFFFFFF;
        String title=text("title")+" · "+translate.apply(current.anchor().key());
        title += " · "+Math.round(current.bounds(width, height).scale()*100)+"%";
        float cx=toolbar.x()+toolbar.w()/2;
        drawFitted(canvas,title,cx,toolbar.y()+UiTokens.PANEL_BOTTOM_PAD,toolbar.w()-UiTokens.PANEL_BOTTOM_PAD*2,UiTokens.SETTINGS_TILE_TITLE,ink);
        String hint = com.atom.chat.onboarding.TutorialSandbox.active()
                ? translate.apply("atomchat.tutorial.hud_editor") : text(current == model ? "hint" : "chat.hint");
        drawFitted(canvas,hint,cx,toolbar.y()+UiTokens.ACTION_BUTTON_SIZE,toolbar.w()-UiTokens.PANEL_BOTTOM_PAD*2,UiTokens.FONT_BUTTON,UiTokens.onFloatSurfaceSecondary(fill));
        if (hasComponents()) {
            button(canvas,3,layout.bannerChoice(),text("banner"),current == model,mouseX,mouseY);
            button(canvas,4,layout.chatChoice(),text("chat"),current == chatModel,mouseX,mouseY);
        }
        button(canvas,0,layout.reset(),text("reset"),false,mouseX,mouseY);
        button(canvas,1,layout.cancel(),text("cancel"),false,mouseX,mouseY);
        button(canvas,2,layout.save(),text("save"),true,mouseX,mouseY);
        } finally {canvas.restoreToCount(saved);}
    }
    private static void drawFitted(Canvas canvas,String text,float x,float y,float width,float size,int color) {
        var font=FontManager.font(size);
        String fitted=SkiaFontRenderer.truncate(font,text,Math.max(0,width));
        SkiaFontRenderer.drawTextCentered(canvas,font,fitted,x,y,color);
    }
    private void button(Canvas canvas,int index,UiLayout.Rect r,String label,boolean primary,float mx,float my) {
        buttons[index].draw(canvas,r,label,primary,false,false,r.contains(mx,my),frameDt,progress);
    }
    public com.atom.chat.ui.input.ClickTarget actionTarget(float x,float y,float width,float height,int button,
                                                            java.util.function.Consumer<Action> activate) {
        if(button!=0||closing) return null;
        ensureModel(width);
        var layout=layout(width,height);
        int index=layout.save().contains(x,y)?2:layout.cancel().contains(x,y)?1:layout.reset().contains(x,y)?0:-1;
        if (index < 0 && hasComponents()) {
            if (layout.bannerChoice().contains(x,y)) index = 3;
            else if (layout.chatChoice().contains(x,y)) index = 4;
        }
        if(index<0) return null;
        var buttonState = buttons[index];
        return new com.atom.chat.ui.input.ClickTarget(java.util.List.of(selected(),index),
                () -> buttonState.hold(true), () -> buttonState.hold(false),
                () -> activate.accept(click(x,y,width,height,button)));
    }

    public Action click(float x,float y,float width,float height,int button) {
        ensureModel(width);
        if(button!=0||closing) return Action.NONE;
        var current = selected();
        var box=current.bounds(width,height).rect();
        var layout=layout(width,height);
        if(layout.save().contains(x,y)) {buttons[2].press();return Action.SAVE;}
        if(layout.cancel().contains(x,y)) {buttons[1].press();return Action.CANCEL;}
        if(layout.reset().contains(x,y)) {
            buttons[0].press();
            if (current == chatModel) {
                chatCustomized = false;
                chatModel = null;
                ensureModel(width);
            } else {
                model.reset();
            }
            return Action.NONE;
        }
        if (hasComponents() && layout.bannerChoice().contains(x,y)) {
            buttons[3].press();
            release();
            chatSelected = false;
            return Action.NONE;
        }
        if (hasComponents() && layout.chatChoice().contains(x,y)) {
            buttons[4].press();
            release();
            chatSelected = true;
            return Action.NONE;
        }
        if(layout.toolbar().contains(x,y)) return Action.NONE;
        if (current == chatModel) {
            for (int i = 0; i < 4; i++) {
                if (layout.corner(box, i).contains(x, y)) {
                    current.beginCorner(x, y, width, height, i);
                    return Action.NONE;
                }
            }
        }
        boolean resize=current == model && layout.handle().contains(x,y);
        if(resize || box.contains(x,y)) current.begin(x,y,width,height,resize);
        else if (hasComponents()) {
            var other = current == model ? chatModel : model;
            if (other.bounds(width, height).rect().contains(x,y)) {
                chatSelected = other == chatModel;
                other.begin(x,y,width,height,false);
            }
        }
        return Action.NONE;
    }
    public void drag(float x,float y,float width,float height) {
        if (closing) return;
        ensureModel(width);
        var current = selected();
        if (current == chatModel && current.dragging()) chatCustomized = true;
        current.drag(x,y,width,height);
    }
    public void release() {
        if (model != null) model.end();
        if (chatModel != null) chatModel.end();
    }
    public void nudge(float x,float y) {
        if (closing || model == null) return;
        var current = selected();
        if (current == chatModel) chatCustomized = true;
        current.nudge(x,y);
    }
    public void save() {
        if(model==null) return;
        var banner = Placement.of(model, UiTokens.SCALE);
        var chat = chatModel == null ? null : chatPlacement();
        if (banner.equals(originalBanner) && java.util.Objects.equals(chat, originalChat)) return;
        // A nudge of one component is not permission to restore the other component,
        // or even the other axis, from the values shown when the editor opened.
        var cfg = AtomChatConfig.get();
        if (banner.anchor != originalBanner.anchor) cfg.notificationHudPosition = banner.anchor;
        if (banner.x != originalBanner.x) cfg.notificationHudOffsetX = banner.x;
        if (banner.y != originalBanner.y) cfg.notificationHudOffsetY = banner.y;
        if (banner.scale != originalBanner.scale) cfg.notificationHudScale = banner.scale;
        if (chat != null) {
            if (chat.anchor != originalChat.anchor) cfg.chatHudPosition = chat.anchor;
            if (chat.x != originalChat.x) cfg.chatHudOffsetX = chat.x;
            if (chat.y != originalChat.y) cfg.chatHudOffsetY = chat.y;
            if (chat.scale != originalChat.scale) cfg.chatHudScale = chat.scale;
        }
        if (AtomChatConfig.saveChecked(cfg)) {
            originalBanner = banner;
            originalChat = chat;
        }
    }
    public void close() {
        if (originalBanner != null) ClientHotReload.editing(false);
        if (chatPreview != null) chatPreview.clear();
    }
    private String text(String name) { return translate.apply("atomchat.notify.editor."+name); }
}
