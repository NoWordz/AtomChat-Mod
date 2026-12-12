package com.atom.chat.config;

import com.atom.chat.pack.ServerPack;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** Directory transaction for server-owned emotes. No client/personal directory is ever used. */
public final class ServerResources {
    private ServerResources() {}
    public static final long MAX_BYTES=16L*1024*1024;
    public static List<AdminAsset> list(Path dir) throws IOException {
        return list(dir, null, Map.of());
    }

    /** Keep the exact bytes used to hash a live inventory, even during a partial replacement. */
    public static List<AdminAsset> list(Path dir, Map<AdminAsset, byte[]> contents,
                                       Map<AdminAsset, byte[]> previous) throws IOException {
        if(Files.notExists(dir, LinkOption.NOFOLLOW_LINKS))return List.of();
        checkPreviewDirectory(dir);
        var result=new ArrayList<AdminAsset>(); long total=0;
        try(var stream=Files.list(dir)) {
            for(var path:stream.sorted().toList()) {
                String name=ServerPack.normalizeName(path.getFileName().toString());
                if(!ServerPack.isSafeName(name))continue;
                var before = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!before.isRegularFile()) continue;
                long size = before.size();
                // Older servers allowed 64 MiB. Expose their inventory so an admin can reduce it to 16 MiB.
                checkInventory(result.size(), total, size);
                byte[] bytes;
                try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    bytes = input.readNBytes((int) size + 1);
                }
                var after = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (bytes.length != size || !after.isRegularFile() || size != after.size()
                        || !before.lastModifiedTime().equals(after.lastModifiedTime())
                        || !Objects.equals(before.fileKey(), after.fileKey())) throw new IOException("conflict");
                total += bytes.length;
                var asset = new AdminAsset(name, ServerPack.sha256Hex(bytes), bytes.length, null);
                if (contents != null && size <= MAX_BYTES) {
                    var known = previous.get(asset);
                    if (known == null) validateCompleteImage(bytes);
                    contents.put(asset, known == null ? bytes : known);
                }
                result.add(asset);
            }
        }
        if(result.stream().map(AdminAsset::name).distinct().count()!=result.size())throw new IOException("duplicate_name");
        if (contents != null) result.sort(Comparator.comparing(AdminAsset::name));
        return List.copyOf(result);
    }
    private static void checkInventory(int count, long total, long size) throws IOException {
        if (count >= 1000 || size > 64L * 1024 * 1024 - total) throw new IOException("too_large");
    }

    @FunctionalInterface
    interface Opener {
        InputStream open(Path path) throws IOException;
    }

    /** Resolve the wire name afresh, retaining legacy inventory limits without hashing other files. */
    public static AdminAsset preview(Path dir, String name) throws IOException {
        return preview(dir, name, path -> Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS));
    }

    static AdminAsset preview(Path dir, String name, Opener opener) throws IOException {
        if (!ServerPack.isSafeName(name)) throw new IOException("conflict");
        checkPreviewDirectory(dir);
        var names = new HashSet<String>();
        long total = 0;
        Path target = null;
        BasicFileAttributes before = null;
        try (var stream = Files.list(dir)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                String normalized = ServerPack.normalizeName(path.getFileName().toString());
                if (!ServerPack.isSafeName(normalized)) continue;
                var attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attrs.isRegularFile()) continue;
                checkInventory(names.size(), total, attrs.size());
                if (!names.add(normalized)) throw new IOException("duplicate_name");
                total += attrs.size();
                if (name.equals(normalized)) {
                    target = path;
                    before = attrs;
                }
            }
        }
        if (target == null || !dir.normalize().equals(target.normalize().getParent())
                || before.size() > MAX_BYTES) throw new IOException("conflict");
        checkPreviewDirectory(dir);
        byte[] bytes;
        try (var input = opener.open(target)) {
            bytes = input.readNBytes((int) before.size() + 1);
        }
        var after = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!after.isRegularFile() || bytes.length != before.size() || after.size() != bytes.length
                || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !before.creationTime().equals(after.creationTime())
                || !Objects.equals(before.fileKey(), after.fileKey())) throw new IOException("conflict");
        return AdminAsset.imported(name, bytes);
    }

    private static void checkPreviewDirectory(Path dir) throws IOException {
        try {
            var attrs = Files.readAttributes(dir, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attrs.isSymbolicLink() || attrs.isOther()) throw new IOException("unsafe_directory");
            if (!attrs.isDirectory()) throw new IOException("conflict");
        } catch (NoSuchFileException missing) {
            throw new IOException("conflict", missing);
        }
    }

    public static String fingerprint(List<AdminAsset> list) {
        StringBuilder text=new StringBuilder();list.stream().sorted(Comparator.comparing(AdminAsset::name))
                .forEach(a->text.append(a.name()).append(':').append(a.hash()).append(':').append(a.size()).append('\n'));
        return ServerPack.sha256Hex(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    /** ImageIO can decode a first frame even before a PNG/GIF/JPEG copy finishes. */
    public static void validateCompleteImage(byte[] bytes) throws IOException {
        int n = bytes.length;
        if (n < 12 || (bytes[0] == (byte) 0x89 && (bytes[n-8] != 'I' || bytes[n-7] != 'E'
                || bytes[n-6] != 'N' || bytes[n-5] != 'D'))
                || (bytes[0] == 'G' && bytes[n-1] != 0x3b)
                || (bytes[0] == (byte) 0xff && (bytes[n-2] != (byte) 0xff || bytes[n-1] != (byte) 0xd9)))
            throw new IOException("bad_image");
        validateImage(bytes);
    }

    public static void validateImage(byte[] bytes) throws IOException {
        if(bytes==null||bytes.length==0||bytes.length>MAX_BYTES)throw new IOException("bad_image");
        try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext())throw new IOException("bad_image");
            var reader=readers.next();
            try {
                reader.setInput(in,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<=0||h<=0||(long)w*h>16_777_216)throw new IOException("bad_image");
                if(reader.read(0)==null)throw new IOException("bad_image");
            }finally{reader.dispose();}
        } catch(RuntimeException invalid){throw new IOException("bad_image",invalid);}
    }
    public static byte[] read(Path dir,AdminAsset asset) throws IOException {
        Path file=dir.resolve(asset.name()).normalize();
        if(!Files.exists(file)&&Files.isDirectory(dir))try(var paths=Files.list(dir)){
            file=paths.filter(p->ServerPack.normalizeName(p.getFileName().toString()).equals(asset.name())).findFirst().orElse(file);
        }
        if(!file.getParent().equals(dir.normalize())||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("conflict");
        if(Files.size(file)!=asset.size()||asset.size()<0||asset.size()>MAX_BYTES)throw new IOException("conflict");
        byte[] bytes;
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = stream.readNBytes((int) asset.size() + 1);
        }
        if (bytes.length != asset.size()) throw new IOException("conflict");
        if(!ServerPack.sha256Hex(bytes).equals(asset.hash()))throw new IOException("conflict");return bytes;
    }
    public static synchronized void commit(Path dir,String expected,List<AdminAsset> desired,int maxFiles,long maxBytes,BooleanSupplier persist) throws IOException {
        var before=list(dir);
        if(!fingerprint(before).equals(expected))throw new IOException("conflict");
        if(desired==null||desired.size()>Math.min(200,maxFiles))throw new IOException("too_large");
        var existing=new HashMap<String,AdminAsset>();for(var asset:before)existing.put(asset.name(),asset);
        var names=new HashSet<String>();long size=0;
        Path absolute=dir.toAbsolutePath().normalize(),parent=absolute.getParent();Files.createDirectories(parent);
        Path stage=Files.createTempDirectory(parent,"emotes-draft-"),backup=null;boolean swapped=false;
        try {
            for(var asset:desired) {
                if(asset==null||asset.name()==null||!asset.name().equals(ServerPack.normalizeName(asset.name()))||!ServerPack.isSafeName(asset.name())||!names.add(asset.name()))throw new IOException("duplicate_name");
                if(asset.size()<=0||asset.size()>MAX_BYTES||(size+=asset.size())>Math.min(MAX_BYTES,maxBytes))throw new IOException("too_large");
                byte[] bytes;
                if(asset.data()==null) {
                    if(!asset.equals(existing.get(asset.name())))throw new IOException("conflict");
                    bytes=read(dir,asset);
                } else {
                    try{bytes=asset.bytes();}catch(IllegalArgumentException invalid){throw new IOException("bad_image",invalid);}
                    if(bytes.length!=asset.size()||!ServerPack.sha256Hex(bytes).equals(asset.hash()))throw new IOException("bad_image");
                    validateCompleteImage(bytes);
                }
                Files.write(stage.resolve(asset.name()),bytes,StandardOpenOption.CREATE_NEW);
            }
            if(!fingerprint(list(dir)).equals(expected))throw new IOException("conflict");
            // Preserve non-pack files (including invalid names) rather than deleting unrelated admin files.
            if(Files.exists(absolute))try(var entries=Files.list(absolute)) {
                for(var path:entries.toList())if(!existing.containsKey(ServerPack.normalizeName(path.getFileName().toString()))) {
                    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("unsafe_directory");
                    Files.copy(path,stage.resolve(path.getFileName()),StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
            if(Files.exists(absolute)) {backup=parent.resolve("emotes-backup-"+UUID.randomUUID());Files.move(absolute,backup);}
            Files.move(stage,absolute);swapped=true;
            if(!persist.getAsBoolean())throw new IOException("failed");
        } catch(IOException|RuntimeException error) {
            if(swapped)removeTree(absolute);
            if(backup!=null&&Files.exists(backup))Files.move(backup,absolute);
            throw error;
        } finally {
            if(Files.exists(stage))removeTree(stage);
        }
        // Failed backup cleanup is not a failed commit: retain it for the administrator.
        if(backup!=null)try{removeTree(backup);}catch(IOException ignored){}
    }
    private static void removeTree(Path root) throws IOException {
        try(var paths=Files.walk(root)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}
    }
}
