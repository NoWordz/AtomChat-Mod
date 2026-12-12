package com.atom.chat.image;

import io.github.humbleui.skija.Image;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageLoaderTest {
    @Test void queuedLoadsAreBoundedAndOldConnectionMediaNeverFetches() throws Exception {
        var tasks=new java.util.ArrayList<Runnable>();var fetched=new AtomicInteger();
        var loader=ImageLoader.forTest(url->{fetched.incrementAndGet();return png(2,2);},()->1000L,tasks::add);
        for(int i=0;i<80;i++)loader.get("http://test/"+i,true);
        assertEquals(32,tasks.size());
        var mediaTasks=new java.util.ArrayList<Runnable>();
        var media=ImageLoader.forTest(url->{fetched.incrementAndGet();return png(2,2);},()->1000L,mediaTasks::add);
        media.get(ImageLoader.MEDIA_URL_PREFIX+"old",true);media.invalidateMedia();
        mediaTasks.forEach(Runnable::run);
        assertEquals(0,fetched.get(),"invalidated media must not start against a new connection");
    }

    @Test void pendingVisibilityRefreshAndCancellationPreserveLoadSemantics() {
        var tasks = new java.util.ArrayList<Runnable>();
        var now = new AtomicLong(1_000L);
        var calls = new AtomicInteger();
        var loader = ImageLoader.forTest(url -> {
            calls.incrementAndGet();
            return png(2, 2);
        }, now::get, tasks::add);
        loader.init(tempDir);
        String url = "http://test/pending";

        loader.get(url, true);
        now.set(2_500L);
        loader.get(url, true);
        assertEquals(1, tasks.size());
        now.set(4_000L);
        tasks.remove(0).run();
        assertEquals(1, calls.get(), "visible repeat refreshes the queued task");
        assertNotNull(loader.get(url));
        while (!tasks.isEmpty()) tasks.remove(0).run();

        String cancelled = "http://test/cancelled";
        loader.get(cancelled, true);
        loader.get(cancelled, false);
        loader.get(cancelled, true);
        assertEquals(2, tasks.size());
        tasks.remove(0).run();
        assertEquals(1, calls.get(), "a cancelled task cannot fetch after replacement");
        tasks.remove(0).run();
        assertEquals(2, calls.get());
        assertNotNull(loader.get(cancelled));
    }

    @Test void staticDecoderRejectsInvalidTruncatedAndOversizedSources() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ImageLoader.decodeStatic(new byte[0], 32));
        byte[] encoded = png(2, 2);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ImageLoader.decodeStatic(java.util.Arrays.copyOf(encoded, 8), 32));
        byte[] oversized = encoded.clone();
        java.nio.ByteBuffer.wrap(oversized).putInt(16, 7_000).putInt(20, 7_000);
        var crc = new java.util.zip.CRC32();
        crc.update(oversized, 12, 17);
        java.nio.ByteBuffer.wrap(oversized).putInt(29, (int) crc.getValue());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ImageLoader.decodeStatic(oversized, 32));
        try (Image valid = ImageLoader.decodeStatic(encoded, 32)) {
            assertEquals(2, valid.getWidth());
            assertEquals(2, valid.getHeight());
        }
    }

    @Test void processedDiskHitOnlyTouchesItsUsageStamp() throws Exception {
        long stamp=System.currentTimeMillis()+1000;
        String url="http://test/stable";
        var first=ImageLoader.forTest(u->png(2,2),()->stamp,Runnable::run);first.init(tempDir);
        assertNotNull(first.get(url,true));
        Path file=tempDir.resolve(ImageLoader.sha256Hex(url)+".bin");
        byte[] bytes=Files.readAllBytes(file);
        var second=ImageLoader.forTest(u->{throw new AssertionError("disk hit downloaded");},()->stamp,Runnable::run);
        second.init(tempDir);assertNotNull(second.get(url,true));
        assertEquals(stamp,Files.getLastModifiedTime(file).toMillis(),"no re-encoding write may replace the usage stamp");
        org.junit.jupiter.api.Assertions.assertArrayEquals(bytes,Files.readAllBytes(file));
    }
    @Test void linkedCacheCannotReadWriteTrimOrClearFilesInsideConfig() throws Exception {
        Path target = Files.createDirectories(tempDir.resolve("config/images"));
        Path original = target.resolve("existing.bin"); Files.writeString(original,"private cache");
        Files.setLastModifiedTime(original, FileTime.fromMillis(1));
        Path link = tempDir.resolve("image-cache");
        try { Files.createSymbolicLink(link,target); }
        catch (java.nio.file.FileSystemException | UnsupportedOperationException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));
            Process process = new ProcessBuilder("cmd.exe","/d","/c","mklink","/J",link.toString(),target.toString())
                    .redirectErrorStream(true).start();
            assertTrue(process.waitFor(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0,process.exitValue());
        }
        try {
            ImageLoader loader = ImageLoader.forTest(url -> png(2,2),System::currentTimeMillis,Runnable::run);
            loader.init(link);
            assertNotNull(loader.get("http://test/new",true),"unsafe disk paths still allow memory-only images");
            loader.trimDiskCache(); loader.clearDiskCache();
            assertEquals("private cache",Files.readString(original));
            try (var files = Files.list(target)) { assertEquals(1,files.count()); }
        } finally { Files.deleteIfExists(link); }
    }
    @TempDir
    Path tempDir;

    // The direct executor runs every load synchronously inside get(), so all
    // cache/eviction ordering is deterministic.

    private static byte[] png(int w, int h) {
        try (var surface = io.github.humbleui.skija.Surface.makeRasterN32Premul(w, h)) {
            return surface.makeImageSnapshot().encodeToData().getBytes();
        }
    }

    private ImageLoader loader(java.util.function.LongSupplier clock, ImageLoader.Fetcher fetcher) {
        ImageLoader loader = ImageLoader.forTest(fetcher, clock, Runnable::run);
        loader.init(tempDir);
        return loader;
    }

    // ---- tests ----

    @Test
    void lruEvictsLeastRecentlyUsed() {
        ImageLoader l = loader(System::currentTimeMillis, url -> png(2, 2));
        String[] urls = new String[ImageLoader.MAX_CACHED + 1];
        for (int i = 0; i < urls.length; i++) {
            urls[i] = "http://test/img" + i;
            assertNotNull(l.get(urls[i], true));
        }
        // Assertions use the non-triggering single-arg get(): a visible get on
        // an evicted URL would legitimately start a fresh download.
        assertNull(l.get(urls[0]));
        // Touching index 1 keeps it alive over index 2 when one more is added.
        assertNotNull(l.get(urls[1]));
        l.get("http://test/extra", true);
        assertNull(l.get(urls[2]));
        assertNotNull(l.get(urls[1]));
        assertNotNull(l.get(urls[urls.length - 1]));
    }

    @Test
    void failedFetchEntersNegativeCacheUntilTtl() {
        AtomicInteger calls = new AtomicInteger();
        AtomicLong now = new AtomicLong(0);
        ImageLoader l = loader(now::get, url -> {
            calls.incrementAndGet();
            throw new IllegalStateException("boom");
        });
        String url = "http://test/dead";
        assertNull(l.get(url, true));
        assertEquals(1, calls.get());
        now.set(ImageLoader.FAILURE_TTL_MS / 2);
        // Within the TTL window the fetch is not retried.
        assertNull(l.get(url, true));
        assertEquals(1, calls.get());
        // After the TTL it retries once.
        now.set(ImageLoader.FAILURE_TTL_MS + 1);
        assertNull(l.get(url, true));
        assertEquals(2, calls.get());
    }

    @Test
    void invisibleGetNeverTriggersDownload() {
        AtomicInteger calls = new AtomicInteger();
        ImageLoader l = loader(System::currentTimeMillis, url -> {
            calls.incrementAndGet();
            return png(2, 2);
        });
        assertNull(l.get("http://test/hidden"));
        assertNull(l.get("http://test/hidden", false));
        assertEquals(0, calls.get());
    }

    @Test
    void diskCacheSurvivesLoaderRecreation() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        byte[] bytes = png(3, 3);
        ImageLoader first = loader(System::currentTimeMillis, url -> {
            calls.incrementAndGet();
            return bytes;
        });
        String url = "http://test/pic";
        assertNotNull(first.get(url, true));
        assertEquals(1, calls.get());
        Path cached = Files.list(tempDir).findFirst().orElseThrow();
        assertEquals(ImageLoader.sha256Hex(url) + ".bin", cached.getFileName().toString());

        // A fresh loader with a dead fetcher still serves the image from disk.
        ImageLoader second = loader(System::currentTimeMillis, url2 -> {
            throw new IllegalStateException("no network");
        });
        assertNotNull(second.get(url, true));
        assertEquals(1, calls.get()); // never hit the network again
    }

    @Test
    void diskCacheStoresProcessedImageNotTheOriginalDownload() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        byte[] raw = png(1200, 800);
        ImageLoader l = loader(System::currentTimeMillis, url -> {
            calls.incrementAndGet();
            return raw;
        });
        String url = "http://test/big";
        assertNotNull(l.get(url, true));
        assertEquals(1, calls.get());
        Path cached = Files.list(tempDir)
                .filter(p -> p.getFileName().toString().endsWith(".bin"))
                .findFirst().orElseThrow();
        // The cache stores the display-size re-encode, not the downloaded raw.
        byte[] cachedBytes = Files.readAllBytes(cached);
        assertTrue(cachedBytes.length > 0);
        assertTrue(!java.util.Arrays.equals(cachedBytes, raw));
        Image decoded = Image.makeFromEncoded(cachedBytes);
        try {
            assertNotNull(decoded);
            assertTrue(decoded.getWidth() <= ImageLoader.MAX_DIM);
            assertTrue(decoded.getHeight() <= ImageLoader.MAX_DIM);
        } finally {
            if (decoded != null) {
                decoded.close();
            }
        }
    }

    @Test
    void largeImagesAreDownsampledToMaxDim() {
        // downscale() closes the source when it actually rescales, so each
        // case constructs its own image and closes only what it still owns.
        Image scaled = ImageLoader.downscale(Image.makeFromEncoded(png(1000, 200)));
        assertEquals(ImageLoader.MAX_DIM, scaled.getWidth());
        assertEquals(154, scaled.getHeight()); // 200 * 768/1000
        scaled.close();

        Image same = ImageLoader.downscale(Image.makeFromEncoded(png(64, 32)));
        // Never upscaled: identical dimensions (the source is returned as-is).
        assertEquals(64, same.getWidth());
        assertEquals(32, same.getHeight());
        same.close();
    }

    private Path cached(String name, long bytes, long stamp) throws IOException {
        Path path = tempDir.resolve(name);
        try (var file = new java.io.RandomAccessFile(path.toFile(), "rw")) {
            file.setLength(bytes);
        }
        Files.setLastModifiedTime(path, FileTime.fromMillis(stamp));
        return path;
    }

    @Test void byteCapEvictsOldestThenBreaksTiesByFilename() throws Exception {
        long stamp = 2_050_000_000_000L;
        Path last = cached("a.bin", ImageLoader.MAX_DISK_BYTES, stamp);
        Path first = cached("z.bin", 1, stamp - 1000);
        Path second = cached("Zebra.bin", 1, stamp);
        var loader = ImageLoader.forTest(u -> null, () -> stamp, Runnable::run);
        loader.init(tempDir);
        assertFalse(Files.exists(first));
        assertFalse(Files.exists(second));
        assertTrue(Files.exists(last));
        assertEquals(ImageLoader.MAX_DISK_BYTES, loader.diskCacheBytes());
    }

    @Test void trimIgnoresDirectoriesAndUnrelatedFilesEvenWhenExpired() throws Exception {
        Path dir = Files.createDirectory(tempDir.resolve("folder.bin"));
        Files.setLastModifiedTime(dir, FileTime.fromMillis(1000));
        Path other = cached("draft.tmp", 4, 1000);
        var loader = ImageLoader.forTest(u -> null, () -> 1000L, Runnable::run);
        loader.init(tempDir);
        assertTrue(Files.isDirectory(dir));
        assertTrue(Files.exists(other));
        assertEquals(0L, loader.diskCacheBytes());
    }

    @Test void countCapSortsOnlyWhenNeededAndOnlyRechecksTheVictim() throws Exception {
        long stamp = 2_050_000_000_000L;
        var loader = ImageLoader.forTest(u -> null, () -> stamp, Runnable::run);
        loader.init(tempDir);
        for (int i = 0; i < ImageLoader.MAX_DISK_FILES; i++) cached(i + ".bin", 1, stamp);
        var probe = new ImageLoader.DiskAccess() {
            int reads, sorts;
            @Override BasicFileAttributes attributes(Path path) throws IOException {
                reads++;
                return super.attributes(path);
            }
            @Override void sort(java.util.List<ImageLoader.CacheEntry> files) {
                int before = reads;
                sorts++;
                super.sort(files);
                assertEquals(before, reads);
            }
        };
        loader.trimDiskCache(probe);
        assertEquals(0, probe.sorts);
        assertEquals(500, probe.reads);
        Path victim = cached("old.bin", 6, stamp - 1000);
        probe.reads = 0;
        loader.trimDiskCache(probe);
        assertEquals(1, probe.sorts);
        assertEquals(502, probe.reads);
        assertFalse(Files.exists(victim));
        assertEquals(500, loader.diskCacheBytes());
    }

    @Test void expiredCandidatesAreRecheckedAndFailedDeletesRemainChargedUntilRetry() throws Exception {
        long stamp = 2_050_000_000_000L;
        var loader = ImageLoader.forTest(u -> null, () -> stamp, Runnable::run);
        loader.init(tempDir);
        Path fresh = cached("touch.bin", 3, 1000);
        Path replaced = cached("replaced.bin", 4, 1000);
        Path gone = cached("gone.bin", 5, 1000);
        Path locked = cached("locked.bin", 6, 1000);
        var probe = new ImageLoader.DiskAccess() {
            final java.util.Set<Path> scanned = new java.util.HashSet<>();
            @Override BasicFileAttributes attributes(Path path) throws IOException {
                if (!scanned.add(path)) {
                    if (path.equals(fresh)) Files.setLastModifiedTime(path, FileTime.fromMillis(stamp));
                    if (path.equals(replaced)) {
                        Path next = cached("replacement.tmp", 7, 1000);
                        Files.move(next, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    if (path.equals(gone)) Files.delete(path);
                }
                return super.attributes(path);
            }
            @Override void delete(Path path) throws IOException {
                assertEquals(locked, path);
                throw new IOException("locked");
            }
        };
        loader.trimDiskCache(probe);
        assertEquals(16, loader.diskCacheBytes());
        assertFalse(Files.exists(gone));
        assertTrue(Files.exists(locked));
        assertEquals(7, Files.size(replaced));
        loader.trimDiskCache();
        assertFalse(Files.exists(locked));
        assertFalse(Files.exists(replaced));
        assertTrue(Files.exists(fresh));
        assertEquals(3, loader.diskCacheBytes());
    }

    @Test void replacementWithSameSizeAndStampIsDeferredUntilTheNextScan() throws Exception {
        var loader = ImageLoader.forTest(u -> null, () -> 1000L, Runnable::run);
        loader.init(tempDir);
        Path path = cached("old.bin", 7, 1000);
        Path next = cached("new.tmp", 7, 1000);
        // NTFS can copy the old creation time onto the replacement. Pin distinct access times too.
        if (Files.readAttributes(path, BasicFileAttributes.class).fileKey() == null) {
            Files.setAttribute(next, "basic:creationTime", FileTime.fromMillis(2000));
            Files.setAttribute(next, "basic:lastAccessTime", FileTime.fromMillis(3000));
        }
        loader.trimDiskCache(new ImageLoader.DiskAccess() {
            int reads;
            @Override BasicFileAttributes attributes(Path candidate) throws IOException {
                if (++reads == 2) Files.move(next, candidate, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return super.attributes(candidate);
            }
        });
        assertFalse(Files.exists(next));
        assertTrue(Files.exists(path));
        assertEquals(7, loader.diskCacheBytes());
        loader.trimDiskCache();
        assertFalse(Files.exists(path));
        assertEquals(0, loader.diskCacheBytes());
    }

    /** Lays a cache file down by hand, stamped {@code ageDays} in the past. */
    private Path staleCacheFile(String url, byte[] bytes, int ageDays) throws IOException {
        Path file = tempDir.resolve(ImageLoader.sha256Hex(url) + ".bin");
        Files.write(file, bytes);
        Files.setLastModifiedTime(file,
                FileTime.fromMillis(System.currentTimeMillis() - ageDays * 86_400_000L));
        return file;
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = ImageLoaderTest.class.getResourceAsStream(name)) {
            assertNotNull(in, "missing test resource " + name);
            return in.readAllBytes();
        }
    }

    @Test
    void diskCacheDropsEntriesUnusedForAWeek() throws Exception {
        // Files this old exist before the loader is built, so the startup trim
        // is what has to remove them.
        Path stale = staleCacheFile("http://test/stale", png(2, 2), 8);
        Path fresh = staleCacheFile("http://test/fresh", png(2, 2), 6);

        loader(System::currentTimeMillis, url -> {
            throw new IllegalStateException("no network");
        });

        assertFalse(Files.exists(stale), "eight days unused must not survive the seven day cap");
        assertTrue(Files.exists(fresh), "six days unused is still inside the cap");
    }

    @Test
    void readingADiskCacheEntryRefreshesItsAge() throws Exception {
        // The animated path is the one that matters: unlike the static path it
        // does not rewrite the cache file on a hit, so only the last-used stamp
        // can keep it alive here.
        ImageLoader l = loader(System::currentTimeMillis, url -> {
            throw new IllegalStateException("no network");
        });
        String seen = "http://test/anim.gif";
        byte[] gif = resource("/atomchat/animated_3frames.gif");
        Path kept = staleCacheFile(seen, gif, 8);
        Path idle = staleCacheFile("http://test/idle", gif, 8);

        // Served from disk (the fetcher only throws), which stamps it as used.
        assertNotNull(l.get(seen, true));

        l.trimDiskCache();

        assertTrue(Files.exists(kept), "an entry read just now must survive the age cap");
        assertFalse(Files.exists(idle), "an entry nobody asked for ages out");
    }

    @Test
    void diskCacheBytesIsReusedAcrossFramesAndRefreshesAfterTtl() throws Exception {
        AtomicLong now = new AtomicLong(10_000L);
        Files.writeString(tempDir.resolve("first.bin"), "1234");
        ImageLoader loader = loader(now::get, url -> png(2, 2));

        assertEquals(4L, loader.diskCacheBytes());

        // The About page asks for this value on every frame. A second file that
        // appears out of band must not turn that draw path into a directory scan.
        Files.writeString(tempDir.resolve("second.bin"), "123456");
        assertEquals(4L, loader.diskCacheBytes());

        now.addAndGet(ImageLoader.DISK_BYTES_TTL_MS);
        assertEquals(10L, loader.diskCacheBytes());
    }

    @Test
    void sha256HexIsStableAndWellFormed() {
        String a = ImageLoader.sha256Hex("http://example.com/a.png");
        String b = ImageLoader.sha256Hex("http://example.com/a.png");
        String c = ImageLoader.sha256Hex("http://example.com/b.png");
        assertEquals(a, b);
        assertEquals(64, a.length());
        assertTrue(a.matches("[0-9a-f]{64}"));
        assertTrue(!a.equals(c));
    }
}
