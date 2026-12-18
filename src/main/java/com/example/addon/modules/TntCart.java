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

public class TntCart extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay antar place (tick).")
        .defaultValue(10).min(1).max(100).build());

    private final Setting<Boolean> autoIgnite = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-ignite").description("Auto nyalain TNT.")
        .defaultValue(true).build());

    public TntCart() {
        super(Categories.Misc, "tnt-cart", "Auto place TNT minecart untuk griefing.");
    }

    private int tick = 0;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        tick++;
        if (tick < delay.get()) return;
        tick = 0;

        int tntSlot = InvUtils.findInHotbar(Items.TNT_MINECART).slot();
        if (tntSlot == -1) {
            info("Tidak ada TNT minecart di hotbar!");
            toggle();
            return;
        }

        BlockPos pos = mc.player.getBlockPos().down();
        if (mc.world.getBlockState(pos).getBlock() != Blocks.RAIL
            && mc.world.getBlockState(pos).getBlock() != Blocks.POWERED_RAIL
            && mc.world.getBlockState(pos).getBlock() != Blocks.DETECTOR_RAIL
            && mc.world.getBlockState(pos).getBlock() != Blocks.ACTIVATOR_RAIL) {
            info("Tidak ada rail di bawah player!");
            return;
        }

        int prevSlot = mc.player.getInventory().selectedSlot;
        mc.player.getInventory().selectedSlot = tntSlot;
        Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos));
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
            new net.minecraft.util.hit.BlockHitResult(
                new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                Direction.UP, pos, false));
        mc.player.getInventory().selectedSlot = prevSlot;

        if (autoIgnite.get()) {
            // Ignite TNT minecart
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                new net.minecraft.util.hit.BlockHitResult(
                    new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                    Direction.UP, pos, false));
        }
    }
}
