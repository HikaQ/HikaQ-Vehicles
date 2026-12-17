import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Original smoke masks for the wheel wisps and the lengthwise exhaust ribbon. */
public final class TouchdownMask {
    private static double value(int x, int y) {
        int a = x * 0x1f123bb5 ^ y * 0x05491333;
        a = (a ^ a >>> 16) * 0x45d9f3b;
        a = (a ^ a >>> 16) * 0x45d9f3b;
        return (a ^ a >>> 16) / 2147483648.0;
    }
    private static double blend(double a, double b, double t) {
        return a + (b - a) * t * t * (3 - 2 * t);
    }
    private static double noise(double x, double y) {
        int i = (int)Math.floor(x), j = (int)Math.floor(y);
        return blend(blend(value(i,j), value(i+1,j), x-i),
                     blend(value(i,j+1), value(i+1,j+1), x-i), y-j);
    }
    // Blend a second sample one wrap away. This keeps both density and the
    // first derivative continuous where the strip repeats along the trail.
    private static double loop(double x, double y, double period) {
        return blend(noise(x,y*period), noise(x,(y-1)*period), y);
    }

    private static void trail() throws Exception {
        int w=128, h=512;
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
            double u=(x+.5)*2/w-1, v=(y+.5)/h;
            double shift=.19*loop(2.1,v,5)+.08*loop(7.2,v,17);
            double stretch=.86+.11*loop(1.4,v,8);
            double p=(u+shift*(1-u*u))/stretch;
            double density=0;
            for(double f=1.9,gain=.64;f<34;f*=2.1,gain*=.60)
                density+=gain*loop(2.8+p*f+shift,v,f*3.8);
            double fade=Math.max(0,1-p*p);
            double alpha=Math.clamp((.78+.63*density)*fade*fade,0,1);
            image.setRGB(x,y,(int)Math.round(255*alpha)<<24|0xffffff);
        }
        ImageIO.write(image,"png",new File("src/main/resources/assets/j35a/textures/entity/exhaust_trail.png"));
    }
    public static void main(String[] args) throws Exception {
        trail();
        int size = 128;
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double u = (x+.5)*2/size-1, v = (y+.5)*2/size-1;
            double n = 0;
            for (double f = 3.5, w = .6; f < 62; f *= 2.03, w *= .54)
                n += w * noise(u*f+4.3, v*f+1.2);
            double radial = Math.max(0, 1 - u*u - v*v);
            double opacity = Math.min(1, Math.max(0, .91 + n) * radial * Math.sqrt(radial));
            image.setRGB(x, y, (int)Math.round(opacity*255) << 24 | 0xffffff);
        }
        ImageIO.write(image, "png", new File("src/main/resources/assets/j35a/textures/entity/touchdown.png"));
    }
}
