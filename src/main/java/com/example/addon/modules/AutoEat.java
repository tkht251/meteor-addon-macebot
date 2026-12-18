package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;

public class AutoEat extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> hungerThreshold = sgGeneral.add(new IntSetting.Builder()
        .name("hunger-threshold").description("Makan kalau hunger di bawah ini.")
        .defaultValue(16).min(0).max(20).build());

    public AutoEat() {
        super(Categories.Misc, "auto-eat", "Auto makan kalau lapar.");
    }

    private boolean eating = false;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;

        if (eating) {
            if (mc.player.getHungerManager().getFoodLevel() >= 20 || !mc.player.isUsingItem()) {
                mc.options.useKey.setPressed(false);
                eating = false;
            }
            return;
        }

        if (mc.player.getHungerManager().getFoodLevel() <= hungerThreshold.get()) {
            int foodSlot = InvUtils.findInHotbar(item ->
                item.isFood() && item != Items.CHORUS_FRUIT).slot();
            if (foodSlot == -1) return;

            int prevSlot = mc.player.getInventory().selectedSlot;
            mc.player.getInventory().selectedSlot = foodSlot;
            mc.options.useKey.setPressed(true);
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.getInventory().selectedSlot = prevSlot;
            eating = true;
        }
    }
}
