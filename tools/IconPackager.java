import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Creates deterministic Linux PNG, Windows ICO and macOS ICNS icons from one ORRERY logo. */
public final class IconPackager {
    private static final int WINDOWS_ICON_SIZE = 256;
    private static final int MAC_ICON_SIZE = 512;

    private IconPackager() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: java IconPackager <logo.jpg> <output-directory>");
        }
        Path source = Path.of(args[0]);
        Path output = Path.of(args[1]);
        if (!Files.isRegularFile(source)) {
            throw new IOException("ORRERY logo file does not exist: " + source);
        }
        BufferedImage original = ImageIO.read(source.toFile());
        if (original == null || original.getWidth() != original.getHeight()) {
            throw new IOException("ORRERY logo must be a readable square image");
        }
        Files.createDirectories(output);

        BufferedImage linux = resize(original, WINDOWS_ICON_SIZE);
        Files.write(output.resolve("orrery.png"), png(linux));
        writeWindowsIcon(output.resolve("orrery.ico"), original);
        writeMacIcon(output.resolve("orrery.icns"), png(resize(original, MAC_ICON_SIZE)));
    }

    private static BufferedImage resize(BufferedImage source, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(source, 0, 0, size, size, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", bytes)) {
            throw new IOException("The Java runtime does not provide a PNG encoder");
        }
        return bytes.toByteArray();
    }

    private static void writeWindowsIcon(Path destination, BufferedImage source) throws IOException {
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        List<byte[]> images = new ArrayList<>(sizes.length);
        for (int size : sizes) {
            images.add(png(resize(source, size)));
        }
        int firstImageOffset = 6 + sizes.length * 16;
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(destination))) {
            writeLittleEndianShort(out, 0);
            writeLittleEndianShort(out, 1);
            writeLittleEndianShort(out, sizes.length);
            int offset = firstImageOffset;
            for (int index = 0; index < sizes.length; index++) {
                int size = sizes[index];
                byte[] image = images.get(index);
                out.writeByte(size == 256 ? 0 : size);
                out.writeByte(size == 256 ? 0 : size);
                out.writeByte(0);
                out.writeByte(0);
                writeLittleEndianShort(out, 1);
                writeLittleEndianShort(out, 32);
                writeLittleEndianInt(out, image.length);
                writeLittleEndianInt(out, offset);
                offset += image.length;
            }
            for (byte[] image : images) {
                out.write(image);
            }
        }
    }

    private static void writeMacIcon(Path destination, byte[] png) throws IOException {
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(destination))) {
            out.writeBytes("icns");
            writeBigEndianInt(out, png.length + 16);
            out.writeBytes("ic09");
            writeBigEndianInt(out, png.length + 8);
            out.write(png);
        }
    }

    private static void writeLittleEndianShort(DataOutputStream out, int value) throws IOException {
        out.writeByte(value & 0xff);
        out.writeByte((value >>> 8) & 0xff);
    }

    private static void writeLittleEndianInt(DataOutputStream out, int value) throws IOException {
        out.writeByte(value & 0xff);
        out.writeByte((value >>> 8) & 0xff);
        out.writeByte((value >>> 16) & 0xff);
        out.writeByte((value >>> 24) & 0xff);
    }

    private static void writeBigEndianInt(DataOutputStream out, int value) throws IOException {
        out.writeInt(value);
    }
}
