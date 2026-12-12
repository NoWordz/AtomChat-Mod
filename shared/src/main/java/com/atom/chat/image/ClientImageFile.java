package com.atom.chat.image;

import com.atom.chat.util.DataMigration;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Codec;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.Image;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.zip.CRC32;

/** Stable reads for user-editable profile images and sticker thumbnails. Worker thread only. */
public final class ClientImageFile {
    private ClientImageFile() {}

    public static Path find(Path dir, Predicate<String> accepts) throws IOException {
        DataMigration.noLinks(dir);
        if (Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) return null;
        try (var entries = Files.list(dir)) {
            for (Path file : entries.filter(p -> accepts.test(p.getFileName().toString())).sorted().toList()) {
                DataMigration.noLinks(file);
                if (attributes(file).isRegularFile()) return file;
            }
        }
        return null;
    }

    private static BasicFileAttributes attributes(Path file) throws IOException {
        return Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    public static byte[] read(Path file) throws IOException {
        DataMigration.noLinks(file);
        var before = attributes(file);
        if (!before.isRegularFile() || before.size() <= 0 || before.size() > ImageBounds.MAX_BYTES)
            throw new IOException("Invalid image size or type: " + file);
        byte[] bytes;
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes((int) before.size() + 1);
        }
        var after = attributes(file);
        if (!after.isRegularFile() || before.size() != bytes.length || after.size() != bytes.length
                || !before.creationTime().equals(after.creationTime())
                || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !Objects.equals(before.fileKey(), after.fileKey()))
            throw new IOException("Image changed during read: " + file);
        return bytes;
    }

    /** A lazy encoded Image may open despite truncated pixels or a missing final PNG chunk. */
    public static Image decode(byte[] bytes) throws IOException {
        int n = bytes.length;
        if (ImageBounds.rejection(bytes) != null || !switch (bytes[0] & 255) {
            case 0x89 -> completePng(bytes);
            case 0xff -> bytes[n - 2] == (byte) 0xff && bytes[n - 1] == (byte) 0xd9;
            case 'G' -> bytes[n - 1] == 0x3b;
            case 'R' -> Integer.reverseBytes(ByteBuffer.wrap(bytes).getInt(4)) == n - 8;
            default -> false;
        }) throw new IOException("Incomplete or unsupported image");
        try (Data data = Data.makeFromBytes(bytes); Codec codec = Codec.makeFromData(data);
             Bitmap pixels = new Bitmap()) {
            var info = codec.getImageInfo();
            int w = info.getWidth(), h = info.getHeight();
            if (w <= 0 || h <= 0 || (long) w * h > ImageBounds.MAX_PIXELS
                    || !pixels.allocN32Pixels(w, h, info.getColorAlphaType() == ColorAlphaType.OPAQUE))
                throw new IOException("Invalid image dimensions");
            // The UI uses frame zero. Validate subsequent frames before handing off the bitmap.
            for (int i = 1; i < codec.getFrameCount(); i++) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Image load cancelled");
                codec.readPixels(pixels, i);
            }
            codec.readPixels(pixels);
            Image image = Image.makeFromBitmap(pixels.setImmutable());
            if (image == null) throw new IOException("Unable to decode image pixels");
            return image;
        }
    }

    private static boolean completePng(byte[] bytes) {
        var chunks = ByteBuffer.wrap(bytes);
        chunks.position(8);
        var crc = new CRC32();
        while (chunks.remaining() >= 12) {
            int length = chunks.getInt();
            if (length < 0 || length > chunks.remaining() - 8) return false;
            crc.reset();
            crc.update(bytes, chunks.position(), length + 4);
            int type = chunks.getInt();
            chunks.position(chunks.position() + length);
            if ((int) crc.getValue() != chunks.getInt()) return false;
            if (type == 0x49454e44) return length == 0 && !chunks.hasRemaining(); // IEND
        }
        return false;
    }

    public static Image thumbnail(byte[] bytes, int maxDim) throws IOException {
        return ImageLoader.downscale(decode(bytes), maxDim);
    }
}
