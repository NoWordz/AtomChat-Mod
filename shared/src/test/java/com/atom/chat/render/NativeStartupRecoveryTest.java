package com.atom.chat.render;

import com.atom.lib.NativePreparation;
import com.atom.lib.natives.ClientNatives;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import static org.junit.jupiter.api.Assertions.*;

class NativeStartupRecoveryTest {
    @Test void preparingAndFailedNeverInitializeSkijaAndRetryRecoversInProcess() throws Exception {
        Field field = ClientNatives.class.getDeclaredField("status");
        field.setAccessible(true);
        Object original = field.get(null);
        SkiaSupport.Probe prior = SkiaSupport.decided;
        try {
            SkiaSupport.decided = null;
            for (var state : new NativePreparation.State[]{NativePreparation.State.NOT_STARTED,
                    NativePreparation.State.PREPARING, NativePreparation.State.FAILED}) {
                field.set(null, new NativePreparation.Status(state, "android-x64", "download unavailable", null));
                assertFalse(SkiaSupport.available(), state.toString());
                assertNull(SkiaSupport.decided, "Transient preparation must not poison the process");
            }
            field.set(null, new NativePreparation.Status(NativePreparation.State.AVAILABLE, "windows-x64", "", null));
            assertTrue(SkiaSupport.available(), "Ready natives must restore AtomChat in the same process");
            assertNotNull(SkiaSupport.decided);
            field.set(null, new NativePreparation.Status(NativePreparation.State.FAILED, "android-x64", "load failure", null, false));
            assertFalse(SkiaSupport.available(), "A later native failure must override cached success");
        } finally {
            field.set(null, original);
            SkiaSupport.decided = prior;
        }
    }
    @Test void resourceReloadCleanupDoesNotInitializeNativeDecorationsBeforeSkijaLoads() throws Exception {
        String library = "io.github.humbleui.skija.impl.Library";
        String shadow = "com.atom.chat.render.SoftShadow";
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals("com.atom.chat.render.DotTexture"))
                    throw new AssertionError("Cleanup initialized native decorations before Skija loaded");
                if (name.equals(library)) {
                    Class<?> found=findLoadedClass(name); if(found!=null)return found;
                    var writer=new org.objectweb.asm.ClassWriter(0);
                    writer.visit(org.objectweb.asm.Opcodes.V17,org.objectweb.asm.Opcodes.ACC_PUBLIC,
                            name.replace('.', '/'),null,"java/lang/Object",null);
                    writer.visitField(org.objectweb.asm.Opcodes.ACC_PUBLIC|org.objectweb.asm.Opcodes.ACC_STATIC,
                            "_loaded","Z",null,null).visitEnd(); writer.visitEnd();
                    byte[] bytes=writer.toByteArray();return defineClass(name,bytes,0,bytes.length);
                }
                if (name.equals(shadow)||name.startsWith(shadow+"$")) {
                    Class<?> found=findLoadedClass(name); if(found!=null)return found;
                    try(var input=getParent().getResourceAsStream(name.replace('.', '/')+".class")) {
                        if(input==null)throw new ClassNotFoundException(name);
                        byte[] bytes=input.readAllBytes();return defineClass(name,bytes,0,bytes.length);
                    } catch(java.io.IOException error) {throw new ClassNotFoundException(name,error);}
                }
                return super.loadClass(name,resolve);
            }
        };
        // Execute the actual cleanup bytecode; only native readiness and the premature-allocation trap are fixtures.
        assertDoesNotThrow(() -> Class.forName(shadow,true,loader).getMethod("release").invoke(null));
    }
}
