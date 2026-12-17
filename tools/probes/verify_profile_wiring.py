from pathlib import Path
import subprocess, tempfile, os, sys, shutil
root=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path(__file__).resolve().parents[2]
java_home=os.environ.get('JAVA_HOME')
javac=str(Path(java_home)/'bin'/('javac.exe' if os.name=='nt' else 'javac')) if java_home else shutil.which('javac')
java=str(Path(java_home)/'bin'/('java.exe' if os.name=='nt' else 'java')) if java_home else shutil.which('java')
if not javac or not java: raise RuntimeError('JDK java and javac are required')
print('JDK_HOME='+(java_home or '<PATH>'), flush=True)
stubs={
# Native readiness is covered by NativeStartupRecoveryTest; this probe isolates profiling.
'com/atom/chat/render/SkiaSupport.java':'''package com.atom.chat.render; public class SkiaSupport { public static boolean available(){return true;} }''',

'com/atom/chat/notification/ChatHudPlacement.java':'''package com.atom.chat.notification; public class ChatHudPlacement {public static class Metrics {} public static ChatHudPlacement configured(Metrics m,Object c){return null;}}''',
'com/atom/chat/notification/NotificationHudEditorScreen.java':'''package com.atom.chat.notification; public class NotificationHudEditorScreen {}''',
'com/atom/chat/render/RenderBatching.java':'''package com.atom.chat.render; public class RenderBatching { public static boolean enabled(){return true;} }''',
'com/atom/chat/render/GlHudHint.java':'''package com.atom.chat.render; public class GlHudHint { public static int draws;public boolean draw(Object r,int f,int w,int h,float s){draws++;return true;} }''',
# Font/provider behavior is tested separately; this fixture isolates real profiling facades.
'com/atom/chat/render/NativeFontRenderer.java':'''package com.atom.chat.render; public class NativeFontRenderer {public static void beginFrame(){}public static void prepare(){}public static void endFrame(){}}''',
'com/mojang/blaze3d/systems/RenderSystem.java':'''package com.mojang.blaze3d.systems; public class RenderSystem { public static void assertOnRenderThread(){} }''',
'com/atom/chat/AtomChat.java':'''package com.atom.chat; public class AtomChat { public static final Logger LOGGER=new Logger(); public static class Logger { public void info(String s,Object... a){} public void warn(String s,Object... a){} public void debug(String s,Object... a){} } }''',
'com/atom/chat/config/AtomChatConfig.java':'''package com.atom.chat.config; public class AtomChatConfig { public boolean enabled=true,debug=false,hudIconEnabled=true; public float effectiveBlurStrength(){return 1;} public float effectiveCardBlurStrength(){return 0;} public boolean independentCardBlur; public boolean needsSeparateCardBlur(boolean panelBlurDrawn){return independentCardBlur && !panelBlurDrawn;} private static final AtomChatConfig C=new AtomChatConfig();public static AtomChatConfig get(){return C;} }''',
'com/atom/chat/render/UiPixelSnap.java':'''package com.atom.chat.render; public class UiPixelSnap { public static void beginFrame(float f){} }''',
'com/atom/chat/render/PanelBlurRenderer.java':'''package com.atom.chat.render; public class PanelBlurRenderer { public static boolean isAvailable(){return true;} public static boolean renderMasked(java.util.List<?> masks,float s){return true;} public static boolean render(org.joml.Matrix4f m,float x,float y,float w,float h,float r,float a,float s){return render(m,x,y,w,h,r,a);} public static boolean render(org.joml.Matrix4f m,float x,float y,float w,float h,float r,float a){com.atom.chat.diagnostics.FrameSegments.count(com.atom.chat.diagnostics.FrameSegments.Counter.BLUR_RESOURCE); return true;} }''',
'com/atom/chat/render/ItemIconRenderer.java':'''package com.atom.chat.render; public class ItemIconRenderer { public static void prepare(Object gui,SkiaGraphics g){com.atom.chat.diagnostics.FrameSegments.count(com.atom.chat.diagnostics.FrameSegments.Counter.ICON_COLD);} }''',
'com/atom/chat/screen/ScreenMetrics.java':'''package com.atom.chat.screen; public class ScreenMetrics { public static float uiDensity(Object w){return 1;} public static float vw(Object w){return 800;} public static float vh(Object w){return 500;} }''',
'com/atom/chat/ui/AtomChatAppearance.java':'''package com.atom.chat.ui; public class AtomChatAppearance { public static com.atom.lib.design.atomchat.DesignHost theme(){return new com.atom.lib.design.atomchat.DesignHost(){};} }''',
'com/atom/lib/design/atomchat/DesignHost.java':'''package com.atom.lib.design.atomchat; public interface DesignHost {}''',
'com/atom/lib/design/atomchat/UiTokens.java':'''package com.atom.lib.design.atomchat; public class UiTokens { public static float cardRadius(DesignHost theme){return 1;} }''',
'com/atom/lib/design/atomchat/SkiaDraw.java':'''package com.atom.lib.design.atomchat; public class SkiaDraw {}''',
'org/joml/Matrix4f.java':'''package org.joml; public class Matrix4f {}''',
'io/github/humbleui/skija/BackendRenderTarget.java':'''package io.github.humbleui.skija; public class BackendRenderTarget {}''',
'io/github/humbleui/skija/Image.java':'''package io.github.humbleui.skija; public class Image implements AutoCloseable { public void close(){} }''',
'io/github/humbleui/skija/Surface.java':'''package io.github.humbleui.skija; public class Surface implements AutoCloseable { public void close(){} public Surface makeSurface(ImageInfo i){return new Surface();} }''',
'io/github/humbleui/skija/ImageInfo.java':'''package io.github.humbleui.skija; public class ImageInfo { public static ImageInfo makeN32Premul(int w,int h){return new ImageInfo();} }''',
'io/github/humbleui/skija/DirectContext.java':'''package io.github.humbleui.skija; public class DirectContext {}''',
'io/github/humbleui/skija/impl/Native.java':'''package io.github.humbleui.skija.impl; public class Native { public static long getPtr(Object value){return value==null?0:1;} }''',
'com/atom/chat/onboarding/TutorialSandbox.java':'''package com.atom.chat.onboarding; public class TutorialSandbox {public static boolean active(){return false;}}''',
'com/atom/chat/ui/UiLayout.java':'''package com.atom.chat.ui; public class UiLayout {public record Rect(float x,float y,float w,float h){}}''',
'io/github/humbleui/types/Rect.java':'''package io.github.humbleui.types; public class Rect {public static Rect makeXYWH(float x,float y,float w,float h){return new Rect();}}''',
'io/github/humbleui/skija/Canvas.java':'''package io.github.humbleui.skija; public class Canvas {
 public static class Matrix33 { public final float[] _mat={1,0,0,0,1,0,0,0,1}; }
 public Matrix33 getLocalToDeviceAsMatrix33(){return new Matrix33();}
 public Surface getSurface(){return new Surface();}
 private int n=1;public int getSaveCount(){return n;} public int save(){return n++;}public void clipRect(io.github.humbleui.types.Rect rect){}public void scale(float x,float y){}public void restoreToCount(int v){n=v;} }''',
'com/atom/lib/client/render/MinecraftRenderBridge.java':'''package com.atom.lib.client.render; import io.github.humbleui.skija.*; import java.util.function.*; public class MinecraftRenderBridge { private static final MinecraftRenderBridge B=new MinecraftRenderBridge(); public static MinecraftRenderBridge get(){return B;} public void prepare(){} public Image captureFrame(){return new Image();} public void vanillaPass(Runnable r){r.run();} public void drawFrame(BiConsumer<Canvas,Frame> a){a.accept(new Canvas(),new Frame());} public <T>T withContext(Function<DirectContext,T> f){return f.apply(new DirectContext());} public static class Frame {public DirectContext context(){return new DirectContext();}public Surface surface(){return new Surface();}public BackendRenderTarget backendRenderTarget(){return new BackendRenderTarget();}} }''',
'com/atom/chat/render/CardBackdrop.java':'''package com.atom.chat.render; import io.github.humbleui.skija.Image; public class CardBackdrop { public static Image captureWorld(java.util.function.Supplier<Image> capture){return capture.get();} }''',
'com/atom/chat/wallpaper/WallpaperStore.java':'''package com.atom.chat.wallpaper; public class WallpaperStore { public static boolean isSet(){return false;} public static java.nio.file.Path current(){return null;} }''',
'com/atom/chat/wallpaper/WallpaperImage.java':'''package com.atom.chat.wallpaper; public class WallpaperImage { public static io.github.humbleui.skija.Image current(java.nio.file.Path p){return null;} public static io.github.humbleui.skija.Image duringExit(java.nio.file.Path p){return current(p);} }''',
'com/atom/chat/fun/NewYearFireworks.java':'''package com.atom.chat.fun; public class NewYearFireworks { public static final NewYearFireworks INSTANCE = new NewYearFireworks(); public boolean active(long now){return false;} public void draw(io.github.humbleui.skija.Canvas c,float w,float h,long now){} }''',
# Shortcut drawing has independent native-render tests; this harness isolates profiling entry points.
'com/atom/chat/ui/ChatShortcutHint.java':'''package com.atom.chat.ui; public class ChatShortcutHint {public static Object raster(float h,float d,String k,float v,Object p){return new Object();}public static void renderOnHud(io.github.humbleui.skija.Canvas c,float h,float d,float g,HudTransform pose,String k,float v,Object p){}}''',
'com/atom/chat/ui/HudTransform.java':'''package com.atom.chat.ui; public class HudTransform { public static final HudTransform IDENTITY=new HudTransform(); public static HudTransform from(org.joml.Matrix4f p){return IDENTITY;} }''',
'com/atom/chat/ui/PanelChatHud.java':'''package com.atom.chat.ui; public interface PanelChatHud { void atomchat$renderPanelHud(net.minecraft.client.gui.GuiGraphics g,float visibility,long now); void atomchat$renderPanelHud(net.minecraft.client.gui.DrawContext g,float visibility,long now); }''',
'com/atom/chat/ui/Animations.java':'''package com.atom.chat.ui; public class Animations {public static boolean enabled(){return true;}}''',
'com/atom/chat/ui/PanelBackground.java':'''package com.atom.chat.ui; public class PanelBackground {public static float renderOutlineInset(){return 0;}}''',
'com/atom/chat/ui/PanelOpenMotion.java':'''package com.atom.chat.ui; public class PanelOpenMotion {public record PanelRect(float x,float y,float w,float h,float radius){} public static PanelRect blurCapture(float p,Object s,float x,float y,float w,float h,float inset,double d,double g){return new PanelRect(x,y,w,h,0);}}''',
'com/atom/chat/ui/PanelCloseOverlay.java':'''package com.atom.chat.ui; public class PanelCloseOverlay {public static final PanelCloseOverlay INSTANCE=new PanelCloseOverlay();public record Bounds(float x,float y,float w,float h){} public void clear(){}public boolean active(Object world,float d,float w,float h,long now,boolean enabled){return false;}public float progress(long now){return 0;}public boolean blur(){return false;}public boolean hasCardMasks(){return false;}public Bounds bounds(){return new Bounds(0,0,1,1);}public Object style(){return null;}public void draw(io.github.humbleui.skija.Canvas c,long context,long now,io.github.humbleui.skija.Surface s,io.github.humbleui.skija.Image w,io.github.humbleui.skija.Image p){}}''',
'com/atom/chat/screen/AtomChatScreen.java':'''package com.atom.chat.screen; public class AtomChatScreen {public float shortcutVisibility(){return 0;}}''',
'net/minecraft/client/gui/screen/AtomChatScreen.java':'''package net.minecraft.client.gui.screen; public class AtomChatScreen {public float shortcutVisibility(){return 0;}}''',
'com/atom/chat/AtomChatClient.java':'''package com.atom.chat; public class AtomChatClient {public static final Key OPEN_ATOMCHAT_KEY=new Key();public static class Key {public boolean isUnbound(){return false;}public Label getTranslatedKeyMessage(){return new Label();}public Label getBoundKeyLocalizedText(){return new Label();}}public static class Label {public String getString(){return "Y";}}}''',
'com/atom/chat/notification/GnetumHudCompat.java':'''package com.atom.chat.notification; public class GnetumHudCompat {public static void keepOutOfHudCache(){}}''',
'com/atom/chat/notification/NotificationHudVisibility.java':'''package com.atom.chat.notification; public class NotificationHudVisibility {public static boolean visible(){return true;}}''',
'com/atom/chat/notification/NotificationBanner.java':'''package com.atom.chat.notification; import io.github.humbleui.skija.Canvas; public class NotificationBanner {public static boolean active=true;public static final NotificationBanner INSTANCE=new NotificationBanner();public void tick(){}public void requestFonts(){}public boolean hasActive(){return active;}public void renderInHud(Canvas c,HudFrame frame){} public HudFrame prepareHud(float w,float h){return new HudFrame();} public static class HudFrame { public java.util.List<?> blurMasks(float d,float g){return java.util.List.of();} }}''',
'net/minecraft/client/gui/GuiGraphics.java':'''package net.minecraft.client.gui; public class GuiGraphics { public void flush(){} public int guiHeight(){return 250;}public int guiWidth(){return 400;} public TestHudPose pose(){return new TestHudPose();} }''',
'net/minecraft/client/gui/DrawContext.java':'''package net.minecraft.client.gui; public class DrawContext { public void draw(){} public int getScaledWindowHeight(){return 250;}public int getScaledWindowWidth(){return 400;} public TestHudPose getMatrices(){return new TestHudPose();} }''',
'net/minecraft/client/gui/TestHudPose.java':'''package net.minecraft.client.gui; public class TestHudPose { public TestHudPose last(){return this;} public TestHudPose peek(){return this;} public org.joml.Matrix4f pose(){return new org.joml.Matrix4f();} public org.joml.Matrix4f getPositionMatrix(){return pose();} }''',
'net/minecraft/client/gui/screen/ChatScreen.java':'''package net.minecraft.client.gui.screen; public class ChatScreen {}''',
'net/minecraft/client/gui/screens/ChatScreen.java':'''package net.minecraft.client.gui.screens; public class ChatScreen {}''',
'net/minecraft/client/Minecraft.java':'''package net.minecraft.client; public class Minecraft {public Object screen,level=new Object(),player=new Object();public Options options=new Options();public final Gui gui=new Gui();public static class Gui {public Object getChat(){return null;}}public static class Options {public boolean hideGui;} public static Minecraft getInstance(){return new Minecraft();}public Target getMainRenderTarget(){return new Target();}public Window getWindow(){return new Window();}public static class Window {public double getGuiScale(){return 2;}public double getScaleFactor(){return 2;}}public static class Target {public int width=800,height=500,frameBufferId=1;}}''',
'net/minecraft/client/MinecraftClient.java':'''package net.minecraft.client; public class MinecraftClient {public Object currentScreen,world=new Object(),player=new Object();public Options options=new Options();public final Gui inGameHud=new Gui();public static class Gui {public Object getChatHud(){return null;}}public static class Options {public boolean hudHidden;} public static MinecraftClient getInstance(){return new MinecraftClient();}public Target getFramebuffer(){return new Target();}public Window getWindow(){return new Window();}public static class Window {public double getGuiScale(){return 2;}public double getScaleFactor(){return 2;}}public static class Target {public int textureWidth=800,textureHeight=500,fbo=1;}}''',
# P1 diagnostics: FrameSegments now owns a bounded GPU timer ring. The wiring
# harness only checks segment/surface/frameId semantics, so provide no-op
# stand-ins for the two new types (no GL, no timing) instead of pulling in
# LWJGL. Harness assertions themselves are unchanged.
'com/atom/chat/diagnostics/GpuTimerQuery.java':'''package com.atom.chat.diagnostics; import java.util.*; public final class GpuTimerQuery implements AutoCloseable { public interface Gl { boolean timerQuerySupported(); boolean contextStillValid(); boolean otherQueryActive(); int createQuery(); void deleteQuery(int q); void beginQuery(int q); void endQuery(); boolean resultAvailable(int q); long resultNanos(int q); } public record Sample(long frameId,long gpuNanos,long latencyNanos){} public GpuTimerQuery(Gl gl,int capacity){} public boolean beginFrame(long id){return false;} public void endFrame(){} public List<Sample> poll(){return List.of();} public void reset(){} public long completed(){return 0;} public long dropped(){return 0;} public long expired(){return 0;} public long skipped(){return 0;} public long stalled(){return 0;} public int pending(){return 0;} public void close(){} }''',
'com/atom/chat/diagnostics/GlGpuTimer.java':'''package com.atom.chat.diagnostics; public final class GlGpuTimer implements GpuTimerQuery.Gl { public boolean timerQuerySupported(){return false;} public boolean contextStillValid(){return false;} public boolean otherQueryActive(){return false;} public int createQuery(){return 0;} public void deleteQuery(int q){} public void beginQuery(int q){} public void endQuery(){} public boolean resultAvailable(int q){return false;} public long resultNanos(int q){return 0L;} }''',
}
harness='''package com.atom.chat.diagnostics;
import com.atom.chat.render.SkiaGraphics; import com.atom.chat.notification.NotificationHudOverlay;
public class ProfileWiringHarness {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m+"\\n"+FrameSegments.summary()+"\\n"+FrameProfile.summary());}
 public static void main(String[] args) throws Exception {
  var recording = new jdk.jfr.Recording();
  recording.enable("com.atomchat.UiFrame"); recording.enable("com.atomchat.PanelSegments"); recording.start();
  FrameProfile.setEnabled(true); NotificationHudOverlay.render(new GUI());
  check(FrameSegments.summary().contains("frames=0"),"HUD polluted segments");
  check(FrameProfile.summary().contains("panel  no samples"),"HUD polluted panel bucket");
  check(FrameProfile.hudSummary().contains("hud    n=1"),"HUD CPU work is missing from its separate bucket");
  com.atom.chat.notification.NotificationBanner.active=false;
  NotificationHudOverlay.render(new GUI());
  check(com.atom.chat.render.GlHudHint.draws==1,"the direct HUD entry did not run");
  check(FrameProfile.hudSummary().contains("hud    n=2"),"direct HUD skipped its timing sample");
  check(FrameSegments.summary().contains("frames=0"),"direct HUD polluted panel segments");
  com.atom.chat.notification.NotificationBanner.active=true;
  SkiaGraphics g=new SkiaGraphics(); final int[] paints={0};
  java.util.function.BiConsumer<io.github.humbleui.skija.Canvas,io.github.humbleui.skija.Image> paint=(c,i)->{paints[0]++;FrameProfile.surface(FrameProfile.Surface.CHAT);FrameSegments.count(FrameSegments.Counter.ICON_COLD);NotificationHudOverlay.render(new GUI());g.drawPanel(null,1f,(nestedCanvas,nestedImage)->{FrameProfile.surface(FrameProfile.Surface.EMOJI);FrameSegments.count(FrameSegments.Counter.ICON_COLD);});try{g.drawPanel(null,1f,(x,y)->{FrameProfile.surface(FrameProfile.Surface.EMOJI);throw new IllegalStateException("nested");});throw new AssertionError("nested failure missing");}catch(IllegalStateException expected){};};
  try {g.getClass().getMethod("drawPanel",Runnable.class,float.class,java.util.function.BiConsumer.class).invoke(g,(Runnable)()->FrameSegments.count(FrameSegments.Counter.BLUR_RESOURCE),1f,paint);}
  catch(NoSuchMethodException e){g.draw(()->FrameSegments.count(FrameSegments.Counter.BLUR_RESOURCE),1f,paint);}
  check(paints[0]==1,"panel renderer not called");check(FrameSegments.summary().contains("frames=1"),"panel missing or HUD included");
  check(FrameProfile.summary().contains("panel  n=1"),"nested drawPanel produced an extra FrameProfile sample");
  check(FrameProfile.summary().contains("chat_render n=1") && !FrameProfile.summary().contains("emoji_render"),"nested panel changed outer surface label");
  check(FrameSegments.summary().contains("ICON_COLD=1"),"nested HUD polluted outer panel");
  check(FrameSegments.summary().contains("BLUR_RESOURCE=1"),"panel prepass missing");
  check(FrameSegments.summary().contains("BRIDGE_ENTER n=1") && FrameSegments.summary().contains("BRIDGE_EXIT n=1"),"bridge boundaries missing or nested frame leaked");
  try { g.drawPanel(null,1f,(c,i)->{ throw new IllegalStateException("outer"); }); throw new AssertionError("outer failure missing"); }
  catch (IllegalStateException expected) {}
  g.drawPanel(null,1f,(c,i)->FrameProfile.surface(FrameProfile.Surface.CHAT));
  recording.stop(); var file=java.nio.file.Files.createTempFile("atomchat-pair-", ".jfr");
  try {
   recording.dump(file);
   var all=jdk.jfr.consumer.RecordingFile.readAllEvents(file);
   var ui=all.stream().filter(e->e.getEventType().getName().equals("com.atomchat.UiFrame")).toList();
   var seg=all.stream().filter(e->e.getEventType().getName().equals("com.atomchat.PanelSegments")).toList();
   check(ui.size()==2 && seg.size()==2,"failed or nested draw generated an event; ui="+ui.size()+" seg="+seg.size());
   long first=ui.get(0).getLong("frameId"), second=ui.get(1).getLong("frameId");
   check(first>0 && second>first,"invalid or duplicate frame IDs");
   check(first==seg.get(0).getLong("frameId") && second==seg.get(1).getLong("frameId"),"UiFrame/PanelSegments mismatch");
  } finally { recording.close(); java.nio.file.Files.deleteIfExists(file); }
  com.atom.chat.config.AtomChatConfig.get().independentCardBlur=true;
  g.drawPanel(null,1f,(c,snapshot)->check(snapshot==null,"matching panel blur should reuse the painted backdrop"),true,()->true);
  g.drawPanel(null,1f,(c,snapshot)->check(snapshot!=null,"failed panel pre-pass must give cards a world snapshot"),true,()->false);
  System.out.println("PASS actual NotificationHudOverlay.render + SkiaGraphics HUD and panel entry points, nested exclusion");
 }
}'''
screens=['platforms/1.20.1-forge/src/main/java/com/atom/chat/screen/AtomChatScreen.java','platforms/1.21.1-neoforge/src/main/java/com/atom/chat/screen/AtomChatScreen.java','platforms/1.21.1-fabric/src/main/java/net/minecraft/client/gui/screen/AtomChatScreen.java']
for screen in screens:
 text=(root/screen).read_text(encoding='utf-8')
 assert text.count('graphics.drawPanel(() -> {')==1, f'{screen} must route the chat panel through drawPanel'
