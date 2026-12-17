package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class PlayerRadar extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Integer> radius = sg.add(new IntSetting.Builder()
        .name("radius").description("Ban kinh tim nguoi choi (chi thay duoc nguoi server da gui cho client).")
        .defaultValue(256).min(16).sliderMax(1000).build());
    private final Setting<Boolean> showHealth = sg.add(new BoolSetting.Builder()
        .name("show-health").description("Hien mau.").defaultValue(true).build());
    private final Setting<Boolean> showDistance = sg.add(new BoolSetting.Builder()
        .name("show-distance").description("Hien khoang cach.").defaultValue(true).build());
    private final Setting<Boolean> logToChat = sg.add(new BoolSetting.Builder()
        .name("log-to-chat").description("In danh sach len chat.").defaultValue(true).build());
    private final Setting<Integer> logInterval = sg.add(new IntSetting.Builder()
        .name("log-interval").description("In moi bao nhieu tick (20 tick = 1 giay).")
        .defaultValue(100).min(20).sliderMax(600).build());

    private final List<PlayerEntity> tracked = new ArrayList<>();
    private int timer;

    public PlayerRadar() {
        super(Categories.Combat, "player-radar", "Liet ke nguoi choi dang gan ban kem toa do.");
    }

    @Override
    public void onActivate() { tracked.clear(); timer = 0; }

    @Override
    public void onDeactivate() { tracked.clear(); }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.world == null || mc.player == null) return;

        tracked.clear();
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            if (mc.player.distanceTo(p) <= radius.get()) tracked.add(p);
        }
        tracked.sort(Comparator.comparingDouble(mc.player::distanceTo));

        if (logToChat.get() && ++timer >= logInterval.get()) {
            timer = 0;
            logPlayers();
        }
    }

    private void logPlayers() {
        if (tracked.isEmpty()) { info("Khong co nguoi choi nao trong ban kinh " + radius.get() + " block."); return; }

        info("=== Player Radar (" + tracked.size() + ") ===");
        for (PlayerEntity p : tracked) {
            BlockPos pos = p.getBlockPos();
            StringBuilder sb = new StringBuilder(p.getName().getString());
            sb.append(" | X:").append(pos.getX()).append(" Y:").append(pos.getY()).append(" Z:").append(pos.getZ());
            if (showDistance.get()) sb.append(" | ").append(String.format("%.1f", mc.player.distanceTo(p))).append("m");
            if (showHealth.get()) sb.append(" | HP:").append(String.format("%.1f", p.getHealth() + p.getAbsorptionAmount()));
            info(sb.toString());
        }
    }

    @Override
    public String getInfoString() {
        return tracked.size() + " players";
    }
}
