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
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Set;

public class MaceElytraBot extends Module {
    private enum State { CLIMB, DIVE, SWAP, SMASH, RISE }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> diveHeight = sg.add(new DoubleSetting.Builder()
        .name("dive-height").description("Cao hon muc tieu bao nhieu block thi bat dau lao xuong.")
        .defaultValue(30).min(15).sliderMax(80).build());
    private final Setting<Double> climbPitch = sg.add(new DoubleSetting.Builder()
        .name("climb-pitch").description("Goc nguoc len troi khi leo cao.")
        .defaultValue(65).min(20).sliderMax(85).build());
    private final Setting<Integer> diveFireworks = sg.add(new IntSetting.Builder()
        .name("dive-fireworks").description("So lan ban phao hoa khi lao xuong.")
        .defaultValue(1).min(0).sliderMax(4).build());
    private final Setting<Double> swapLead = sg.add(new DoubleSetting.Builder()
        .name("swap-lead").description("Doi giap khi con bao nhieu tick nua toi muc tieu.")
        .defaultValue(6).min(2).sliderMax(15).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").description("Khoang cach danh (tinh toi hitbox).")
        .defaultValue(3).min(2).sliderMax(6).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(64).min(16).sliderMax(128).build());
    private final Setting<Double> predictTicks = sg.add(new DoubleSetting.Builder()
        .name("predict-ticks").description("So tick du doan them.")
        .defaultValue(1).min(0).sliderMax(8).build());
    private final Setting<Boolean> useFirework = sg.add(new BoolSetting.Builder()
        .name("use-firework").description("Dung firework (tay trai) de leo cao va lao xuong.")
        .defaultValue(true).build());
    private final Setting<Boolean> pingComp = sg.add(new BoolSetting.Builder()
        .name("ping-compensation").description("Bu ping.")
        .defaultValue(true).build());

    private State state;
    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, cooldown, fwCooldown, fwUsed;

    public MaceElytraBot() {
        super(Categories.Combat, "mace-elytra-bot",
            "Leo cao, lao xuong + phao hoa, doi giap, mace smash, wind burst, lap lai den khi muc tieu chet.");
    }

    @Override
    public void onActivate() {
        state = State.CLIMB; cooldown = 0; fwCooldown = 0; fwUsed = 0; target = null;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = centerOf(target);
        tVel = Vec3d.ZERO;
        int mace = hotbarOf(mc.player, Items.MACE);
        if (mace == -1) { error("Thieu mace trong hotbar."); toggle(); return; }
        selectSlot(mc.player, mace);
    }

    @Override
    public void onDeactivate() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (target == null || !target.isAlive() || target.isRemoved()) {
            info("Muc tieu da chet / mat.");
            toggle();
            return;
        }

        prevCenter = curCenter;
        curCenter = centerOf(target);
        Vec3d raw = curCenter.subtract(prevCenter);
        tVel = tVel.multiply(0.5).add(raw.multiply(0.5));
        if (target.isOnGround()) tVel = new Vec3d(tVel.x, 0, tVel.z);

        if (fwCooldown > 0) fwCooldown--;
        if (cooldown > 0) { cooldown--; return; }

