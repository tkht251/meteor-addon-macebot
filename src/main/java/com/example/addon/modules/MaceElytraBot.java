package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.Set;

public class MaceElytraBot extends Module {
    private enum State { GLIDE, SWAP, SMASH, RISE }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> diveHeight = sg.add(new DoubleSetting.Builder()
        .name("dive-height").description("Do cao can dat truoc khi lao xuong.")
        .defaultValue(25).min(10).sliderMax(60).build());
    private final Setting<Double> swapHeight = sg.add(new DoubleSetting.Builder()
        .name("swap-height").description("Cach muc tieu bao nhieu block thi doi giap.")
        .defaultValue(9).min(4).sliderMax(20).build());
    private final Setting<Double> swapRange = sg.add(new DoubleSetting.Builder()
        .name("swap-range").description("Khoang cach ngang toi da khi doi giap.")
        .defaultValue(7).min(3).sliderMax(15).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(64).min(16).sliderMax(128).build());
    private final Setting<Double> predictTicks = sg.add(new DoubleSetting.Builder()
        .name("predict-ticks").description("Du doan vi tri muc tieu.")
        .defaultValue(3).min(0).sliderMax(8).build());
    private final Setting<Boolean> useFirework = sg.add(new BoolSetting.Builder()
        .name("use-firework").description("Dung firework de cat canh.")
        .defaultValue(true).build());
    private final Setting<Boolean> pingComp = sg.add(new BoolSetting.Builder()
        .name("ping-compensation").description("Bu ping.")
        .defaultValue(true).build());

    private State state;
    private Entity target;
    private Vec3d prevPos, curPos;
    private int prevSlot = -1, cooldown;

    public MaceElytraBot() {
        super(Categories.Combat, "mace-elytra-bot",
            "Elytra dive, doi giap, mace smash, wind burst, lap lai den khi muc tieu chet.");
    }

    @Override
    public void onActivate() {
        state = State.GLIDE; cooldown = 0; target = null;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curPos = prevPos = posOf(target);
    }

    @Override
    public void onDeactivate() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (target == null || !target.isAlive() || target.isRemoved()) {
            info("Muc tieu da chet / mat.");
            toggle();
            return;
        }
        prevPos = curPos; curPos = posOf(target);
        if (cooldown > 0) { cooldown--; return; }

        switch (state) {
            case GLIDE -> glide(p);
            case SWAP -> swapToArmor(p);
            case SMASH -> smash(p);
            case RISE -> rise(p);
        }
    }

    private void glide(ClientPlayerEntity p) {
        if (!p.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) {
            int e = hotbarOf(p, Items.ELYTRA);
            if (e == -1) return;
            equipChest(e);
            cooldown = ticks(2);
            return;
        }
        if (p.isOnGround()) { p.jump(); cooldown = 3; return; }
        if (!p.isGliding()) {
            p.networkHandler.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            firework(p);
            return;
        }

        double alt = p.getY() - target.getY();
        double h = horizontal(p, target);

        if (alt < diveHeight.get() && h > swapRange.get()) {
            aimAt(p, posOf(target).add(0, diveHeight.get() + 10, 0));
            if (p.getVelocity().length() < 1.0) firework(p);
        } else {
            aimAt(p, predict());
        }
        if (alt <= swapHeight.get() && alt > 2 && h <= swapRange.get()) state = State.SWAP;
    }

    private void swapToArmor(ClientPlayerEntity p) {
        int chest = hotbarChestplate(p), mace = hotbarOf(p, Items.MACE);
        if (chest == -1 || mace == -1) { error("Thieu giap nguc hoac mace trong hotbar."); toggle(); return; }
        equipChest(chest);
        selectSlot(p, mace);
        state = State.SMASH;
        cooldown = ticks(1);
    }

    private void smash(ClientPlayerEntity p) {
        aimAt(p, predict());
        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.95f;
        if (ready && p.distanceTo(target) <= 3.0 && p.fallDistance > 1.5f) {
                        mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            state = State.RISE;
            cooldown = ticks(2);
        } else if (p.isOnGround()) {
            state = State.GLIDE;
        }
    }

    private void rise(ClientPlayerEntity p) {
        if (p.getVelocity().y > 0.1 && !p.isOnGround()) return;
        int e = hotbarOf(p, Items.ELYTRA);
        if (e != -1) equipChest(e);
        state = State.GLIDE;
        cooldown = ticks(2);
    }

    private int ping() {
        if (!pingComp.get() || mc.getNetworkHandler() == null) return 0;
        PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        return e != null ? e.getLatency() : 0;
    }

    private int ticks(int base) { return base + ping() / 50; }

    private Vec3d predict() {
        Vec3d vel = curPos.subtract(prevPos);
        return target.getEyePos().add(vel.multiply(predictTicks.get() + ping() / 50.0));
    }

    private void equipChest(int hotbarSlot) {
        mc.interactionManager.clickSlot(0, 6, hotbarSlot, SlotActionType.SWAP, mc.player);
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private int hotbarChestplate(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (Registries.ITEM.getId(s.getItem()).getPath().endsWith("_chestplate")) return i;
        }
        return -1;
    }

    private void firework(ClientPlayerEntity p) {
        if (!useFirework.get()) return;
        int f = hotbarOf(p, Items.FIREWORK_ROCKET);
        if (f == -1) return;
        selectSlot(p, f);
        mc.interactionManager.interactItem(p, Hand.MAIN_HAND);
    }

    private void selectSlot(ClientPlayerEntity p, int slot) {
        if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);
    }

    private Entity findTarget() {
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            double d = mc.player.distanceTo(e);
            if (d < targetRange.get() && d < bestDist) { best = e; bestDist = d; }
        }
        return best;
    }

    private Vec3d posOf(Entity e) {
        return new Vec3d(e.getX(), e.getY(), e.getZ());
    }

    private double horizontal(Entity a, Entity b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void aimAt(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        p.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));
    }
}
