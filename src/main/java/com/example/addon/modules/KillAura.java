package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;

import java.util.Comparator;

public class KillAura extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range").description("Jarak serang.").defaultValue(4.5).min(1).max(8).build());

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate").description("Auto rotate ke target.").defaultValue(true).build());

    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder()
        .name("players").description("Serang player.").defaultValue(true).build());

    private final Setting<Boolean> mobs = sgGeneral.add(new BoolSetting.Builder()
        .name("mobs").description("Serang mob.").defaultValue(false).build());

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay antar hit (tick).").defaultValue(10).min(0).max(20).build());

    public KillAura() {
        super(Categories.Combat, "kill-aura", "Auto attack entity terdekat.");
    }

    private int tick = 0;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        tick++;
        if (tick < delay.get()) return;
        tick = 0;

        Entity target = mc.world.getEntities().stream()
            .filter(e -> e instanceof LivingEntity)
            .filter(e -> e != mc.player)
            .filter(e -> !e.isRemoved())
            .filter(e -> e.distanceTo(mc.player) <= range.get())
            .filter(e -> {
                if (e instanceof PlayerEntity) return players.get();
                return mobs.get();
            })
            .min(Comparator.comparingDouble(e -> e.distanceTo(mc.player)))
            .orElse(null);

        if (target == null) return;

        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(target), Rotations.getPitch(target));
        }

        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
