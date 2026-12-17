package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class MaceElytraBot extends Module {
    private enum State { OPEN, CLIMB, DIVE, SMASH, RISE }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgFilter = settings.createGroup("Filter");

    // ---- General ----
    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(64).min(16).sliderMax(128).build());
    private final Setting<Double> diveHeight = sg.add(new DoubleSetting.Builder()
        .name("dive-height").description("Cao hon muc tieu bao nhieu block thi bat dau lao xuong.")
        .defaultValue(30).min(15).sliderMax(80).build());
    private final Setting<Double> climbPitch = sg.add(new DoubleSetting.Builder()
        .name("climb-pitch").description("Goc nguoc len troi khi leo cao.")
        .defaultValue(60).min(20).sliderMax(85).build());
    private final Setting<Integer> diveFireworks = sg.add(new IntSetting.Builder()
        .name("dive-fireworks").description("So lan ban phao hoa khi lao xuong.")
        .defaultValue(1).min(0).sliderMax(4).build());
    private final Setting<Double> swapLead = sg.add(new DoubleSetting.Builder()
        .name("swap-lead").description("Doi giap khi con bao nhieu tick nua toi muc tieu.")
        .defaultValue(6).min(2).sliderMax(15).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").description("Khoang cach danh (tinh toi hitbox).")
        .defaultValue(3).min(2).sliderMax(6).build());
    private final Setting<Boolean> useFirework = sg.add(new BoolSetting.Builder()
        .name("use-firework").description("Dung firework (tay trai) de leo cao va lao xuong.")
        .defaultValue(true).build());
    private final Setting<Boolean> pingComp = sg.add(new BoolSetting.Builder()
        .name("ping-compensation").description("Bu ping.")
        .defaultValue(true).build());

    // ---- Aim ----
    private final Setting<Boolean> predict = sgAim.add(new BoolSetting.Builder()
        .name("predict").description("Du doan vi tri muc tieu theo huong di chuyen.")
        .defaultValue(true).build());
    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay camera toi da moi tick.")
        .defaultValue(35).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").description("Nho = xoay cham va muot, 1 = xoay het goc moi tick.")
        .defaultValue(0.5).min(0.1).max(1).sliderMax(1).build());

    // ---- Filter ----
    private final Setting<List<String>> blacklist = sgFilter.add(new StringListSetting.Builder()
        .name("blacklist").description("Ten nguoi choi se KHONG bi danh (khong phan biet hoa thuong).")
        .defaultValue(new ArrayList<>()).build());
    private final Setting<Boolean> ignoreInvisible = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-invisible").description("Bo qua nguoi choi dang invisible.")
        .defaultValue(true).build());
    private final Setting<Boolean> ignoreFriends = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-friends").description("Khong danh ban be trong Meteor.")
        .defaultValue(true).build());
    private final Setting<Boolean> ignoreCreative = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-creative").description("Bo qua nguoi choi creative va spectator.")
        .defaultValue(true).build());
    private final Setting<Boolean> ignoreBots = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-bots").description("Bo qua 'nguoi choi' khong co trong danh sach tab.")
        .defaultValue(true).build());
    private final Setting<Boolean> ignoreTeam = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-teammates").description("Khong danh dong doi cung team.")
        .defaultValue(true).build());

    private State state;
    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, cooldown, fwCooldown, fwUsed, stateTicks, warn;
    private boolean jumpPulse;

    public MaceElytraBot() {
        super(Categories.Combat, "mace-elytra-bot",
            "Leo cao, lao xuong + phao hoa, doi giap, mace smash, wind burst, lap lai den khi muc tieu chet. Chi dung thao tac nguoi choi.");
    }

    @Override
    public void onActivate() {
        state = State.OPEN; cooldown = 0; fwCooldown = 0; fwUsed = 0; stateTicks = 0; jumpPulse = false;
        target = null;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget(mc.player);
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = target.getBoundingBox().getCenter();
        tVel = Vec3d.ZERO;

        int mace = hotbarOf(mc.player, Items.MACE);
        if (mace == -1) { error("Thieu mace trong hotbar."); toggle(); return; }
        prevSlot = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(mace);
    }

    @Override
    public void onDeactivate() {
        mc.options.jumpKey.setPressed(false);
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null) return;

        // nha phim nhay sau mot tick
        if (jumpPulse) { mc.options.jumpKey.setPressed(false); jumpPulse = false; }
        if (mc.currentScreen != null) return;

        if (target == null || !target.isAlive() || target.isRemoved()) {
            info("Muc tieu da chet / mat.");
            toggle();
            return;
        }
        if (target instanceof PlayerEntity tp && !playerAllowed(p, tp)) {
            info("Muc tieu khong con hop le (invisible / blacklist). Dung.");
            toggle();
            return;
        }

        prevCenter = curCenter;
        curCenter = target.getBoundingBox().getCenter();
        tVel = tVel.multiply(0.5).add(curCenter.subtract(prevCenter).multiply(0.5));

        if (fwCooldown > 0) fwCooldown--;
        if (warn > 0) warn--;
        if (cooldown > 0) { cooldown--; return; }
        stateTicks++;

        switch (state) {
            case OPEN -> open(p);
            case CLIMB -> climb(p);
            case DIVE -> dive(p);
            case SMASH -> smash(p);
            case RISE -> rise(p);
        }
    }

    // ========== 1) Mo elytra: nhay, roi, nhan nhay lan nua giua khong ==========
    private void open(ClientPlayerEntity p) {
        if (!p.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) {
            int e = hotbarOf(p, Items.ELYTRA);
            if (e == -1) { fail("Thieu elytra trong hotbar."); return; }
            equipChest(e);
            cooldown = ticks(2);
            return;
        }
        if (p.isGliding()) { go(p.getY() - target.getY() >= diveHeight.get() ? State.DIVE : State.CLIMB); return; }

        if (p.isOnGround()) { pulseJump(); cooldown = 3; return; }
        if (p.getVelocity().y < -0.1 && stateTicks % 3 == 0) pulseJump();
        if (stateTicks > 80) go(State.OPEN);
    }

    // ========== 2) Leo cao: ngoc len troi + phao hoa ==========
    private void climb(ClientPlayerEntity p) {
        if (!p.isGliding()) { go(State.OPEN); return; }
        if (p.getY() - target.getY() >= diveHeight.get()) { go(State.DIVE); return; }

        float yaw = yawTo(p, curCenter);
        rotate(p, yaw, -climbPitch.get().floatValue());
        if (p.getVelocity().length() < 1.2) firework(p);
    }

    // ========== 3) Lao xuong: aim hitbox + phao hoa, den gan thi doi giap ==========
    private void dive(ClientPlayerEntity p) {
        if (p.isOnGround() || !p.isGliding()) { go(State.OPEN); return; }

        Vec3d aim = predictPoint(p);
        rotateToward(p, aim);

        double dist = distToBox(p);
        if (fwUsed < diveFireworks.get() && dist > 12 && firework(p)) fwUsed++;

        double speed = Math.max(p.getVelocity().length(), 0.3);
        double alt = p.getY() - target.getY();

        if (alt > 1.5 && dist / speed <= swapLead.get() + ping() / 50.0) {
            int chest = hotbarChestplate(p);
            if (chest == -1) { fail("Thieu giap nguc trong hotbar."); return; }
            equipChest(chest);
            go(State.SMASH);
            cooldown = ticks(1);
        } else if (alt < 2) {
            go(State.OPEN);
        }
    }

    // ========== 4) Danh bang mace ==========
    private void smash(ClientPlayerEntity p) {
        Vec3d aim = predictPoint(p);
        boolean facing = rotateToward(p, aim);

        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.9f;
        if (ready && facing && distToBox(p) <= attackRange.get() && p.fallDistance > 1.5f) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            go(State.RISE);
            cooldown = ticks(2);
        } else if (p.isOnGround() || stateTicks > 60) {
            go(State.OPEN);
        }
    }

    // ========== 5) Wind Burst hat len: doi lai elytra, ap dung luon ==========
    private void rise(ClientPlayerEntity p) {
        boolean apex = p.getVelocity().y <= 0.15 && !p.isOnGround();
        if (!apex && stateTicks < 40) return;
        int e = hotbarOf(p, Items.ELYTRA);
        if (e != -1) equipChest(e);
        go(State.OPEN);
        cooldown = ticks(2);
    }

    // ---------- aim ----------
    private Vec3d predictPoint(ClientPlayerEntity p) {
        Vec3d eye = p.getEyePos();
        Box b = target.getBoundingBox();
        Vec3d c = b.getCenter();
        Vec3d base = new Vec3d(
            MathHelper.clamp(eye.x, b.minX + 0.1, b.maxX - 0.1),
            MathHelper.clamp(eye.y, b.minY + 0.1, b.maxY - 0.1),
            MathHelper.clamp(eye.z, b.minZ + 0.1, b.maxZ - 0.1));
        if (base.distanceTo(eye) < 0.05) base = c;
        if (!predict.get()) return base;

        double speed = Math.max(p.getVelocity().length(), 0.5);
        double lead = ping() / 50.0;
        double t = base.distanceTo(eye) / speed;
        Vec3d pred = base;
        for (int i = 0; i < 3; i++) {
            t = Math.min(t, 40);
            pred = base.add(tVel.multiply(t + lead));
            t = pred.distanceTo(eye) / speed;
        }
        return pred;
    }

    // Xoay camera that, muot dan. Tra ve true neu da nhin gan dung huong.
    private boolean rotateToward(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(d.y, flat));
        return rotate(p, wantYaw, wantPitch);
    }

    private boolean rotate(ClientPlayerEntity p, float wantYaw, float wantPitch) {
        float dy = MathHelper.wrapDegrees(wantYaw - p.getYaw());
        float dp = wantPitch - p.getPitch();
        float max = turnSpeed.get().floatValue();
        float s = smoothing.get().floatValue();
        float stepY = Math.abs(dy) < 1f ? dy : MathHelper.clamp(dy * s, -max, max);
        float stepP = Math.abs(dp) < 1f ? dp : MathHelper.clamp(dp * s, -max, max);
        p.setYaw(p.getYaw() + stepY);
        p.setPitch(MathHelper.clamp(p.getPitch() + stepP, -90f, 90f));
        return Math.abs(dy - stepY) < 25f && Math.abs(dp - stepP) < 25f;
    }

    private float yawTo(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        return (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
    }

    private double distToBox(ClientPlayerEntity p) {
        Box b = target.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
    }

    // ---------- thao tac nguoi choi ----------
    private void pulseJump() {
        mc.options.jumpKey.setPressed(true);
        jumpPulse = true;
    }

    // Phao hoa ban bang tay trai de mace van o tay chinh (khong mat cooldown)
    private boolean firework(ClientPlayerEntity p) {
        if (!useFirework.get() || fwCooldown > 0) return false;
        if (!p.getOffHandStack().isOf(Items.FIREWORK_ROCKET)) {
            int s = inventoryOf(p, Items.FIREWORK_ROCKET);
            if (s == -1) {
                if (warn == 0) { error("Khong co firework trong tui do."); warn = 100; }
                return false;
            }
            int screenSlot = s < 9 ? 36 + s : s;
            mc.interactionManager.clickSlot(0, screenSlot, 40, SlotActionType.SWAP, p);
            fwCooldown = ticks(2);
            return false;
        }
        mc.interactionManager.interactItem(p, Hand.OFF_HAND);
        fwCooldown = 12;
        return true;
    }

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

    // ---------- tien ich ----------
    private void go(State s) { state = s; stateTicks = 0; fwUsed = 0; }

    private void fail(String msg) { error(msg); toggle(); }

    private int ping() {
        if (!pingComp.get() || mc.getNetworkHandler() == null) return 0;
        PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        return e != null ? e.getLatency() : 0;
    }

    private int ticks(int base) { return base + ping() / 50; }

    private Entity findTarget(ClientPlayerEntity p) {
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == p || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (e instanceof PlayerEntity pl && !playerAllowed(p, pl)) continue;
            double d = p.distanceTo(e);
            if (d < targetRange.get() && d < bestDist) { best = e; bestDist = d; }
        }
        return best;
    }

    private boolean playerAllowed(ClientPlayerEntity me, PlayerEntity pl) {
        String name = pl.getName().getString();
        for (String b : blacklist.get()) if (b.equalsIgnoreCase(name)) return false;
        if (ignoreInvisible.get() && pl.isInvisible()) return false;
        if (ignoreFriends.get() && Friends.get().isFriend(pl)) return false;
        if (ignoreCreative.get() && (pl.isCreative() || pl.isSpectator())) return false;
        if (ignoreBots.get() && mc.getNetworkHandler() != null
            && mc.getNetworkHandler().getPlayerListEntry(pl.getUuid()) == null) return false;
        if (ignoreTeam.get() && me.isTeammate(pl)) return false;
        return true;
    }
}
