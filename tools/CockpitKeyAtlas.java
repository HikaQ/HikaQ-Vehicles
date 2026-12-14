import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Original game glyphs, drawn without a system font. Run from the project root:
 * java tools/CockpitKeyAtlas.java
 * Cells are 32 x 32 with a two-texel safe border. The front row uses only the
 * middle 28 x 14 texels. All legends share one masked, vertex-tinted material.
 */
public class CockpitKeyAtlas {
    private static final int S = 4;
    private static final BufferedImage ATLAS = new BufferedImage(256*S,128*S,BufferedImage.TYPE_INT_ARGB);
    private static Graphics2D g;

    private static void gray(int value) { g.setColor(new Color(value,value,value)); }
    private static void line(int... xy) {
        Path2D p = new Path2D.Float();
        p.moveTo(xy[0],xy[1]);
        for (int i=2;i<xy.length;i+=2) p.lineTo(xy[i],xy[i+1]);
        g.draw(p);
    }
    private static void bar(int x,int y,int w,int h) { g.fillRoundRect(x,y,w,h,1,1); }
    private static void tile(int i) {
        g = ATLAS.createGraphics();
        g.scale(S,S);
        g.translate(16+i%8*32,16+i/8*32);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        int h=i<12 ? 7 : 14;
        gray(17);
        g.fillRoundRect(-14,-h,28,h*2,4,4);
        g.setPaint(new GradientPaint(0,-h,new Color(77,77,77),0,h,new Color(28,28,28)));
        g.fillRoundRect(-13,-h+1,26,h*2-2,3,3);
        gray(98);
        bar(-10,-h+1,20,1);
        g.setStroke(new BasicStroke(2.0f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));
        gray(248);
        // Six graphic controls on each side, ordered from the pilot's left.
        switch (i) {
            case 0 -> bar(-5,-1,10,2);
            case 1 -> { bar(-5,-1,10,2); bar(-1,-4,2,8); }
            case 2 -> { g.drawOval(-4,-4,8,8); g.fillArc(-4,-4,8,8,90,180); }
            case 3 -> { bar(-6,0,3,4); bar(-1,-2,3,6); bar(4,-4,3,8); }
            case 4 -> { g.drawRect(-6,-3,12,6); line(0,-2,0,2); }
            case 5 -> { for (int y=-4;y<=2;y+=3) bar(-6,y,12,2); }
            case 6 -> line(4,-4,-2,0,4,4);
            case 7 -> line(-4,-4,2,0,-4,4);
            case 8 -> { line(-5,2,0,-2,5,2); }
            case 9 -> { line(-5,-2,0,2,5,-2); }
            case 10 -> { line(-2,-3,-6,0,-2,3); line(-5,0,5,0,5,-3); }
            case 11 -> line(-6,0,-2,3,5,-4);
            // Four side keys, bottom to top. Position coded without letters.
            case 12,13,14,15 -> {
                int n=i-11;
                bar(-8,-5,16,3);
                for (int j=0;j<n;j++) bar(-2*(n-1)+4*j-1,2,2,5);
            }
            // Six larger console keys. The renderer adds a separate status lens
            // in the engraved channel above each symbol.
            case 16,17,18,19,20,21 -> {
                gray(14); bar(-10,-10,20,5);
                gray(91); bar(-8,-9,16,3);
                gray(248);
                g.translate(0,3);
                g.setStroke(new BasicStroke(2.4f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_ROUND));
                switch(i) {
                    case 16 -> { bar(-5,-5,3,10); bar(2,-5,3,10); }
                    case 17 -> {
                        g.drawArc(-2,-5,9,10,-90,180); line(2,-4,2,4);
                        for(int y=-4;y<=4;y+=4) bar(-7,y-1,6,2);
                    }
                    case 18 -> {
                        g.fillOval(-3,-3,6,6);
                        for(int j=0;j<8;j++){bar(-1,-7,2,3);g.rotate(Math.PI/4);}
                    }
                    case 19 -> {line(-6,0,0,-5,6,0);line(-6,6,0,1,6,6);}
                    case 20 -> {
                        bar(-2,-6,4,4);bar(-7,2,4,4);bar(3,2,4,4);
                        line(-5,2,-5,0,5,0,5,2);line(0,-3,0,0);
                    }
                    case 21 -> {g.drawArc(-7,-4,14,12,0,180);bar(-9,3,18,2);}
                }
            }
            case 22,23 -> {bar(-6,-2,12,4); if(i==23)bar(-2,-7,4,14);}
            // Two-level annunciator with recessed lens, separator and ridged base.
            case 24 -> {
                gray(18);bar(-11,-10,22,9);
                gray(82);bar(-9,-8,18,5);
                gray(102);bar(-8,4,16,2);bar(-8,8,16,1);
            }
        }
        g.dispose();
    }

    public static void main(String[] args) throws Exception {
        for(int i=0;i<=24;i++)tile(i);
        BufferedImage out = new BufferedImage(256,128,BufferedImage.TYPE_INT_ARGB);
        Graphics2D down = out.createGraphics();
        down.drawImage(ATLAS.getScaledInstance(256,128,Image.SCALE_AREA_AVERAGING),0,0,null);
        down.dispose();
        ImageIO.write(out,"PNG",Path.of("src/main/resources/assets/j35a/textures/entity/cockpit_keys.png").toFile());
    }
}
