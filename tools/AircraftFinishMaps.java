import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Path;

/** Run with java tools/AircraftFinishMaps.java at the project root after regenerating the paint. */
public class AircraftFinishMaps {
    private static final Path TEXTURES = Path.of("src/main/resources/assets/j35a/textures/entity");

    public static void main(String[] args) throws Exception {
        maps(71, 9, "radome");
        maps(96, 10, "skin", "skin_plain", "skin_belly", "skin_side", "fin", "fin_inner",
                "fin_reverse", "gear_paint", "bay_nose_skin", "bay_main_skin");
        maps(132, 230, "exhaust", "petal");
        maps(163, 230, "metal", "wheel_metal");
    }

    private static void maps(int gloss, int f0, String... names) throws Exception {
        for (String name : names) {
            BufferedImage source = ImageIO.read(TEXTURES.resolve(name + ".png").toFile());
            int w = source.getWidth(), h = source.getHeight();
            BufferedImage channels = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int[] values = source.getRGB(0, 0, w, h, null, 0, w);
            long sum = 0;
            for (int c : values) sum += (c >> 8) & 255;
            int mean = (int) (sum / values.length);
            for (int i = 0; i < values.length; i++) {
                // LabPBR smoothness, dielectric F0 or iron, no porosity, non-emissive.
                int satin = gloss + Math.clamp((((values[i] >> 8) & 255) - mean) / 2, -18, 8);
                values[i] = 0xff000000 | satin << 16 | f0 << 8;
            }
            channels.setRGB(0, 0, w, h, values, 0, w);
            File file = TEXTURES.resolve(name + "_s.png").toFile();
            if (!ImageIO.write(channels, "png", file)) throw new IllegalStateException(file.toString());
        }
    }
}
