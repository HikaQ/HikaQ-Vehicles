package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.J35ANetworking;
import com.example.j35a.network.ToggleStateC2SPacket;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Properties;

/** Only appearance preferences are stored locally. Dismount is validated by the server. */
public final class CabinScreen extends Screen {
    private static final java.nio.file.Path FILE=FabricLoader.getInstance().getConfigDir().resolve("j35a-cabin.properties");
    private static int brightness=100;
    private static boolean heading=true;
    static {
        if(Files.isRegularFile(FILE)) {
            try(var in=Files.newBufferedReader(FILE)) {
                var settings=new Properties();
                settings.load(in);
                set(Integer.parseInt(settings.getProperty("brightness","100")),
                        !"false".equalsIgnoreCase(settings.getProperty("heading")));
            } catch(IOException | IllegalArgumentException ex) {
                System.err.println("J35A cabin settings: "+ex);
            }
        }
    }
    private final J35AEntity plane;
    private Button down,up;
    CabinScreen(J35AEntity aircraft) { super(Component.translatable("cabin.j35a.title")); plane=aircraft; }
    public static float gain() { return brightness*.01f; }
    public static boolean heading() { return heading; }
    static void set(int value,boolean strip) {
        brightness=Math.clamp(Math.round(value/5f),13,24)*5;
        heading=strip;
    }
    private void change(int value,boolean strip) {
        set(value,strip);
        limits();
        try {
            Files.writeString(FILE,"brightness="+brightness+"\nheading="+heading+"\n");
        } catch(IOException ex) { System.err.println("J35A cabin settings: "+ex); }
    }
    private void limits() { down.active=brightness>65; up.active=brightness<120; }
    private static Component stripTitle() {
        return Component.translatable("cabin.j35a.heading",heading?CommonComponents.OPTION_ON:CommonComponents.OPTION_OFF);
    }
    @Override protected void init() {
        int x=width/2-115,y=height/2-54;
        down=addRenderableWidget(Button.builder(Component.literal("- 5%"),b->change(brightness-5,heading)).bounds(x,y,56,20).build());
        up=addRenderableWidget(Button.builder(Component.literal("+ 5%"),b->change(brightness+5,heading)).bounds(x+174,y,56,20).build());
        limits();
        addRenderableWidget(Button.builder(stripTitle(),b->{
            change(brightness,!heading);
            b.setMessage(stripTitle());
        }).bounds(x,y+25,230,20).build());
        addRenderableWidget(Button.builder(Component.translatable("cabin.j35a.exit"),b->{
            if(minecraft.player!=null && plane.getFirstPassenger()==minecraft.player
                    && ClientPlayNetworking.canSend(ToggleStateC2SPacket.TYPE))
                ClientPlayNetworking.send(new ToggleStateC2SPacket(plane.getId(),J35ANetworking.CINEMATIC_EXIT));
            onClose();
        }).bounds(x,y+50,230,20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE,b->onClose()).bounds(x,y+102,230,20).build());
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void render(GuiGraphics gui,int mx,int my,float partial) {
        super.render(gui,mx,my,partial);
        gui.drawCenteredString(font,title,width/2,height/2-76,0xffb9e8df);
        gui.drawCenteredString(font,Component.translatable("cabin.j35a.bright",brightness),width/2,height/2-48,0xffffffff);
        gui.drawCenteredString(font,Component.translatable("cabin.j35a.tip"),width/2,height/2+25,0xffd0d5d8);
    }
}
