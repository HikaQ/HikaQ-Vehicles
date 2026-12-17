package com.example.j35a.command;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.registry.ModEntities;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class J35Command {
    private J35Command() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("j35a")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("summon")
                                .executes(context -> summon(context.getSource())))
                        .then(Commands.literal("board")
                                .executes(context -> board(context.getSource())))
                        .then(Commands.literal("help")
                                .executes(context -> help(context.getSource())))
                        .then(Commands.literal("fly")
                                .executes(context -> setParked(context.getSource(), false)))
                        .then(Commands.literal("stop")
                                .executes(context -> setParked(context.getSource(), true)))));
    }

    private static int board(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) return 0;
        var planes = source.getLevel().getEntities(ModEntities.J35A,
                a -> a.distanceToSqr(player) < 32 * 32 && a.getPassengers().isEmpty());
        var nearest = planes.stream().min(java.util.Comparator.comparingDouble(a -> a.distanceToSqr(player)));
        if (nearest.isEmpty()) { source.sendFailure(Component.translatable("commands.j35a.no_aircraft")); return 0; }
        return player.startRiding(nearest.get(), true) ? 1 : 0;
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("commands.j35a.help.flight",
                Component.keybind("key.forward"), Component.keybind("key.back"),
                Component.keybind("key.j35a.nose_up"), Component.keybind("key.j35a.nose_down"),
                Component.keybind("key.j35a.roll_left"), Component.keybind("key.j35a.roll_right"),
                Component.keybind("key.left"), Component.keybind("key.right"),
                Component.keybind("key.jump"), Component.keybind("key.j35a.gear")), false);
        source.sendSuccess(() -> Component.translatable("commands.j35a.help.systems",
                Component.keybind("key.j35a.canopy"), Component.keybind("key.j35a.lights"),
                Component.keybind("key.j35a.bay"), Component.keybind("key.j35a.missile"),
                Component.keybind("key.j35a.smoke"), Component.keybind("key.j35a.effects"),
                Component.keybind("key.j35a.parked"), Component.keybind("key.sneak")), false);
        source.sendSuccess(() -> Component.translatable("commands.j35a.help.view",
                Component.keybind("key.j35a.chase_camera"), Component.keybind("key.j35a.center_camera"),
                Component.keybind("key.j35a.zoom_out"), Component.keybind("key.j35a.zoom_in"),
                Component.keybind("key.j35a.cabin"), Component.keybind("key.j35a.guide")), false);
        return 1;
    }

    private static int setParked(CommandSourceStack source, boolean parked) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !(player.getVehicle() instanceof J35AEntity aircraft)
                || aircraft.getFirstPassenger() != player || !aircraft.isAlive()) {
            source.sendFailure(Component.translatable("commands.j35a.not_riding"));
            return 0;
        }
        aircraft.setParked(parked);
        source.sendSuccess(() -> Component.translatable(parked ? "commands.j35a.stop.success"
                : "commands.j35a.fly.success"), true);
        return 1;
    }

    private static int summon(CommandSourceStack source) {
        J35AEntity entity = ModEntities.J35A.create(source.getLevel());
        if (entity == null) {
            source.sendFailure(Component.translatable("commands.j35a.summon.failed"));
            return 0;
        }
        Vec3 position = source.getPosition();
        entity.moveTo(position.x, position.y, position.z, source.getRotation().y, 0.0F);
        if (!source.getLevel().addFreshEntity(entity)) {
            source.sendFailure(Component.translatable("commands.j35a.summon.failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.j35a.summon.success"), true);
        return 1;
    }
}
