package atomchatreplay;

import com.atom.chat.avatar.CropControls;
import com.atom.chat.avatar.ImageCropper;
import com.atom.chat.avatar.WallpaperCropEdit;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.nav.AppPage;
import com.atom.chat.pack.PublicChatAvatar;
import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.settings.SettingsActions;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.theme.AppearancePresetStore;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.atom.chat.wallpaper.WallpaperStore;
import com.mojang.blaze3d.platform.InputConstants;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Runs the appearance interactions and captures images from the actual game framebuffer. */
final class AppearanceSmoke {
    private static final Path OUTPUT = Path.of("appearance-smoke");
    private static final String NAME = "海岸 𠮷";
    private static final MouseButtonInfo LEFT = new MouseButtonInfo(0, 0);
    private static final AtomicInteger CAPTURES = new AtomicInteger();
    private static volatile IOException screenshotFailure;
    private static byte[] publicAvatar;
    private static AtomChatScreen screen;
    private static int stage;
    private static long next;

    private AppearanceSmoke() {}

    static void advance(Minecraft client, long now) {
        if (screenshotFailure != null) throw new IllegalStateException("Could not record appearance screenshot", screenshotFailure);
        if (now < next) return;
        next = now + 450_000_000L;
        try {
            switch (stage) {
                case 0 -> {
                    // The panel key ignores a press while the terrain-loading screen is active.
                    if (client.gui.screen() != null) return;
                    openPanel();
                }
                case 1 -> openWallpaper(client);
                case 2 -> {
                    if (crop().frame() == null) return;
                    composeWallpaper(client);
                }
                case 3 -> captureAndConfirm(client);
                case 4 -> openPreset();
                case 5 -> NAME.codePoints().forEach(value -> screen.charTyped(new CharacterEvent(value)));
                case 6 -> savePreset(client);
                case 7 -> checkPreset(client);
                case 8 -> capture(client, "04-saved-preset.png");
                case 9 -> cropper().open(OUTPUT.resolve("wallpaper.png"), true, 0, 0, "avatar");
                case 10 -> zoomAvatar(client);
                case 11 -> capture(client, "05-custom-avatar.png");
                case 12 -> click(client, coordinate(cropper(), "cancelCx", layout().rect()),
                        coordinate(cropper(), "btnCy", layout().rect()));
                case 13 -> cropper().openPublicChatAvatar(OUTPUT.resolve("wallpaper.png"), image -> publicAvatar = image);
                case 14 -> zoomAvatar(client);
                case 15 -> capture(client, "06-public-avatar.png");
                case 16 -> click(client, coordinate(cropper(), "confirmCx", layout().rect()),
                        coordinate(cropper(), "btnCy", layout().rect()));
                case 17 -> verifyPublicAvatar();
                case 18 -> AtomChatConfig.get().panelOpacity = 1F;
                case 19 -> capture(client, "07-wallpaper-full.png");
                case 20 -> AtomChatConfig.get().panelOpacity = .4F;
                case 21 -> capture(client, "08-wallpaper-dim.png");
                default -> {
                    if (CAPTURES.get() < 8) return;
                    System.out.println("ATOMCHAT_R3_APPEARANCE_SMOKE_COMPLETE");
                    System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
                    client.stop();
                }
            }
            stage++;
        } catch (IOException | ReflectiveOperationException failure) {
            throw new IllegalStateException("Appearance smoke failed at stage " + stage, failure);
        }
    }

    private static void openPanel() throws IOException {
        Files.createDirectories(OUTPUT);
        KeyMapping.click(InputConstants.getKey(new KeyEvent(InputConstants.KEY_Y, 0, 0)));
    }

