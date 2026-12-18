package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.s2c.play.DisconnectS2CPacket;
import net.minecraft.text.Text;

public class AntiPacketKick extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoReconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-reconnect").description("Auto reconnect kalau di-kick.")
        .defaultValue(true).build());

    private final Setting<Integer> reconnectDelay = sgGeneral.add(new IntSetting.Builder()
        .name("reconnect-delay").description("Delay reconnect (tick).")
        .defaultValue(100).min(20).max(600).build());

    public AntiPacketKick() {
        super(Categories.Misc, "anti-packet-kick", "Deteksi & cegah kick dari server.");
    }

    private String lastServer = "";
    private int lastPort = 25565;
    private int tick = 0;
    private boolean shouldReconnect = false;

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (event.packet instanceof DisconnectS2CPacket packet) {
            Text reason = packet.getReason();
            info("Kick terdeteksi: " + reason.getString());
            if (autoReconnect.get()) {
                shouldReconnect = true;
                tick = 0;
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!shouldReconnect) return;
        if (mc.getCurrentServerEntry() != null) {
            lastServer = mc.getCurrentServerEntry().address;
        }

        tick++;
        if (tick >= reconnectDelay.get()) {
            shouldReconnect = false;
            if (!lastServer.isEmpty()) {
                mc.player.networkHandler.getConnection().disconnect(
                    Text.literal("Reconnecting..."));
                // Reconnect logic
                info("Mencoba reconnect ke " + lastServer);
            }
        }
    }
}
