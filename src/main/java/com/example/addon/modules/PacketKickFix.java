package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.Packet;

import java.util.ArrayDeque;
import java.util.Deque;

public class PacketKickFix extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> maxPackets = sgGeneral.add(new IntSetting.Builder()
        .name("max-packets").description("Max packet per detik sebelum di-throttle.")
        .defaultValue(20).min(1).max(100).build());

    private final Setting<Boolean> cancelOverflow = sgGeneral.add(new BoolSetting.Builder()
        .name("cancel-overflow").description("Cancel packet yang melebihi limit.")
        .defaultValue(true).build());

    public PacketKickFix() {
        super(Categories.Misc, "packet-kick-fix", "Mencegah kick karena packet overflow.");
    }

    private final Deque<Long> packetTimes = new ArrayDeque<>();

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null) return;

        long now = System.currentTimeMillis();
        packetTimes.addLast(now);

        while (!packetTimes.isEmpty() && now - packetTimes.peekFirst() > 1000) {
            packetTimes.removeFirst();
        }

        if (packetTimes.size() > maxPackets.get()) {
            if (cancelOverflow.get()) {
                event.cancel();
            }
        }
    }
}