    private static void openWallpaper(Minecraft client) throws IOException, ReflectiveOperationException {
        require(client.gui.screen() instanceof AtomChatScreen, "the real open key opens AtomChat");
        screen = (AtomChatScreen) client.gui.screen();
        var layout = layout();
        var panel = layout.rect();
        float inset = com.atom.lib.design.atomchat.UiTokens.LIST_PAD_X;
        require(panel.w() > panel.h(), "the fixture opens a wide panel");
        require(Math.abs(layout.header.x() - (panel.x() + inset)) < .01F
                && Math.abs(layout.header.right() - (panel.right() - inset)) < .01F,
                "the header keeps its original insets across the full panel");
        require(layout.list.x() == layout.header.x() && layout.list.w() == layout.header.w(),
                "the list and header share the same full-width column");
        capture(client, "01-full-width-content.png");
        screen.switchRoot(AppPage.SETTINGS);
        screen.openSettingsSection(SettingsSection.APPEARANCE);
        var file = OUTPUT.resolve("wallpaper.png");
        var fixture = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < fixture.getHeight(); y++) {
            for (int x = 0; x < fixture.getWidth(); x++) {
                fixture.setRGB(x, y, x < 320 ? 0x357a9c : 0xe29460);
            }
        }
        if (!ImageIO.write(fixture, "png", file.toFile())) throw new IOException("PNG encoder unavailable");
        var actions = field(screen, "settingsActions", SettingsActions.class);
        var method = SettingsActions.class.getDeclaredMethod("openWallpaperCrop", Path.class);
        method.setAccessible(true);
        method.invoke(actions, file);
    }

    private static void composeWallpaper(Minecraft client) throws ReflectiveOperationException {
        var panel = layout().rect();
        var edit = crop();
        require(edit.frame() != null && edit.direction() == Direction.LANDSCAPE, "wallpaper opens in the current direction");
        var drag = dragZoom(client, panel, true, edit.frame().right());
        require(edit.scale() > edit.baseScale() && edit.scale() < edit.baseScale() * 4, "right drag zooms continuously");
        var portrait = CropControls.directionButton(panel, Direction.PORTRAIT);
        click(client, portrait.x() + portrait.w() / 2, portrait.y() + portrait.h() / 2);
        require(edit.direction() == Direction.PORTRAIT, "portrait tab uses its own crop");
        require(screen.mouseScrolled(drag.x(), drag.y(), 0, 1), "the wallpaper overlay owns the wheel");
        require(edit.composition().portrait() != null && edit.composition().landscape() != null, "both crops retain independent edits");
        var landscape = CropControls.directionButton(panel, Direction.LANDSCAPE);
        click(client, landscape.x() + landscape.w() / 2, landscape.y() + landscape.h() / 2);
        var guide = edit.frame();
        float east = guide.right();
        float middle = guide.y() + guide.h() / 2;
        var grip = point(client, east, middle);
        var wider = point(client, east + 10, middle);
        screen.mouseClicked(grip, false);
        screen.mouseDragged(wider, wider.x() - grip.x(), 0);
        screen.mouseReleased(wider);
        require(edit.frame().w() > guide.w(), "the east grip widens the selected crop");
    }

    private static void captureAndConfirm(Minecraft client) throws ReflectiveOperationException {
        capture(client, "02-wallpaper-crop.png");
        var panel = layout().rect();
        var crop = field(screen, "imageCropper", ImageCropper.class);
        click(client, coordinate(crop, "confirmCx", panel), coordinate(crop, "btnCy", panel));
    }

    private static void openPreset() throws ReflectiveOperationException {
        require(WallpaperStore.currentSource().composition() != null, "wallpaper confirmation commits both crops");
        field(screen, "settingsActions", SettingsActions.class)
                .handleSettingsAction(SettingsSectionPage.ACTION_THEME_PRESET_SAVE);
    }

    private static void savePreset(Minecraft client) throws ReflectiveOperationException {
        capture(client, "03-preset-naming.png");
        int keycode;
        try {
            keycode = InputConstants.class.getField("KEYCODE_RETURN").getInt(null);
        } catch (NoSuchFieldException legacyGlfw) {
            keycode = 0;
        }
        screen.keyPressed(new KeyEvent(InputConstants.KEY_RETURN, keycode, 0));
    }

    private static void checkPreset(Minecraft client) throws ReflectiveOperationException {
        var preset = AppearancePresetStore.get().list().stream().filter(value -> value.name().equals(NAME))
                .findFirst().orElseThrow(() -> new IllegalStateException("Named preset did not save through the active modal"));
        require(preset.source().composition() != null, "the preset contains both saved crops");
        var list = layout().list;
        var scroll = point(client, list.x() + list.w() / 2, list.y() + list.h() * .2F);
        screen.mouseScrolled(scroll.x(), scroll.y(), 0, -5);
    }

    private static void zoomAvatar(Minecraft client) throws ReflectiveOperationException {
        var panel = layout().rect();
        var oldScale = field(cropper(), "scale", Float.class);
        dragZoom(client, panel, false, coordinate(cropper(), "frameCx", panel) + coordinate(cropper(), "frameRx", panel));
        var zoom = field(cropper(), "scale", Float.class) / oldScale;
        require(oldScale > 0 && zoom > 1 && zoom < 4, "avatar right drag zooms continuously");
    }

    private static void verifyPublicAvatar() throws IOException {
        require(publicAvatar != null, "the public avatar callback receives its cropped PNG");
        var image = ImageIO.read(new ByteArrayInputStream(publicAvatar));
        require(image != null && image.getWidth() == PublicChatAvatar.SIZE && image.getHeight() == PublicChatAvatar.SIZE,
                "public avatar retains its required dimensions");
    }

    private static MouseButtonEvent dragZoom(Minecraft client, UiLayout.Rect panel, boolean wallpaper,
                                              float selectionRight) throws ReflectiveOperationException {
        var zoomTrack = CropControls.class.getDeclaredMethod("zoomTrack", UiLayout.Rect.class, boolean.class);
        zoomTrack.setAccessible(true);
        var track = (UiLayout.Rect) zoomTrack.invoke(null, panel, wallpaper);
        require(track.x() > selectionRight, "the zoom control is to the right of the selection");
        float x = track.x() + track.w() / 2;
        float y = track.bottom();
        var press = point(client, x, y);
        var drag = point(client, x, y - track.h() * .4F);
        screen.mouseClicked(press, false);
        screen.mouseDragged(drag, 0, drag.y() - press.y());
        screen.mouseReleased(drag);
        return drag;
    }

    private static UiLayout layout() throws ReflectiveOperationException {
        var method = AtomChatScreen.class.getDeclaredMethod("layout");
        method.setAccessible(true);
        return (UiLayout) method.invoke(screen);
    }

    private static WallpaperCropEdit crop() throws ReflectiveOperationException {
        return field(cropper(), "wallpaper", WallpaperCropEdit.class);
    }

    private static ImageCropper cropper() throws ReflectiveOperationException {
        return field(screen, "imageCropper", ImageCropper.class);
    }

    private static float coordinate(ImageCropper crop, String name, UiLayout.Rect panel) throws ReflectiveOperationException {
        var method = ImageCropper.class.getDeclaredMethod(name, UiLayout.Rect.class);
        method.setAccessible(true);
        return (float) method.invoke(crop, panel);
    }

    private static <T> T field(Object owner, String name, Class<T> type) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
    }

    private static void click(Minecraft client, float x, float y) {
        var event = point(client, x, y);
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    private static MouseButtonEvent point(Minecraft client, float x, float y) {
        var window = client.getWindow();
        return new MouseButtonEvent(x / ScreenMetrics.toVirtualX(window, 1D),
                y / ScreenMetrics.toVirtualY(window, 1D), LEFT);
    }

    private static void capture(Minecraft client, String name) {
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), pixels -> {
            try (pixels) {
                pixels.writeToFile(OUTPUT.resolve(name));
                CAPTURES.incrementAndGet();
            } catch (IOException failure) {
                screenshotFailure = failure;
            }
        });
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new IllegalStateException(description);
    }
}
