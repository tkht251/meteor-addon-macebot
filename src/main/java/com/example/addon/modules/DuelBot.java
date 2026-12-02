package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Set;

public class DuelBot extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(24).min(6).sliderMax(64).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").description("Khoang cach danh (tinh toi hitbox).")
        .defaultValue(3).min(2).sliderMax(4.5).build());
    private final Setting<Double> turnSpeed = sg.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay dau toi da moi tick.")
        .defaultValue(45).min(5).sliderMax(180).build());
    private final Setting<Boolean> critHits = sg.add(new BoolSetting.Builder()
        .name("crit-hits").description("Nhay roi danh luc dang roi (crit).")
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

    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, strafeTimer, strafeDir = 1, wTapTicks, readyTicks;

    public DuelBot() {
        super(AddonTemplate.CATEGORY, "duel-bot",
            "Tu chay theo va danh muc tieu kieu PvP: crit, w-tap, strafe, danh dung cooldown.");
    }

    @Override
    public void onActivate() {
        strafeTimer = 0; wTapTicks = 0; readyTicks = 0; tVel = Vec3d.ZERO;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = target.getBoundingBox().getCenter();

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

        prevCenter = curCenter;
        curCenter = target.getBoundingBox().getCenter();
        tVel = tVel.multiply(0.5).add(curCenter.subtract(prevCenter).multiply(0.5));

        faceTarget(p);

        double d = distToBox(p);

        // --- di chuyen ---
        boolean fwd = d > 2.6;
        boolean back = d < 1.4;
        if (wTapTicks > 0) { fwd = false; p.setSprinting(false); wTapTicks--; }

        boolean left = false, right = false;
        if (strafe.get() && d < 5) {
            if (++strafeTimer >= 25) { strafeDir = -strafeDir; strafeTimer = 0; }
            left = strafeDir < 0;
            right = strafeDir > 0;
        }
        mc.options.forwardKey.setPressed(fwd);
        mc.options.backKey.setPressed(back);
        mc.options.leftKey.setPressed(left);
        mc.options.rightKey.setPressed(right);
        if (fwd && wTapTicks == 0) p.setSprinting(true);

        // --- crit: nhay khi cooldown sap day ---
        float cd = p.getAttackCooldownProgress(0.5f);
        if (critHits.get() && p.isOnGround() && d <= attackRange.get() + 1.5 && cd > 0.7f) p.jump();

        // --- danh ---
        boolean ready = cd >= 0.95f;
        readyTicks = ready ? readyTicks + 1 : 0;
        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance > 0;
        boolean critOk = !critHits.get() || falling || readyTicks > 8;

        if (ready && critOk && d <= attackRange.get()) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            if (wTap.get()) wTapTicks = 2;
            readyTicks = 0;
        }
    }

    private void faceTarget(ClientPlayerEntity p) {
        Vec3d aim = curCenter.add(tVel);
        Vec3d diff = aim.subtract(p.getEyePos());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float ty = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90f);
        float tp = (float) -Math.toDegrees(Math.atan2(diff.y, flat));
        float max = turnSpeed.get().floatValue();
        float dy = MathHelper.clamp(MathHelper.wrapDegrees(ty - p.getYaw()), -max, max);
        float dp = MathHelper.clamp(tp - p.getPitch(), -max, max);
        p.setYaw(p.getYaw() + dy);
        p.setPitch(MathHelper.clamp(p.getPitch() + dp, -90f, 90f));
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
            ItemStack s = p.getInventory().getStack(i);
            String path = Registries.ITEM.getId(s.getItem()).getPath();
            if (path.endsWith("_sword")) return i;
            if (path.endsWith("_axe") && axe == -1) axe = i;
        }
        return axe;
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

    private void releaseKeys() {
        mc.options.forwardKey.setPressed(false);
        mc.options.backKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);
    }
  }