        switch (state) {
            case CLIMB -> climb(p);
            case DIVE -> dive(p);
            case SWAP -> swapToArmor(p);
            case SMASH -> smash(p);
            case RISE -> rise(p);
        }
    }

    // 1) Leo cao: nguoc len troi + phao hoa
    private void climb(ClientPlayerEntity p) {
        if (!p.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) {
            int e = hotbarOf(p, Items.ELYTRA);
            if (e == -1) { error("Thieu elytra trong hotbar."); toggle(); return; }
            equipChest(e);
            cooldown = ticks(2);
            return;
        }
        if (p.isOnGround()) { p.jump(); cooldown = 3; return; }
        if (!p.isGliding()) {
            p.networkHandler.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            return;
        }

        if (p.getY() - target.getY() >= diveHeight.get()) {
            state = State.DIVE;
            fwUsed = 0;
            return;
        }

        p.setYaw(yawTo(p, curCenter));
        p.setPitch(-climbPitch.get().floatValue());
        if (p.getVelocity().length() < 1.2) firework(p);
    }

    // 2) Lao xuong: aim muc tieu + phao hoa
    private void dive(ClientPlayerEntity p) {
        if (p.isOnGround() || !p.isGliding()) { state = State.CLIMB; return; }

        aimAt(p, predict(p));
        double dist = distToBox(p);

        if (fwUsed < diveFireworks.get() && dist > 12 && firework(p)) fwUsed++;

        double speed = Math.max(p.getVelocity().length(), 0.3);
        double alt = p.getY() - target.getY();
        if (alt > 1.5 && dist / speed <= swapLead.get() + ping() / 50.0) {
            swapToArmor(p);
        } else if (alt < 2) {
            state = State.CLIMB;
        }
    }

    // 3) Doi giap nguc (mace da cam san o tay chinh)
    private void swapToArmor(ClientPlayerEntity p) {
        int chest = hotbarChestplate(p);
        if (chest == -1) { error("Thieu giap nguc trong hotbar."); toggle(); return; }
        equipChest(chest);
        state = State.SMASH;
        cooldown = ticks(1);
    }

    // 4) Danh bang mace
    private void smash(ClientPlayerEntity p) {
        aimAt(p, predict(p));
        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.9f;
        if (ready && distToBox(p) <= attackRange.get() && p.fallDistance > 1.5f) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            state = State.RISE;
            cooldown = ticks(2);
        } else if (p.isOnGround()) {
            state = State.CLIMB;
        }
    }

    // 5) Wind Burst hat len, toi dinh thi doi lai elytra va lao xuong luon
    private void rise(ClientPlayerEntity p) {
        if (p.getVelocity().y > 0.1 && !p.isOnGround()) return;
        int e = hotbarOf(p, Items.ELYTRA);
        if (e != -1) equipChest(e);
        fwUsed = 0;
        state = State.CLIMB;
        cooldown = ticks(2);
    }

    // ---------- du doan va khoang cach ----------
    private Vec3d predict(ClientPlayerEntity p) {
        Vec3d eye = p.getEyePos();
        double speed = Math.max(p.getVelocity().length(), 0.5);
        double lead = predictTicks.get() + ping() / 50.0;
        double t = curCenter.distanceTo(eye) / speed;
        Vec3d pred = curCenter;
        for (int i = 0; i < 3; i++) {
            t = Math.min(t, 40);
            pred = curCenter.add(tVel.multiply(t + lead));
            t = pred.distanceTo(eye) / speed;
        }
        return pred;
    }

    private double distToBox(ClientPlayerEntity p) {
        Box b = target.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
    }

    private Vec3d centerOf(Entity e) {
        return e.getBoundingBox().getCenter();
    }

    // ---------- tien ich ----------
    private int ping() {
        if (!pingComp.get() || mc.getNetworkHandler() == null) return 0;
        PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        return e != null ? e.getLatency() : 0;
    }

    private int ticks(int base) { return base + ping() / 50; }

    private void equipChest(int hotbarSlot) {
        mc.interactionManager.clickSlot(0, 6, hotbarSlot, SlotActionType.SWAP, mc.player);
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private int inventoryOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 36; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private int hotbarChestplate(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (Registries.ITEM.getId(s.getItem()).getPath().endsWith("_chestplate")) return i;
        }
        return -1;
    }

    // Phao hoa ban bang tay trai de khong phai doi o (mace giu nguyen cooldown)
    private boolean firework(ClientPlayerEntity p) {
        if (!useFirework.get() || fwCooldown > 0) return false;
        if (!p.getOffHandStack().isOf(Items.FIREWORK_ROCKET)) {
            int s = inventoryOf(p, Items.FIREWORK_ROCKET);
            if (s == -1) return false;
            int screenSlot = s < 9 ? 36 + s : s;
            mc.interactionManager.clickSlot(0, screenSlot, 40, SlotActionType.SWAP, p);
            fwCooldown = ticks(2);
            return false;
        }
        mc.interactionManager.interactItem(p, Hand.OFF_HAND);
        fwCooldown = 10;
        return true;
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

    private float yawTo(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        return (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
    }

    private void aimAt(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f));
        p.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));
    }
}
