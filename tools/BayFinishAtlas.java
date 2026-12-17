import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original paint for the game loadout. Run from the repository root with Java 21. */
public final class BayFinishAtlas {
    private final BufferedImage image = new BufferedImage(2048, 1024, BufferedImage.TYPE_INT_RGB);
    private final Graphics2D g = image.createGraphics();
    private static final int SHADOW=0x29363f, SLOT=0x1c282f, PANEL=0x72858b, EDGE=0xa8b8b9,
            PAINT=0xd9dfe0, INK=0x445465, AMBER=0xe3ad4d, BLUE=0x233f7f;

    public static void main(String[] args) throws Exception {
        var atlas = new BayFinishAtlas();
        atlas.g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        atlas.rounds();
        atlas.ceiling();
        atlas.sides();
        // Neutral sample for vertex-tinted hardware, fins and the existing flame.
        atlas.fill(1920,816,128,208,0xffffff);
        atlas.g.dispose();
        var file = Path.of("src/main/resources/assets/j35a/textures/entity/bay_equipment.png");
        ImageIO.write(atlas.image,"png",file.toFile());
    }

    private void fill(int x,int y,int w,int h,int color) {
        g.setColor(new Color(color));
        g.fillRect(x,y,w,h);
    }

    private void path(int color,int width,int... xy) {
        g.setColor(new Color(color));
        g.setStroke(new BasicStroke(width,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        var line = new java.awt.geom.Path2D.Float();
        line.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2) line.lineTo(xy[i],xy[i+1]);
        g.draw(line);
    }

    private void stencil(String value,int x,int y,int size,int color) {
        g.setColor(new Color(color));
        g.setFont(new Font(Font.MONOSPACED,Font.BOLD,size));
        g.drawString(value,x,y);
    }

    private void plate(int x,int y,int w,int h,int base,int rim) {
        int d=Math.min(10,h/4), b=x+w, r=y+h;
        var p=new Polygon(new int[]{x+d,b-d,b,b,b-d,x+d,x,x},
                          new int[]{y,y,y+d,r-d,r,r,r-d,y+d},8);
        g.setColor(new Color(base));
        g.fill(p);
        g.setColor(new Color(rim));
        g.setStroke(new BasicStroke(2));
        g.draw(p);
        path(EDGE,2,x+2,y+d,x+d,y+2,b-d,y+2);
        for(int u:new int[]{x+9,b-9}) for(int v:new int[]{y+7,r-7}) {
            g.setColor(new Color(rim));
            g.fillOval(u-2,v-2,4,4);
        }
    }

    // Continuous wrap. Keep both edges clear of labels so the seam closes.
    private void rounds() {
        fill(0,0,2048,364,PAINT);
        fill(0,0,290,364,0xf5f4ec);
        fill(290,0,11,364,BLUE);
        fill(301,0,4,364,0xf3f6f6);
        fill(305,0,9,364,BLUE);
        fill(1315,0,593,364,0xd3dbdd);
        for(int x:new int[]{319,652,1156,1316,1814,1906}) {
            fill(x,0,3,364,0x8998a0);
            fill(x+3,0,2,364,0xf1f4f2);
            for(int y=34;y<344;y+=20) fill(x+8,y,3,3,0x79898e);
        }
        for(int y:new int[]{72,184,296}) {
            stencil("PL-15",374,y+10,32,INK);
            path(BLUE,5,362,y-11,343,y,362,y+11);
            fill(500,y-10,32,6,0xb46546);
            fill(500,y,23,4,0x798689);
            plate(561,y-17,64,34,0xc1ccd0,0x879398);
            fill(586,y-6,14,12,INK);
            plate(727,y-18,182,36,0xcbd4d6,0x98a6ab);
            fill(754,y-5,58,10,0x87999e);
            fill(818,y-5,17,10,0x87999e);
            fill(967,y-11,67,6,0x708089);
            for(int i=0;i<3;i++) fill(967,y+i*5,55-i*8,2,0x708089);
            fill(1406,y-7,244,14,0xc4ced0);
            path(0x859398,2,1405,y+6,1649,y+6);
            for(int x=1420;x<1650;x+=32) fill(x,y-3,5,5,INK);
            fill(1740,y-10,32,20,INK);
            fill(1746,y-6,6,12,AMBER);
        }
        for(int y:new int[]{127,241}) {
            fill(634,y-6,1071,12,0xafbfc4);
            fill(634,y+5,1071,2,0x7a8c95);
            for(int x=680;x<1700;x+=220) fill(x,y-6,8,12,INK);
        }
        fill(1912,0,136,364,0xb1bdbf);
        fill(1940,0,9,364,SHADOW);
        for(int y=29;y<344;y+=16) fill(1918,y,16,6,INK);
    }

    // The four coloured tabs identify the individual slots in an empty bay.
    private void ceiling() {
        fill(0,364,2048,452,SHADOW);
        fill(39,391,1970,406,0x5a6b73);
        for(int i=0;i<4;i++) {
            int y=447+i*98;
            plate(62,y-37,168,74,PANEL,SHADOW);
            fill(91,y-23,79,46,SHADOW);
            stencil("0"+(i+1),108,y+12,35,PAINT);
            fill(180,y-22,13,44,AMBER);
            plate(244,y-40,387,80,0x73848a,SHADOW);
            plate(650,y-40,675,80,0x64787f,SHADOW);
            plate(1345,y-40,358,80,0x748990,SHADOW);
            plate(1725,y-40,255,80,PANEL,SHADOW);
            for(int x=1850;x<1950;x+=16) {
                fill(x,y-22,8,44,SHADOW);
                fill(x+8,y-22,3,44,EDGE);
            }
            fill(264,y-25,1526,50,0x37464d);
            fill(280,y-19,1496,38,SLOT);
        }
        for(int i=0;i<3;i++) {
            int y=496+i*98;
            fill(49,y-10,1943,20,SLOT);
            for(int o:new int[]{-5,5}) {
                path(o<0?0x98aaad:(i==1?0xc2883b:0x697e88),6,66,y+o,352,y+o,369,y+o+12,
                     587,y+o+12,605,y+o,1396,y+o,1409,y+o-12,1640,y+o-12,1656,y+o,1975,y+o);
            }
            for(int x:new int[]{104,310,636,892,1152,1374,1677,1912}) {
                fill(x-5,y-15,18,30,SHADOW);
                fill(x,y-14,8,28,EDGE);
            }
        }
    }

    private void sides() {
        fill(0,816,2048,208,SHADOW);
        int[] cuts={36,289,569,1009,1453,1686};
        for(int i=1;i<cuts.length;i++) {
            int x=cuts[i-1], w=cuts[i]-x;
            plate(x,841,w-6,152,PANEL,SLOT);
            plate(x+19,897,w-46,78,0x5b6d75,SHADOW);
            for(int j=0;j<5;j++) fill(x+53+j*14,917,7,34,SHADOW);
            fill(x+w-111,919,51,26,SHADOW);
            fill(x+w-103,926,16,12,AMBER);
        }
        for(int y:new int[]{865,879}) {
            fill(32,y-6,1658,12,SHADOW);
            fill(32,y-2,1658,4,y==865?EDGE:0xb88e54);
        }
        for(int x=110;x<1675;x+=152) fill(x,854,10,36,0xc2cccc);
        plate(1734,842,162,154,0x667980,SLOT);
        for(int i=0;i<2;i++) {
            int y=860+i*64;
            plate(1746,y,138,48,0x44525b,SHADOW);
            fill(1771,y+11,29,24,SLOT);
            fill(1775,y+15,7,16,AMBER);
            fill(1811,y+16,45,5,EDGE);
            fill(1811,y+25,31,3,EDGE);
        }
    }
}
