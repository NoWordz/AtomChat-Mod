package com.atom.chat.config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import static org.junit.jupiter.api.Assertions.*;
class ServerResourcesTest {
    @TempDir Path temp;
    private byte[] png()throws Exception{var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_ARGB),"png",out);return out.toByteArray();}
    @Test void failedPersistenceRestoresExistingDirectoryAndImportsStayUnpublished()throws Exception{
        Path dir=temp.resolve("emotes");Files.createDirectory(dir);byte[] old=png();Files.write(dir.resolve("old.png"),old);
        var base=ServerResources.list(dir);var next=List.of(AdminAsset.imported("new.png",png()));
        assertFalse(Files.exists(dir.resolve("new.png")));
        assertThrows(IOException.class,()->ServerResources.commit(dir,ServerResources.fingerprint(base),next,200,ServerResources.MAX_BYTES,()->false));
        assertArrayEquals(old,Files.readAllBytes(dir.resolve("old.png")));assertFalse(Files.exists(dir.resolve("new.png")));
        ServerResources.commit(dir,ServerResources.fingerprint(base),next,200,ServerResources.MAX_BYTES,()->true);
        assertFalse(Files.exists(dir.resolve("old.png")));assertTrue(Files.exists(dir.resolve("new.png")));
    }
    @Test void staleExternalEditsAndUnsafeDuplicateNamesAreRefused()throws Exception{
        Path dir=temp.resolve("emotes");Files.createDirectory(dir);String before=ServerResources.fingerprint(ServerResources.list(dir));
        Files.write(dir.resolve("other.png"),png());
        assertThrows(IOException.class,()->ServerResources.commit(dir,before,List.of(),200,ServerResources.MAX_BYTES,()->true));
        String current=ServerResources.fingerprint(ServerResources.list(dir));var file=AdminAsset.imported("new.png",png());
        assertThrows(IOException.class,()->ServerResources.commit(dir,current,List.of(file,file),200,ServerResources.MAX_BYTES,()->true));
        assertTrue(Files.exists(dir.resolve("other.png")));
    }
    @Test void invalidImageBytesNeverPublish()throws Exception{
        Path dir=temp.resolve("emotes");String before=ServerResources.fingerprint(List.of());
        assertThrows(IOException.class,()->ServerResources.commit(dir,before,List.of(AdminAsset.imported("bad.png",new byte[]{1,2,3})),200,ServerResources.MAX_BYTES,()->true));
        assertFalse(Files.exists(dir.resolve("bad.png")));
    }

    @Test void previewOpensOnlyRequestedLegacyNameAndReturnsFreshBytes() throws Exception {
        byte[] bytes = png();
        Path target = Files.write(temp.resolve("Happy.PNG"), bytes);
        Files.write(temp.resolve("other.png"), bytes);
        Files.write(temp.resolve("another.gif"), bytes);
        var opened = new ArrayList<Path>();
        var asset = ServerResources.preview(temp, "happy.png", path -> {
            opened.add(path);
            return Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS);
        });
        assertEquals(List.of(target), opened);
        assertEquals(AdminAsset.imported("happy.png", bytes), asset);
        assertArrayEquals(bytes, asset.bytes());
        assertEquals(bytes.length, asset.size());
        var old = ServerResources.list(temp);
        assertTrue(old.contains(asset.metadata()));
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB), "png", out);
        Files.move(Files.write(temp.resolve("next.tmp"), out.toByteArray()), target,
                StandardCopyOption.REPLACE_EXISTING);
        var next = ServerResources.preview(temp, "happy.png");
        assertEquals(AdminAsset.imported("happy.png", out.toByteArray()), next);
        assertNotEquals(asset.hash(), next.hash());
        assertEquals("conflict", assertThrows(IOException.class, () -> ServerResources.commit(temp,
                ServerResources.fingerprint(old), old, 200, ServerResources.MAX_BYTES, () -> true)).getMessage());
    }

    @Test void previewRefusesMissingUnsafeAndOversizedFilesBeforeOpening() throws Exception {
        Files.write(temp.resolve("ok.png"), png());
        for (String name : List.of("../ok.png", "OK.png", "missing.png")) {
            assertEquals("conflict", assertThrows(IOException.class, () -> ServerResources.preview(temp,
                    name, path -> fail("unexpected read " + path))).getMessage());
        }
        try (var file = new RandomAccessFile(temp.resolve("large.png").toFile(), "rw")) {
            file.setLength(ServerResources.MAX_BYTES + 1);
        }
        assertEquals("conflict", assertThrows(IOException.class, () -> ServerResources.preview(temp,
                "large.png", path -> fail("unexpected read " + path))).getMessage());
        try (var file = new RandomAccessFile(temp.resolve("large.png").toFile(), "rw")) {
            file.setLength(64L * 1024 * 1024);
        }
        assertEquals("too_large", assertThrows(IOException.class, () -> ServerResources.preview(temp,
                "ok.png", path -> fail("unexpected read " + path))).getMessage());
    }

    @Test void previewRejectsEvenUnrelatedCaseCollisions() throws Exception {
        // A zip directory is case sensitive even on Windows.
        try (var fs = FileSystems.newFileSystem(temp.resolve("pack.zip"), Map.of("create", "true"))) {
            Path dir = Files.createDirectory(fs.getPath("/pack"));
            for (String name : List.of("ok.png", "a.PNG", "A.png")) Files.write(dir.resolve(name), png());
            assertEquals("duplicate_name", assertThrows(IOException.class, () -> ServerResources.preview(dir,
                    "ok.png", path -> fail("unexpected read " + path))).getMessage());
        }
    }

    @Test void previewNeverFollowsLinkedTargetsOrDirectories() throws Exception {
        Path dir = Files.createDirectory(temp.resolve("emotes"));
        Path linked = dir.resolve("linked.png"), alias = temp.resolve("link");
        Files.write(dir.resolve("ok.png"), png());
        try {
            try {
                Files.createSymbolicLink(linked, Files.write(temp.resolve("outside.png"), png()));
                Files.createSymbolicLink(alias, dir);
            } catch (FileSystemException unavailable) {
                if (!System.getProperty("os.name").startsWith("Windows")) throw unavailable;
                // Windows without symbolic-link privilege still supports directory junctions.
                if (!Files.exists(linked)) junction(linked, Files.createDirectory(temp.resolve("outside")));
                junction(alias, dir);
            }
            assertEquals("conflict", assertThrows(IOException.class,
                    () -> ServerResources.preview(dir, "linked.png")).getMessage());
            assertEquals("unsafe_directory", assertThrows(IOException.class,
                    () -> ServerResources.preview(alias, "ok.png")).getMessage());
        } finally {
            Files.deleteIfExists(alias);
            Files.deleteIfExists(linked);
        }
    }

    private static void junction(Path link, Path target) throws Exception {
        var process = new ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", link.toString(),
                target.toString()).redirectErrorStream(true).start();
        assertTrue(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
    }

    @Test void changedTargetCannotYieldPartialPreview() throws Exception {
        Files.write(temp.resolve("target.png"), png());
        assertEquals("conflict", assertThrows(IOException.class, () -> ServerResources.preview(temp,
                "target.png", path -> {
                    Files.write(path, new byte[]{1});
                    return Files.newInputStream(path);
                })).getMessage());
    }
}
