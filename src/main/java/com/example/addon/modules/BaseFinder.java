package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class BaseFinder extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Integer> scanRadius = sg.add(new IntSetting.Builder()
        .name("scan-radius").defaultValue(8).min(1).sliderMax(32).build());
    private final Setting<Boolean> logChests = sg.add(new BoolSetting.Builder().name("log-chests").defaultValue(true).build());
    private final Setting<Boolean> logBeds = sg.add(new BoolSetting.Builder().name("log-beds").defaultValue(true).build());
    private final Setting<Boolean> logSpawners = sg.add(new BoolSetting.Builder().name("log-spawners").defaultValue(true).build());

    private final List<String> found = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private int col, totalCols;
    private ChunkPos origin;

    public BaseFinder() {
        super(AddonTemplate.TOOLS_CATEGORY, "base-finder", "Quet khu vuc xung quanh de tim chest, bed, spawner (chi chunk da tai).");
    }

    @Override
    public void onActivate() {
        found.clear(); seen.clear(); col = 0;
        if (mc.player == null) { toggle(); return; }
        origin = mc.player.getChunkPos();
        int r = scanRadius.get();
        totalCols = (r * 2 + 1) * (r * 2 + 1) * 256;
        info("BaseFinder bat dau quet...");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.world == null || mc.player == null) return;
        int r = scanRadius.get();
        int perTick = 4;
        for (int i = 0; i < perTick && col < totalCols; i++, col++) {
            int chunkArea = (r * 2 + 1) * (r * 2 + 1);
            int localCol = col % 256;
            int chunkIndex = col / 256;
            if (chunkIndex >= chunkArea) break;

            int cx = chunkIndex % (r * 2 + 1) - r;
            int cz = chunkIndex / (r * 2 + 1) - r;
            ChunkPos chunk = new ChunkPos(origin.x + cx, origin.z + cz);
            if (!mc.world.isChunkLoaded(chunk.x, chunk.z)) continue;

            int bx = localCol % 16, bz = localCol / 16;
            int topY = mc.world.getBottomY() + mc.world.getHeight();
            for (int y = mc.world.getBottomY(); y < topY; y++) {
                BlockPos pos = new BlockPos(chunk.getStartX() + bx, y, chunk.getStartZ() + bz);
                var state = mc.world.getBlockState(pos);
                if (logChests.get() && state.isOf(Blocks.CHEST)) addFound("Chest", pos);
                if (logBeds.get() && state.getBlock().getTranslationKey().contains("bed")) addFound("Bed", pos);
                if (logSpawners.get() && state.isOf(Blocks.SPAWNER)) addFound("Spawner", pos);
            }
        }

        if (col >= totalCols) {
            info("Quet xong. Tim thay " + found.size() + " muc.");
            for (String s : found) info(s);
            toggle();
        }
    }

    private void addFound(String type, BlockPos pos) {
        String key = type + pos;
        if (seen.add(key)) {
            String entry = type + " tai " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
            found.add(entry);
            info("TIM THAY: " + entry);
        }
    }
}
