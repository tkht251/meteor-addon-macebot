package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;

public class DupeHelper extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay antar dupe (tick).")
        .defaultValue(5).min(1).max(50).build());

    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-disable").description("Auto off setelah dupe.")
        .defaultValue(true).build());

    public DupeHelper() {
        super(Categories.Misc, "dupe-helper", "Helper untuk dupe item via book/chest exploit.");
    }

    private int tick = 0;
    private int stage = 0;

    @Override
    public void onActivate() {
        tick = 0;
        stage = 0;
        info("DupeHelper aktif. Pastikan ada book & chest.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;

        tick++;
        if (tick < delay.get()) return;
        tick = 0;

        // Cek book di inventory
        int bookSlot = InvUtils.find(Items.WRITABLE_BOOK).slot();
        if (bookSlot == -1) {
            info("Tidak ada writable book di inventory!");
            if (autoDisable.get()) toggle();
            return;
        }

        // Simulasi click sequence untuk book dupe
        // Stage 0: buka book
        // Stage 1: sign book
        // Stage 2: quick move
        switch (stage) {
            case 0 -> {
                mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId,
                    bookSlot, 0, SlotActionType.PICKUP, mc.player);
                stage = 1;
            }
            case 1 -> {
                mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId,
                    bookSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
                stage = 2;
            }
            case 2 -> {
                mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId,
                    bookSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
                stage = 0;
                info("Dupe cycle selesai.");
                if (autoDisable.get()) toggle();
            }
        }
    }
}
