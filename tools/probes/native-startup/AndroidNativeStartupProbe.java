import com.atom.chat.render.SkiaSupport;
import com.atom.lib.NativePreparation;
import com.atom.lib.natives.ClientNatives;
import com.atom.lib.layout.internal.YogaNatives;
import io.github.humbleui.skija.*;
import java.nio.file.Files;
import java.nio.file.Path;

/** Runs the distributed Java/native implementation on an Android JVM, without a game launcher. */
public final class AndroidNativeStartupProbe {
    static void check(boolean ok, String text) { if (!ok) throw new AssertionError(text); }
    static NativePreparation.Status await() throws Exception {
        long deadline=System.nanoTime()+300_000_000_000L;
        String previous="";
        NativePreparation.Status status;
        while ((status=NativePreparation.status()).state()==NativePreparation.State.PREPARING) {
            check(!SkiaSupport.available(), "AtomChat must preserve vanilla while preparing");
            if (!status.detail().equals(previous)) { System.out.println(status); previous=status.detail(); }
            if(System.nanoTime()>deadline)throw new AssertionError("Preparation timeout");
            Thread.sleep(25);
        }
        System.out.println(status);
        return status;
    }
    public static void main(String[] args) throws Exception {
        Path game=Path.of(args[0]);
        check(!Files.exists(Path.of(System.getProperty("java.home"), "atomlib", "natives", "android-x64")), "Use an empty Android runtime native cache");
        System.out.println("JVM="+Runtime.version()+" OS="+System.getProperty("os.name")+"/"+System.getProperty("os.arch")+"/"+System.getProperty("os.version"));
        check(!SkiaSupport.available(), "NOT_STARTED must not load Skija");
        com.atom.chat.profile.ProfileSession.noteJoin();
        check(com.atom.chat.profile.ProfileSession.startedAt()>0 && !LibraryLoaded(), "Join timing must not initialize Skija");
        boolean fail=args[1].equals("failure-retry");
        if(fail) { System.setProperty("https.proxyHost", "127.0.0.1"); System.setProperty("https.proxyPort", "9"); }
        ClientNatives.start(game, YogaNatives::hasConfiguredNative, YogaNatives::usePreparedNative, YogaNatives::initializePreparedNative);
        var status=await();
        if(fail) {
            check(status.state()==NativePreparation.State.FAILED && status.retryable(), "Expected a retryable real network failure");
            check(status.failure()!=null, "Failure diagnostic must be retained");
            check(!SkiaSupport.available(), "Failed download must preserve vanilla");
            check(!LibraryLoaded(), "Failed download must not initialize Skija");
            System.out.println("PASS failure: both remote sources unavailable, AtomChat native gate remains closed");
            System.clearProperty("https.proxyHost"); System.clearProperty("https.proxyPort");
            check(NativePreparation.retry(), "Configured-source retry must start");
            status=await();
        }
        check(status.state()==NativePreparation.State.AVAILABLE, "Expected actual native availability: "+status);
        check(status.platform().equals("android-x64"), "Expected Android selection");
        check(SkiaSupport.available(), "AtomChat must recover in the same JVM");
        try(var surface=Surface.makeRasterN32Premul(8,8);var pixels=new Bitmap()) {
            surface.getCanvas().clear(0xffab12cd);
            check(pixels.allocPixels(ImageInfo.makeN32Premul(8,8))&&surface.readPixels(pixels,0,0)&&pixels.getColor(3,3)==0xffab12cd,"Skija raster mismatch");
        }
        float yoga=org.lwjgl.util.yoga.Yoga.YGUndefined;
        long node=org.lwjgl.util.yoga.Yoga.YGNodeNew();
        check(node!=0,"Yoga native allocation failed"); org.lwjgl.util.yoga.Yoga.YGNodeFree(node);
        System.out.println("PASS native raster and Yoga JNI; AtomChat readiness recovered");
        try { Object hud=Class.forName("com.atom.chat.render.ChatHudRenderer").getConstructor().newInstance();
            hud.getClass().getMethod("clear").invoke(hud); System.out.println("PASS actual AtomChat HUD construction and clear");
        } catch(Throwable e) { throw new AssertionError("HUD runtime dependencies unavailable",e); }
    }
    static boolean LibraryLoaded() { return io.github.humbleui.skija.impl.Library._loaded; }
}
