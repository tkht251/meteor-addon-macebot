package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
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
    public enum RotationMode { Silent, Normal }
    public enum AimPoint { Hitbox, Center, Eyes, Feet }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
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
    private final Setting<Boolean> critJump = sg.add(new BoolSetting.Builder()
        .name("crit-jump").description("Nhay roi danh luc dang roi (crit). Khong dung packet.")
        .defaultValue(true).build());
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
    private final Setting<RotationMode> rotation = sgAim.add(new EnumSetting.Builder<RotationMode>()
        .name("rotation").description("Silent: man hinh khong quay, chi server thay. Normal: quay man hinh that.")
        .defaultValue(RotationMode.Silent).build());
    private final Setting<AimPoint> aimPoint = sgAim.add(new EnumSetting.Builder<AimPoint>()
        .name("aim-point").description("Diem nham tren muc tieu.")
        .defaultValue(AimPoint.Hitbox).build());
    private final Setting<Boolean> predict = sgAim.add(new BoolSetting.Builder()
        .name("predict").description("Du doan vi tri muc tieu theo huong di chuyen.")
        .defaultValue(true).build());
    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay toi da moi tick.")
        .defaultValue(35).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").description("Do muot: nho = xoay cham va muot, 1 = xoay het goc moi tick.")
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
        .name("ignore-bots").description("Bo qua 'nguoi choi' khong co trong danh sach tab (NPC, bot).")
        .defaultValue(true).build());
    private final Setting<Boolean> ignoreTeam = sgFilter.add(new BoolSetting.Builder()
        .name("ignore-teammates").description("Khong danh dong doi cung team.")
        .defaultValue(true).build());

    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, strafeTimer, strafeDir = 1, wTapTicks, readyTicks;
    private float rotYaw, rotPitch;

    public DuelBot() {
        super(AddonTemplate.CATEGORY, "duel-bot",
            "Tu chay theo va danh muc tieu kieu PvP: crit, w-tap, strafe, aim vao hitbox, co blacklist.");
    }

    @Override
    public void onActivate() {
        strafeTimer = 0; wTapTicks = 0; readyTicks = 0; tVel = Vec3d.ZERO;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = target.getBoundingBox().getCenter();
        rotYaw = mc.player.getYaw();
        rotPitch = mc.player.getPitch();

        if (autoWeapon.get()) {
            int w = findWeapon(mc.player);
            if (w != -1) {
                prevSlot = mc.player.getInventory().getSelectedSlot();
                mc.player.getInventory().setSelectedSlot(w);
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

        double d = distToBox(p);
        boolean silent = rotation.get() == RotationMode.Silent;

        // ================= AIM (xoay muot tien dan ve muc tieu) =================
        Vec3d aim = aimPoint(p);
        Vec3d diff = aim.subtract(p.getEyePos());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(diff.y, flat));

        float baseYaw = silent ? rotYaw : p.getYaw();
        float basePitch = silent ? rotPitch : p.getPitch();
        float dy = MathHelper.wrapDegrees(wantYaw - baseYaw);
        float dp = wantPitch - basePitch;

        float max = turnSpeed.get().floatValue();
        float s = smoothing.get().floatValue();
        float stepY = Math.abs(dy) < 1f ? dy : MathHelper.clamp(dy * s, -max, max);
        float stepP = Math.abs(dp) < 1f ? dp : MathHelper.clamp(dp * s, -max, max);

        float newYaw = baseYaw + stepY;
        float newPitch = MathHelper.clamp(basePitch + stepP, -90f, 90f);
        rotYaw = newYaw;
        rotPitch = newPitch;
        boolean facing = Math.abs(dy - stepY) < 25f && Math.abs(dp - stepP) < 25f;

        // ================= DI CHUYEN (tinh theo huong toi muc tieu, khong theo camera) =================
        float toTarget = (float) (Math.toDegrees(Math.atan2(
            curCenter.z - p.getZ(), curCenter.x - p.getX())) - 90f);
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

        // ================= CRIT: nhay khi dung dat, danh luc dang roi =================
        float cd = p.getAttackCooldownProgress(0.5f);
        if (critJump.get() && p.isOnGround() && d <= attackRange.get() + 1.5) p.jump();

        boolean ready = cd >= 0.95f;
        readyTicks = ready ? readyTicks + 1 : 0;
        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance > 0;
        boolean critOk = !critJump.get() || falling || readyTicks > 10;
        boolean doHit = ready && critOk && d <= attackRange.get() && facing;

        Runnable hit = () -> {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
        };

        if (silent) {
            Runnable cb = doHit ? hit : () -> {};
            Rotations.rotate(newYaw, newPitch, 100, cb);
        } else {
            p.setYaw(newYaw);
            p.setPitch(newPitch);
            if (doHit) hit.run();
        }

        if (doHit) {
            if (wTap.get()) wTapTicks = 2;
            readyTicks = 0;
        }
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
        return predict.get() ? base.add(tVel) : base;
    }

    private Vec3d nearestOnBox(Box b, Vec3d eye, Vec3d fallback) {
        double m = 0.1;
        double x = MathHelper.clamp(eye.x, b.minX + m, b.maxX - m);
        double y = MathHelper.clamp(eye.y, b.minY + m, b.maxY - m);
        double z = MathHelper.clamp(eye.z, b.minZ + m, b.maxZ - m);
        Vec3d pt = new Vec3d(x, y, z);
        return pt.distanceTo(eye) < 0.05 ? fallback : pt;
    }

    private double distToBox(ClientPlayerEntity p) {
        Box b = target.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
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
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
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
