package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;

public class SmpModule extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Boolean> antiAfk = sg.add(new BoolSetting.Builder().name("anti-afk").defaultValue(true).build());
    private final Setting<Boolean> autoEat = sg.add(new BoolSetting.Builder().name("auto-eat").defaultValue(true).build());
    private final Setting<Integer> afkInterval = sg.add(new IntSetting.Builder()
        .name("afk-interval").defaultValue(100).min(20).sliderMax(600).build());

    private int timer, prevSlot = -1, eatTimer;
    private boolean eating;

    public SmpModule() {
        super(AddonTemplate.TOOLS_CATEGORY, "smp-module", "Tien ich survival: anti-afk va auto-eat, chi dung thao tac that.");
    }

    @Override
    public void onDeactivate() {
        mc.options.useKey.setPressed(false);
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1; eating = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) return;

        if (eating) {
            eatTimer++;
            mc.options.useKey.setPressed(true);
            if (eatTimer > 32) {
                mc.options.useKey.setPressed(false);
                if (prevSlot != -1) p.getInventory().setSelectedSlot(prevSlot);
                prevSlot = -1; eating = false;
            }
            return;
        }

        if (autoEat.get() && p.getHungerManager().getFoodLevel() < 18 && mc.currentScreen == null) {
            int slot = findFood(p);
            if (slot != -1) {
                prevSlot = p.getInventory().getSelectedSlot();
                p.getInventory().setSelectedSlot(slot);
                eating = true; eatTimer = 0;
                return;
            }
        }

        if (antiAfk.get() && ++timer >= afkInterval.get()) {
            timer = 0;
            if (p.isOnGround()) p.jump();
        }
    }

    private int findFood(ClientPlayerEntity p) {
        Item[] foods = {Items.COOKED_BEEF, Items.GOLDEN_CARROT, Items.BREAD, Items.COOKED_PORKCHOP};
        for (int i = 0; i < 9; i++) {
            var s = p.getInventory().getStack(i);
            for (Item f : foods) if (s.isOf(f)) return i;
        }
        return -1;
    }
}
