package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public class SmpModule extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgFarm = settings.createGroup("Auto Farm");
    private final SettingGroup sgNet = settings.createGroup("Network");

    private final Setting<Boolean> antiAfk = sg.add(new BoolSetting.Builder().name("anti-afk").defaultValue(true).build());
    private final Setting<Boolean> autoEat = sg.add(new BoolSetting.Builder().name("auto-eat").defaultValue(true).build());
    private final Setting<Integer> afkInterval = sg.add(new IntSetting.Builder()
        .name("afk-interval").defaultValue(100).min(20).sliderMax(600).build());

    private final Setting<Boolean> autoFarm = sgFarm.add(new BoolSetting.Builder()
        .name("auto-farm").description("Tu gat va trong lai cay da chin trong tam.").defaultValue(false).build());
    private final Setting<Double> farmRange = sgFarm.add(new DoubleSetting.Builder()
        .name("farm-range").defaultValue(4).min(2).sliderMax(5).build());

    private final Setting<Boolean> autoReconnect = sgNet.add(new BoolSetting.Builder()
        .name("auto-reconnect").description("Tu ket noi lai man hinh multiplayer khi roi mang.").defaultValue(false).build());
    private final Setting<Integer> reconnectDelay = sgNet.add(new IntSetting.Builder()
        .name("reconnect-delay").description("So tick cho truoc khi ket noi lai.")
        .defaultValue(60).min(20).sliderMax(400).build());

    private int timer, prevSlot = -1, eatTimer, farmCooldown, disconnectTimer;
    private boolean eating, wasInGame;

    public SmpModule() {
        super(AddonTemplate.TOOLS_CATEGORY, "smp-module",
            "Tien ich survival: anti-afk, auto-eat, auto-farm, auto-reconnect. Chi dung thao tac that.");
    }

    @Override
    public void onDeactivate() {
        mc.options.useKey.setPressed(false);
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1; eating = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        boolean inGame = mc.player != null && mc.world != null;

        // --- auto reconnect: phat hien vua roi tran dau ---
        if (autoReconnect.get()) {
            if (wasInGame && !inGame) disconnectTimer = reconnectDelay.get();
            if (!inGame && disconnectTimer > 0) {
                if (--disconnectTimer == 0) tryReconnect();
            }
        }
        wasInGame = inGame;

        if (!inGame) return;
        ClientPlayerEntity p = mc.player;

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

        if (autoFarm.get() && mc.currentScreen == null) farm(p);

        if (antiAfk.get() && ++timer >= afkInterval.get()) {
            timer = 0;
            if (p.isOnGround()) p.jump();
        }
    }

    // Chi mo lai man hinh multiplayer de nguoi dung tu bam Join Server,
    // khong tu dang nhap lai server nao, de dung thao tac that.
    private void tryReconnect() {
        MinecraftClient.getInstance().execute(() -> {
            if (mc.currentScreen == null && mc.world == null) {
                mc.setScreen(new net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen(
                    new net.minecraft.client.gui.screen.TitleScreen()));
            }
        });
    }

    private void farm(ClientPlayerEntity p) {
        if (farmCooldown > 0) { farmCooldown--; return; }

        BlockPos center = p.getBlockPos();
        int r = (int) Math.ceil(farmRange.get());
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = center.add(dx, dy, dz);
                    if (p.getEyePos().distanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos)) > farmRange.get() + 1) continue;
                    var state = mc.world.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.isMature(state)) {
                        breakAndReplant(p, pos);
                        return;
                    }
                }
            }
        }
    }

    private void breakAndReplant(ClientPlayerEntity p, BlockPos pos) {
        Vec3d facePos = Vec3d.ofCenter(pos);
        Vec3d d = facePos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f));
        p.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));

        mc.interactionManager.attackBlock(pos, Direction.UP);
        mc.interactionManager.updateBlockBreakingProgress(pos, Direction.UP);
        farmCooldown = 4;

        // sau khi gat xong, thu trong lai hat giong o cung vi tri
        int seedSlot = findSeed(p);
        if (seedSlot != -1) {
            BlockPos below = pos.down();
            if (mc.world.getBlockState(below).isOf(Blocks.FARMLAND)) {
                p.getInventory().setSelectedSlot(seedSlot);
                mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
                    new BlockHitResult(facePos, Direction.UP, below, false));
            }
        }
    }

    private int findSeed(ClientPlayerEntity p) {
        Item[] seeds = {Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BEETROOT_SEEDS};
        for (int i = 0; i < 9; i++) {
            var s = p.getInventory().getStack(i);
            for (Item sd : seeds) if (s.isOf(sd)) return i;
        }
        return -1;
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
