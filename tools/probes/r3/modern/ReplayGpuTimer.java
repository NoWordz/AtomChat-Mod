package atomchatreplay;

import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderSystem;

/** Sparse, non-waiting GPU timestamps for the modern host encoder. */
public final class ReplayGpuTimer {
    private static final boolean ENABLED = Boolean.getBoolean("atomchat.r3.replay.gpuTimestamps");
    private static final int PAIRS = 16;
    private static final Ticket[] pending = new Ticket[PAIRS];
    private static GpuQueryPool pool;
    private static float timestampPeriod;
    private static int samples;
    private static int read;
    private static int write;
    private static int outstanding;
    private static boolean active;

    private ReplayGpuTimer() {}

    private record Ticket(String mode, long started, long sceneAge, boolean success) {}

    public static void begin() {
        if (!ENABLED) return;
        var device = RenderSystem.getDevice();
        if (pool == null) {
            timestampPeriod = device.getDeviceInfo().timestampPeriod();
            if (!(timestampPeriod > 0F)) throw new IllegalStateException("No GPU timestamp period");
            pool = device.createTimestampQueryPool(PAIRS * 2);
        }
        if (outstanding != 0) {
            var values = pool.getValues(read * 2, 2);
            if (values[0].isPresent() && values[1].isPresent()) {
                var ticket = pending[read];
                if (ticket.success() && values[1].getAsLong() >= values[0].getAsLong()) {
                    long elapsed = Math.round((values[1].getAsLong() - values[0].getAsLong()) * (double) timestampPeriod);
                    ReplayRoute.gpuSample(ticket.mode(), ticket.started(), ticket.sceneAge(), elapsed);
                }
                pending[read] = null;
                read = (read + 1) % PAIRS;
                outstanding--;
            }
        }
        active = samples++ % 16 == 0 && outstanding != PAIRS;
        if (active) device.createCommandEncoder().writeTimestamp(pool, write * 2);
    }

    public static void end(boolean success) {
        if (!active) return;
        active = false;
        RenderSystem.getDevice().createCommandEncoder().writeTimestamp(pool, write * 2 + 1);
        long now = System.nanoTime();
        pending[write] = new Ticket(ReplayRoute.modeName(), now, ReplayRoute.sceneAge(now), success);
        write = (write + 1) % PAIRS;
        outstanding++;
    }

    public static void close() {
        if (pool != null) pool.close();
    }
}
