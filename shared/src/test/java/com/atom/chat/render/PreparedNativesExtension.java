package com.atom.chat.render;

import com.atom.lib.NativePreparation;
import com.atom.lib.natives.ClientNatives;
import org.junit.jupiter.api.extension.*;
import java.lang.reflect.Field;

/** Standalone native tests have no loader to publish the preparation status. */
final class PreparedNativesExtension implements BeforeEachCallback, AfterEachCallback {
    private Object previous;
    private SkiaSupport.Probe probe;
    private Field status() throws Exception {
        Field field = ClientNatives.class.getDeclaredField("status");
        field.setAccessible(true);
        return field;
    }
    public void beforeEach(ExtensionContext context) throws Exception {
        previous = status().get(null);
        probe = SkiaSupport.decided;
        status().set(null, new NativePreparation.Status(NativePreparation.State.AVAILABLE, "standalone", "", null));
    }
    public void afterEach(ExtensionContext context) throws Exception {
        status().set(null, previous);
        SkiaSupport.decided = probe;
    }
}
