package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class DuelBot extends Module {
    public enum AimPoint { Hitbox, Center, Eyes, Feet }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgCrit = settings.createGroup("Crit & Shield");
    private final SettingGroup sgFilter = settings.createGroup("Filter");

    // ---- General ----
    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(24).min(6).sliderMax(64).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").description("Khoang cach danh (tinh toi hitbox).")
        .defaultValue(3).min(2).sliderMax(4.5).build());
    private final Setting<Boolean> wTap = sg.add(new BoolSetting.Builder()
        .name("w-tap").description("Nha phim tien sau moi don de reset sprint.")
        .defaultValue(true).build());
    private final Setting<Boolean> strafe = sg.add(new BoolSetting.Builder()
        .name("strafe").description("Di vong quanh muc tieu.")
        .defaultValue(true).build());
    private final Setting<Boolean> autoWeapon = sg.add(new BoolSetting.Builder()
        .name("auto-weapon").description("Tu cam kiem hoac riu trong hotbar khi bat.")
        .defaultValue(true).build());

    // ---- Aim ----
    private final Setting<AimPoint> aimPoint = sgAim.add(new EnumSetting.Builder<AimPoint>()
        .name("aim-point").description("Diem nham tren muc tieu.")
        .defaultValue(AimPoint.Hitbox).build());
    private final Setting<Boolean> predictOn = sgAim.add(new BoolSetting.Builder()
        .name("predict").description("Du doan vi tri muc tieu theo huong di chuyen.")
        .defaultValue(true).build());
    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay camera toi da moi tick.")
        .defaultValue(35).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").description("Nho = xoay cham va muot, 1 = xoay het goc moi tick.")
        .defaultValue(0.5).min(0.1).max(1).sliderMax(1).build());

    // ---- Crit & Shield ----
    private final Setting<Boolean> critJump = sgCrit.add(new BoolSetting.Builder()
        .name("crit-jump").description("Nhay khi dung dat va trong tam, danh luc dang roi (crit).")
        .defaultValue(true).build());
    private final Setting<Integer> critCooldown = sgCrit.add(new IntSetting.Builder()
        .name("crit-cooldown").description("So tick nghi giua 2 lan nhay, giam giat lag.")
        .defaultValue(14).min(6).sliderMax(30).build());
    private final Setting<Boolean> shieldBreaker = sgCrit.add(new BoolSetting.Builder()
        .name("shield-breaker").description("Doi sang riu khi muc tieu gio khien.")
        .defaultValue(true).build());
    private final Setting<Integer> weaponHoldTicks = sgCrit.add(new IntSetting.Builder()
        .name("weapon-hold-ticks").description("Giu nguyen vu khi it nhat tung nay tick truoc khi doi lai, tranh mat dame.")
        .defaultValue(10).min(2).sliderMax(30).build());

    // ---- Filter ----
    private final Setting<List<String>> blacklist = sgFilter.add(new StringListSetting.Builder()
        .name("blacklist").description("Ten nguoi choi se KHONG bi danh.")
        .defaultValue(new ArrayList<>()).build());
    private final Setting<Boolean> ignoreInvisible = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-invisible").defaultValue(true).build());
    private final Setting<Boolean> ignoreFriends = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-friends").defaultValue(true).build());
    private final Setting<Boolean> ignoreCreative = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-creative").defaultValue(true).build());
    private final Setting<Boolean> ignoreBots = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-bots").defaultValue(true).build());
    private final Setting<Boolean> ignoreTeam = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-teammates").defaultValue(true).build());

    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, strafeTimer, strafeDir = 1, wTapTicks, readyTicks, jumpCd, weaponHoldTimer;
    private boolean lastWasAxe;

    public DuelBot() {
        super(AddonTemplate.TOOLS_CATEGORY, "duel-bot",
            "Tu chay theo va danh mot muc tieu kieu PvP: crit, w-tap, strafe, shield breaker, aim vao hitbox. Chi dung thao tac nguoi choi.");
    }

    @Override
    public void onActivate() {
        strafeTimer = 0; wTapTicks = 0; readyTicks = 0; jumpCd = 0; weaponHoldTimer = 0; lastWasAxe = false;
        tVel = Vec3d.ZERO;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = target.getBoundingBox().getCenter();

        if (autoWeapon.get()) {
            int w = findWeapon(mc.player);
            if (w != -1) {
                prevSlot = mc.player.getInventory().getSelectedSlot();
                mc.player.getInventory().setSelectedSlot(w);
                weaponHoldTimer = weaponHoldTicks.get();
            }
        }
    }

    @Override
    public void onDeactivate() {
        releaseKeys();
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (weaponHoldTimer > 0) weaponHoldTimer--;
        if (jumpCd > 0) jumpCd--;

        if (target == null || !target.isAlive() || target.isRemoved()) { info("Muc tieu da chet / mat."); toggle(); return; }
        if (target instanceof PlayerEntity tp && !playerAllowed(p, tp)) {
            info("Muc tieu khong con hop le (invisible / blacklist). Dung.");
            toggle();
            return;
        }

        prevCenter = curCenter;
        curCenter = target.getBoundingBox().getCenter();
        tVel = tVel.multiply(0.5).add(curCenter.subtract(prevCenter).multiply(0.5));

        double d = distToBox(p);

        // --- shield breaker: doi sang riu khi dich gio khien, doi lai kiem khi thoi ---
        if (shieldBreaker.get() && target instanceof PlayerEntity tp2 && tp2.isBlocking()) {
            if (weaponHoldTimer == 0) {
                int axe = findAxeAnywhere(p);
                if (axe != -1) {
                    int slot = bringToHotbar(p, axe, currentWeaponSlot(p));
                    if (p.getInventory().getSelectedSlot() != slot) {
                        p.getInventory().setSelectedSlot(slot);
                        weaponHoldTimer = weaponHoldTicks.get();
                        lastWasAxe = true;
                    }
                }
            }
        } else if (lastWasAxe && weaponHoldTimer == 0) {
            int sword = findSwordAnywhere(p);
            if (sword != -1) {
                int slot = bringToHotbar(p, sword, currentWeaponSlot(p));
                p.getInventory().setSelectedSlot(slot);
                weaponHoldTimer = weaponHoldTicks.get();
                lastWasAxe = false;
            }
        }

        // --- aim ---
        boolean facing = rotate(p, aimPoint(p));

        // --- di chuyen: tien/lui/strafe quanh muc tieu ---
        float toTarget = (float) (Math.toDegrees(Math.atan2(curCenter.z - p.getZ(), curCenter.x - p.getX())) - 90f);
        if (++strafeTimer >= 25) { strafeDir = -strafeDir; strafeTimer = 0; }

        boolean move = true;
        float moveYaw = toTarget;
        if (d > 2.6) moveYaw = toTarget + (strafe.get() && d < 5 ? 45f * strafeDir : 0f);
        else if (d < 1.4) moveYaw = toTarget + 180f;
        else if (strafe.get()) moveYaw = toTarget + 90f * strafeDir;
        else move = false;

        if (wTapTicks > 0) { move = false; wTapTicks--; }

        boolean fwd = false, back = false, left = false, right = false;
        if (move) {
            float rel = MathHelper.wrapDegrees(moveYaw - p.getYaw());
            fwd = Math.abs(rel) < 67.5f;
            back = Math.abs(rel) > 112.5f;
            right = rel > 22.5f && rel < 157.5f;
            left = rel < -22.5f && rel > -157.5f;
        }
        mc.options.forwardKey.setPressed(fwd);
        mc.options.backKey.setPressed(back);
        mc.options.leftKey.setPressed(left);
        mc.options.rightKey.setPressed(right);
        mc.options.sprintKey.setPressed(fwd);

        // --- crit: chi nhay khi dung dat, van toc roi gan 0, dang trong tam va da nhin dung huong ---
        float cd = p.getAttackCooldownProgress(0.5f);
        boolean canJumpCrit = critJump.get() && jumpCd == 0
            && p.isOnGround() && p.getVelocity().y <= 0.05
            && d <= attackRange.get() + 1.5 && facing;
        if (canJumpCrit) { p.jump(); jumpCd = critCooldown.get(); }

        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance > 0;
        boolean ready = cd >= 0.95f;
        readyTicks = ready ? readyTicks + 1 : 0;
        boolean critOk = !critJump.get() || falling || readyTicks > 12;
        boolean doHit = ready && critOk && d <= attackRange.get() && facing;

        if (doHit) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            if (wTap.get()) wTapTicks = 2;
            readyTicks = 0;
        }
    }

    private int currentWeaponSlot(ClientPlayerEntity p) {
        int cur = p.getInventory().getSelectedSlot();
        return cur < 9 ? cur : 1;
    }

    private Vec3d aimPoint(ClientPlayerEntity p) {
        Box b = target.getBoundingBox();
        Vec3d c = b.getCenter();
        Vec3d base = switch (aimPoint.get()) {
            case Center -> c;
            case Eyes -> target.getEyePos();
            case Feet -> new Vec3d(c.x, b.minY + 0.3, c.z);
            case Hitbox -> nearestOnBox(b, p.getEyePos(), c);
        };
        return predictOn.get() ? base.add(tVel) : base;
    }

    private Vec3d nearestOnBox(Box b, Vec3d eye, Vec3d fallback) {
        double m = 0.1;
        Vec3d pt = new Vec3d(
            MathHelper.clamp(eye.x, b.minX + m, b.maxX - m),
            MathHelper.clamp(eye.y, b.minY + m, b.maxY - m),
            MathHelper.clamp(eye.z, b.minZ + m, b.maxZ - m));
        return pt.distanceTo(eye) < 0.05 ? fallback : pt;
    }

    private boolean rotate(ClientPlayerEntity p, Vec3d aim) {
        Vec3d diff = aim.subtract(p.getEyePos());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(diff.y, flat));

        float dy = MathHelper.wrapDegrees(wantYaw - p.getYaw());
        float dp = wantPitch - p.getPitch();
        float max = turnSpeed.get().floatValue();
        float s = smoothing.get().floatValue();
        float stepY = Math.abs(dy) < 1f ? dy : MathHelper.clamp(dy * s, -max, max);
        float stepP = Math.abs(dp) < 1f ? dp : MathHelper.clamp(dp * s, -max, max);

        p.setYaw(p.getYaw() + stepY);
        p.setPitch(MathHelper.clamp(p.getPitch() + stepP, -90f, 90f));
        return Math.abs(dy - stepY) < 20f && Math.abs(dp - stepP) < 20f;
    }

    private double distToBox(ClientPlayerEntity p) {
        Box b = target.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
    }

    // Dua vat pham ve hotbar: neu da co san trong hotbar (0-8) thi dung dung o do.
    private int bringToHotbar(ClientPlayerEntity p, int idx, int preferredSlot) {
        if (idx < 9) return idx;
        mc.interactionManager.clickSlot(0, idx, preferredSlot, net.minecraft.screen.slot.SlotActionType.SWAP, p);
        return preferredSlot;
    }

    private int findWeapon(ClientPlayerEntity p) {
        int axe = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getStack(i);
            String path = Registries.ITEM.getId(st.getItem()).getPath();
            if (path.endsWith("_sword")) return i;
            if (path.endsWith("_axe") && axe == -1) axe = i;
        }
        return axe;
    }

    private int findAxeAnywhere(ClientPlayerEntity p) {
        for (int i = 0; i < 36; i++) {
            String path = Registries.ITEM.getId(p.getInventory().getStack(i).getItem()).getPath();
            if (path.endsWith("_axe")) return i;
        }
        return -1;
    }

    private int findSwordAnywhere(ClientPlayerEntity p) {
        for (int i = 0; i < 36; i++) {
            String path = Registries.ITEM.getId(p.getInventory().getStack(i).getItem()).getPath();
            if (path.endsWith("_sword")) return i;
        }
        return -1;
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

    private Entity findTarget() {
        Entity best = null; double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (e instanceof PlayerEntity pl && !playerAllowed(mc.player, pl)) continue;
            double dd = mc.player.distanceTo(e);
            if (dd < targetRange.get() && dd < bestDist) { best = e; bestDist = dd; }
        }
        return best;
    }

    private void releaseKeys() {
        mc.options.forwardKey.setPressed(false);
        mc.options.backKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);
        mc.options.sprintKey.setPressed(false);
    }
}
