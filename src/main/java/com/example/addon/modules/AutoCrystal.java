package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

import java.util.Comparator;

public class AutoCrystal extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range").description("Jarak place crystal.").defaultValue(4.5).min(1).max(8).build());

    private final Setting<Double> breakRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("break-range").description("Jarak break crystal.").defaultValue(5.5).min(1).max(8).build());

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay antar aksi (tick).").defaultValue(2).min(0).max(20).build());

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate").description("Auto rotate.").defaultValue(true).build());

    public AutoCrystal() {
        super(Categories.Combat, "auto-crystal", "Auto place & break end crystal.");
    }

    private int tick = 0;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        tick++;
        if (tick < delay.get()) return;
        tick = 0;

        // Break crystal dekat target
        PlayerEntity target = mc.world.getPlayers().stream()
            .filter(p -> p != mc.player)
            .filter(p -> p.distanceTo(mc.player) <= breakRange.get())
            .min(Comparator.comparingDouble(p -> p.distanceTo(mc.player)))
            .orElse(null);

        if (target == null) return;

        for (EndCrystalEntity crystal : mc.world.getEntitiesByClass(EndCrystalEntity.class,
                target.getBoundingBox().expand(breakRange.get()), e -> true)) {
            if (crystal.distanceTo(target) <= 6) {
                if (rotate.get()) Rotations.rotate(Rotations.getYaw(crystal), Rotations.getPitch(crystal));
                mc.interactionManager.attackEntity(mc.player, crystal);
                mc.player.swingHand(Hand.MAIN_HAND);
                return;
            }
        }

        // Place crystal dekat target
        int crystalSlot = InvUtils.findInHotbar(Items.END_CRYSTAL).slot();
        if (crystalSlot == -1) return;

        BlockPos targetPos = target.getBlockPos();
        for (BlockPos pos : BlockPos.iterateOutwards(targetPos, 2, 2, 2)) {
            if (mc.world.getBlockState(pos).getBlock() != Blocks.OBSIDIAN
                && mc.world.getBlockState(pos).getBlock() != Blocks.BEDROCK) continue;
            if (!mc.world.getBlockState(pos.up()).isAir()) continue;
            if (mc.player.distanceTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5) > range.get()) continue;

            int prevSlot = mc.player.getInventory().selectedSlot;
            mc.player.getInventory().selectedSlot = crystalSlot;
            if (rotate.get()) Rotations.rotate(Rotations.getYaw(pos.up()), Rotations.getPitch(pos.up()));
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                new net.minecraft.util.hit.BlockHitResult(
                    new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5),
                    net.minecraft.util.math.Direction.UP, pos.up(), false));
            mc.player.getInventory().selectedSlot = prevSlot;
            return;
        }
    }
}
