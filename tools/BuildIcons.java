import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Run from the repository root with java tools/BuildIcons.java. No game classes needed. */
public final class BuildIcons {
    private static final Path ART = Path.of("assets-source/branding");
    private static final Path ASSETS = Path.of("src/main/resources/assets/j35a");

    public static void main(String[] args) throws IOException {
        compile("hikaq.png", "icon.png", 256, false);
        compile("j35a.png", "textures/item/j35a_spawn_egg.png", 32, true);
    }

    private static void compile(String source, String target, int size, boolean sprite) throws IOException {
        BufferedImage original = ImageIO.read(ART.resolve(source).toFile());
        if (original == null || original.getWidth() != original.getHeight()
                || (sprite && !original.getColorModel().hasAlpha())) {
            throw new IOException("Invalid icon source " + source);
        }
        BufferedImage icon = new BufferedImage(size, size,
                sprite ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = icon.createGraphics();
        try {
            graphics.drawImage(original.getScaledInstance(size, size, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        } finally {
            graphics.dispose();
        }
        // item/generated extrudes the contour. Keep a binary silhouette at the atlas resolution.
        if (sprite) {
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int pixel = icon.getRGB(x, y);
                    icon.setRGB(x, y, (pixel >>> 24) >= 128 ? pixel | 0xff000000 : 0);
                }
            }
        }
        Path output = ASSETS.resolve(target);
        Files.createDirectories(output.getParent());
        ImageIO.write(icon, "png", output.toFile());
    }
}
