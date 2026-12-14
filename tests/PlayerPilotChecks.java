import com.example.j35a.visual.PlayerPilotPose;
import com.example.j35a.visual.CockpitPose;
import com.example.j35a.network.PilotLookC2SPacket;
import org.joml.Vector3f;

/** Contact, rigid limb dimensions, fixed neck, packet boundaries, and history-independent poses. */
public final class PlayerPilotChecks {
    private static int checks;
    public static void main(String[] args) throws Exception {
        var rows=new com.google.gson.JsonArray();var heads=new com.google.gson.JsonArray();
        for(boolean slim:new boolean[]{false,true})for(int p=-10;p<=10;p++)for(int r=-10;r<=10;r++)for(int t=0;t<=10;t++) {
            var controls=new CockpitPose(new Vector3f(p/10f,r/10f,0),t/10f);
            for(boolean left:new boolean[]{true,false}) {
                String control=left?"throttle":"stick";
                var grip=controls.transform("cockpit_"+control).transformPosition(CockpitPose.point(control+"_grip"));
                var part=PlayerPilotPose.arm(left,slim,left?5:-5,slim?2.5f:2,grip);
                var matrix=part.matrix();var contact=matrix.transformPosition(PlayerPilotPose.palm(left,slim));
                require(contact.distance(grip)<2e-6,"palm fixed to grip");
                // Only the shaft is visible under a solid vanilla hand. Check
                // its end against the bare arm, even with skin layers disabled.
                var tip=controls.transform("cockpit_"+control).transformPosition(
                        CockpitPose.point(control+"_grip").sub(0,left?0:.055f,0));
                var localTip=new org.joml.Matrix4f(matrix).invert().transformPosition(tip);
                float centre=(slim?.5f:1)*(left?1:-1);
                require(Math.abs(localTip.x-centre)<(slim?1.5f:2f)&&Math.abs(localTip.y-4)<6
                        &&Math.abs(localTip.z)<2,"shaft reaches inside block hand");
                var euler=part.modelAngles();
                var rendered=new PlayerPilotPose.Part(part.position(),new org.joml.Quaternionf().rotationZYX(euler.z,euler.y,euler.x));
                require(rendered.matrix().transformPosition(PlayerPilotPose.palm(left,slim)).distance(grip)<2e-6,"Minecraft Euler palm contact");
                float unit=PlayerPilotPose.SCALE/16;
                require(Math.abs(matrix.transformDirection(new Vector3f(0,12,0)).length()-.48f)<2e-6,"fixed vanilla arm length");
                require(Math.abs(matrix.transformDirection(new Vector3f(1,0,0)).length()-unit)<1e-6,"uniform X scale");
                require(Math.abs(matrix.transformDirection(new Vector3f(0,0,1)).length()-unit)<1e-6,"uniform Z scale");
                var shoulder=matrix.transformPosition(new Vector3f());
                require(shoulder.z>4.38f&&shoulder.z<4.60f,"shoulder remains within torso depth allowance");
                require(Math.abs(Math.abs(shoulder.x)-.2f)<1e-6,"shoulder width fixed");
                require(Math.abs(part.rotation().lengthSquared()-1)<1e-5,"rigid rotation");
                if(Math.abs(p)==10&&Math.abs(r)==10&&(t==0||t==10)||p==0&&r==0&&t==5) {
                    var row=new com.google.gson.JsonObject();row.addProperty("slim",slim);row.addProperty("left",left);row.addProperty("pitch",p/10f);row.addProperty("roll",r/10f);row.addProperty("power",t/10f);
                    var values=new com.google.gson.JsonArray();for(float v:matrix.get(new float[16]))values.add(v);row.add("matrix",values);rows.add(row);
                }
            }
        }
        for(int y=-100;y<=100;y+=2)for(int p=-40;p<=40;p+=2) {
            var look=PlayerPilotPose.limitLook(y,p);var head=PlayerPilotPose.head(look);
            require(Math.abs(look.x)<=50&&look.y>=-12&&look.y<=22,"bounded head look");
            // Regression: rotating the head previously displaced the neck by
            // up to 0.117 model units. Its pivot must now remain attached.
            var neck=head.matrix().transformPosition(new Vector3f());
            require(neck.distance(new Vector3f(0,.77f,4.52f))<1e-6,"neck fixed throughout look range");
            if(y>=-50&&y<=50&&p>=-12&&p<=22) {
                var row=new com.google.gson.JsonObject();row.addProperty("yaw",y);row.addProperty("pitch",p);
                var matrix=new com.google.gson.JsonArray();for(float v:head.matrix().get(new float[16]))matrix.add(v);
                row.add("matrix",matrix);heads.add(row);
            }
            require(head.rotation().equals(PlayerPilotPose.head(look).rotation()),"seek-independent head pose");
            var euler=head.modelAngles();var rendered=new org.joml.Quaternionf().rotationZYX(euler.z,euler.y,euler.x);
            require(Math.abs(Math.abs(rendered.dot(head.rotation()))-1)<1e-6,"Minecraft Euler head rotation");
        }
        var neutral=PlayerPilotPose.head(new Vector3f());
        require(neutral.rotation().equals(new org.joml.Quaternionf()),"neutral head is level");
        require(PlayerPilotPose.limitLook(Float.NaN,Float.POSITIVE_INFINITY).equals(new Vector3f()),"invalid look safely neutral");
        for(int y:new int[]{-500,0,500})for(int p:new int[]{-120,0,220}) {
            var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {var packet=new PilotLookC2SPacket(42,y,p);packet.write(buf);require(packet.equals(PilotLookC2SPacket.CODEC.decode(buf)),"look packet round trip");}
            finally {buf.release();}
        }
        for(int[] input:new int[][]{{501,0},{-501,0},{0,-121},{0,221}}) {
            var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {new PilotLookC2SPacket(42,input[0],input[1]).write(buf);boolean rejected=false;try{PilotLookC2SPacket.CODEC.decode(buf);}catch(io.netty.handler.codec.DecoderException expected){rejected=true;}require(rejected,"reject invalid look packet");}
            finally {buf.release();}
        }
        if(args.length>0){var out=java.nio.file.Path.of(args[0]);java.nio.file.Files.createDirectories(out.getParent());java.nio.file.Files.writeString(out,rows.toString());}
        if(args.length>1){var out=java.nio.file.Path.of(args[1]);java.nio.file.Files.createDirectories(out.getParent());java.nio.file.Files.writeString(out,heads.toString());}
        System.out.println("PASS: "+checks+" player pilot contact, fixed-neck and look assertions");
    }
    private static void require(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
}
