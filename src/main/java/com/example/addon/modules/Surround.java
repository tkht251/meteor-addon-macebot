package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class Surround extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate").description("Auto rotate.").defaultValue(true).build());

    private final Setting<Boolean> center = sgGeneral.add(new BoolSetting.Builder()
        .name("center").description("Auto center player.").defaultValue(true).build());

    public Surround() {
        super(Categories.Combat, "surround", "Auto pasang obsidian keliling player.");
    }

    private static final BlockPos[] OFFSETS = {
        new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0),
        new BlockPos(0, 0, 1), new BlockPos(0, 0, -1)
    };

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        int obsidianSlot = InvUtils.findInHotbar(Items.OBSIDIAN).slot();
        if (obsidianSlot == -1) return;

        BlockPos playerPos = mc.player.getBlockPos();

        for (BlockPos offset : OFFSETS) {
            BlockPos pos = playerPos.add(offset);
            if (mc.world.getBlockState(pos).isAir()) {
                int prevSlot = mc.player.getInventory().selectedSlot;
                mc.player.getInventory().selectedSlot = obsidianSlot;
                if (rotate.get()) Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos));
                mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                    new net.minecraft.util.hit.BlockHitResult(
                        new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                        Direction.UP, pos, false));
                mc.player.getInventory().selectedSlot = prevSlot;
            }
        }
    }
}
