package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;

public class AutoTotem extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay cek (tick).").defaultValue(1).min(0).max(20).build());

    public AutoTotem() {
        super(Categories.Combat, "auto-totem", "Auto pasang totem di offhand.");
    }

    private int tick = 0;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;

        tick++;
        if (tick < delay.get()) return;
        tick = 0;

        if (mc.player.getOffHandStack().getItem() == Items.TOTEM_OF_UNDYING) return;

        int totemSlot = InvUtils.find(Items.TOTEM_OF_UNDYING).slot();
        if (totemSlot == -1) return;

        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, totemSlot, 40,
            SlotActionType.SWAP, mc.player);
    }
}
