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
        if (nearest.isEmpty()) { source.sendFailure(Component.literal("32 格内没有可登机的歼-35A。")); return 0; }
        return player.startRiding(nearest.get(), true) ? 1 : 0;
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("歼-35A　W/S 油门，")
                .append(Component.keybind("key.j35a.nose_up")).append(" 抬头，")
                .append(Component.keybind("key.j35a.nose_down")).append(" 低头，")
                .append("←→ 滚转，A/D 方向舵，空格加力，G 起落架，C 舱盖，V 拉烟，H 视角，R 镜头回正，-/= 镜头远近，B 灯光，I 座舱菜单，N 按键提示，P 定点暂停，Shift 下机。"), false);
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
