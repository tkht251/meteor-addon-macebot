package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

public class AutoFarm extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> radius = sgGeneral.add(new IntSetting.Builder()
        .name("radius").description("Radius farm.").defaultValue(4).min(1).max(10).build());

    private final Setting<Boolean> replant = sgGeneral.add(new BoolSetting.Builder()
        .name("replant").description("Replant setelah panen.").defaultValue(true).build());

    public AutoFarm() {
        super(Categories.Misc, "auto-farm", "Auto panen & tanam crop.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        BlockPos playerPos = mc.player.getBlockPos();
        int r = radius.get();

        for (BlockPos pos : BlockPos.iterateOutwards(playerPos, r, r, r)) {
            Block block = mc.world.getBlockState(pos).getBlock();
            if (block instanceof CropBlock crop) {
                if (crop.isMature(mc.world.getBlockState(pos))) {
                    Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos));
                    mc.interactionManager.attackBlock(pos, net.minecraft.util.math.Direction.UP);
                    mc.player.swingHand(Hand.MAIN_HAND);
                    if (replant.get()) {
                        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                            new net.minecraft.util.hit.BlockHitResult(
                                new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                                net.minecraft.util.math.Direction.UP, pos, false));
                    }
                    return;
                }
            }
        }
    }
}
