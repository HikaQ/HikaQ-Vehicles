import com.example.j35a.visual.PilotAppearance;
import com.example.j35a.network.PilotSkinC2SPacket;
import java.util.Arrays;
import java.util.UUID;

public final class PilotAppearanceChecks {
    private static int checks;
    public static void main(String[] args) {
        UUID pilot=UUID.fromString("d7f638fd-13d1-38b8-a87b-1475ce1a9013");
        byte[] pixels=new byte[PilotAppearance.PIXEL_BYTES];new java.util.Random(73).nextBytes(pixels);
        var empty=PilotAppearance.identity(pilot,"Pilot",127,false,PilotAppearance.EMPTY);
        var skin=empty.withSkin(true,pixels);String hash=skin.digest();
        check(skin.hasPixels()&&skin.slim(),"capture");pixels[0]^=73;check(skin.digest().equals(hash)&&skin.pixels()[0]!=pixels[0],"input defensive copy");
        var exposed=skin.pixels();exposed[4]^=17;check(!Arrays.equals(exposed,skin.pixels()),"output defensive copy");
        var saved=PilotAppearance.read(skin.tag());check(saved.id().equals(pilot)&&saved.digest().equals(hash)&&saved.slim(),"NBT skin and identity round trip");
        check(empty.withSkin(false,saved.pixels()).digest().equals(hash),"model type independent of pixel identity");
        check(PilotAppearance.identity(pilot,"Pilot",127,false,skin)==skin,"unchanged identity does not resend bitmap");
        for(int layers=0;layers<128;layers++) {
            var next=PilotAppearance.identity(pilot,"Pilot",layers,true,skin);
            var read=PilotAppearance.read(next.tag());check(read.layers()==layers&&read.invisible()&&read.digest().equals(hash),"skin layers persist");
        }
        var other=PilotAppearance.identity(UUID.randomUUID(),"Other",0,false,skin);
        check(!other.hasPixels(),"new driver cannot inherit old driver's skin");
        check(skin.sameSkinAs(saved),"server echo confirms desired skin");
        check(!empty.sameSkinAs(empty)&&!skin.sameSkinAs(empty),"missing pixels are never an acknowledgement");
        check(!skin.sameSkinAs(other.withSkin(true,skin.pixels())),"same skin on a different pilot does not confirm");
        check(!skin.sameSkinAs(saved.withSkin(false,skin.pixels())),"model change with identical pixels must sync");
        check(!skin.sameSkinAs(saved.withSkin(true,pixels)),"stale bitmap must not suppress retry");
        check(skin.sameSkinAs(PilotAppearance.identity(pilot,"Pilot",125,true,skin)),"layer or visibility changes need no new upload");
        check(!PilotAppearance.read(new net.minecraft.nbt.CompoundTag()).present(),"old recordings stay compatible");
        var bad=skin.tag();bad.putByteArray("Pixels",new byte[400]);check(!PilotAppearance.read(bad).present(),"invalid bitmap rejected");
        var packet=new PilotSkinC2SPacket(31,true,skin.pixels());var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {packet.write(buf);check(buf.readableBytes()==PilotAppearance.PIXEL_BYTES+5,"fixed packet size");
            var decoded=PilotSkinC2SPacket.CODEC.decode(buf);check(decoded.entityId()==31&&decoded.slim()&&Arrays.equals(packet.pixels(),decoded.pixels()),"packet round trip");}
        finally {buf.release();}
        for(int size:new int[]{0,4,5,PilotAppearance.PIXEL_BYTES+4,PilotAppearance.PIXEL_BYTES+6}) {
            buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());buf.writeZero(size);
            try {boolean rejected=false;try{PilotSkinC2SPacket.CODEC.decode(buf);}catch(io.netty.handler.codec.DecoderException expected){rejected=true;}
                check(rejected,"malformed payload size rejected before allocation");}finally{buf.release();}
        }
        System.out.println("PASS: "+checks+" portable pilot appearance checks");
    }
    private static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
}