for target in ['official','fabric']:
 with tempfile.TemporaryDirectory(prefix='atomchat-profile-wiring-') as tmp:
  base=Path(tmp); src=base/'src';out=base/'classes';out.mkdir()
  for name,body in stubs.items():
   p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8')
  gui='net.minecraft.client.gui.GuiGraphics' if target=='official' else 'net.minecraft.client.gui.DrawContext'
  p=src/'com/atom/chat/diagnostics/ProfileWiringHarness.java';p.parent.mkdir(parents=True,exist_ok=True);p.write_text(harness.replace('new GUI()',f'new {gui}()'),encoding='utf-8')
  source=(root/'layers/mapping/official/src/main/java' if target=='official' else root/'platforms/1.21.1-fabric/src/main/java')
  shared=root/'shared/src/main/java/com/atom/chat'
  diagnostics=shared/'diagnostics'
  files=[shared/'render/EdgePixelGrid.java',shared/'render/GraphicsInitializers.java',
         source/'com/atom/chat/render/SkiaGraphics.java',source/'com/atom/chat/notification/NotificationHudOverlay.java',
         *(diagnostics/name for name in ('FrameProfile.java','FrameSegments.java','AtomChatLog.java','AsyncDiagnosticOutput.java')),
         *(shared/'api/ui'/name for name in ('OverlayUi.java','UiContributions.java')),
         *src.rglob('*.java')]
  subprocess.run([javac,'-encoding','UTF-8','-d',str(out),*[str(f) for f in files]],check=True)
  subprocess.run([java,'-cp',str(out),'com.atom.chat.diagnostics.ProfileWiringHarness'],check=True)
 print(target,'passed')
