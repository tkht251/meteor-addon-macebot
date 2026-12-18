package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;

public class Velocity extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> horizontal = sgGeneral.add(new IntSetting.Builder()
        .name("horizontal").description("Persen knockback horizontal (0 = none).")
        .defaultValue(0).min(0).max(100).sliderMax(100).build());

    private final Setting<Integer> vertical = sgGeneral.add(new IntSetting.Builder()
        .name("vertical").description("Persen knockback vertical (0 = none).")
        .defaultValue(0).min(0).max(100).sliderMax(100).build());

    public Velocity() {
        super(Categories.Movement, "velocity", "Kurangi/ilangkan knockback.");
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (mc.player == null) return;
        if (!(event.packet instanceof EntityVelocityUpdateS2CPacket packet)) return;
        if (packet.getId() != mc.player.getId()) return;

        if (horizontal.get() == 0 && vertical.get() == 0) {
            event.cancel();
            return;
        }

        event.cancel();
        double hMult = horizontal.get() / 100.0;
        double vMult = vertical.get() / 100.0;
        mc.player.setVelocity(
            packet.getVelocityX() * hMult,
            packet.getVelocityY() * vMult,
            packet.getVelocityZ() * hMult
        );
    }
}
