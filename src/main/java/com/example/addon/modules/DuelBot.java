package com.example.addon.modules;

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
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import com.example.addon.AddonTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DuelBot extends Module {
    public enum RotationMode { Silent, Normal }
    public enum AimPoint { Hitbox, Center, Eyes, Feet }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgFilter = settings.createGroup("Filter");
    private final SettingGroup sgPearl = settings.createGroup("Pearl Chase");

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

    private final Setting<RotationMode> rotation = sgAim.add(new EnumSetting.Builder<RotationMode>()
        .name("rotation").description("Silent: man hinh khong quay, chi server thay. Normal: quay man hinh that.")
        .defaultValue(RotationMode.Silent).build());
    private final Setting<AimPoint> aimPoint = sgAim.add(new EnumSetting.Builder<AimPoint>()
        .name("aim-point").description("Diem nham tren muc tieu.")
        .defaultValue(AimPoint.Hitbox).build());
    private final Setting<Boolean> predictOn = sgAim.add(new BoolSetting.Builder()
        .name("predict").description("Du doan vi tri muc tieu theo huong di chuyen.")
        .defaultValue(true).build());
    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay toi da moi tick.")
        .defaultValue(35).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").description("Nho = xoay cham va muot, 1 = xoay het goc moi tick.")
        .defaultValue(0.5).min(0.1).max(1).sliderMax(1).build());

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

    private final Setting<Boolean> pearlChase = sgPearl.add(new BoolSetting.Builder()
        .name("pearl-chase").description("Tu nem pearl duoi theo khi muc tieu nem pearl bo chay.")
        .defaultValue(true).build());
    private final Setting<Double> pearlMinDistance = sgPearl.add(new DoubleSetting.Builder()
        .name("pearl-min-distance").description("Chi duoi pearl khi muc tieu cach xa hon khoang nay.")
        .defaultValue(6).min(2).sliderMax(20).build());
    private final Setting<Double> pearlTurnSpeed = sgPearl.add(new DoubleSetting.Builder()
        .name("pearl-turn-speed").description("Do xoay camera that khi nham ném pearl.")
        .defaultValue(60).min(10).sliderMax(180).build());

    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, weaponSlot = -1, strafeTimer, strafeDir = 1, wTapTicks, readyTicks;
    private float rotYaw, rotPitch;

    // pearl chase state
    private final Set<Integer> handledPearls = new HashSet<>();
    private boolean chasingPearl;
    private Vec3d pearlLanding;
    private int pearlCooldown;

    public DuelBot() {
        super(AddonTemplate.TOOLS_CATEGORY, "duel-bot",
            "Tu chay theo va danh muc tieu kieu PvP: crit, w-tap, strafe, aim vao hitbox, co blacklist va tu nem pearl duoi theo.");
    }

    @Override
    public void onActivate() {
        strafeTimer = 0; wTapTicks = 0; readyTicks = 0; tVel = Vec3d.ZERO;
        chasingPearl = false; pearlCooldown = 0; handledPearls.clear();
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curCenter = prevCenter = target.getBoundingBox().getCenter();
        rotYaw = mc.player.getYaw();
        rotPitch = mc.player.getPitch();

        weaponSlot = -1;
        if (autoWeapon.get()) {
            int w = findWeapon(mc.player);
            if (w != -1) {
                prevSlot = mc.player.getInventory().getSelectedSlot();
                mc.player.getInventory().setSelectedSlot(w);
                weaponSlot = w;
            }
        } else {
            weaponSlot = mc.player.getInventory().getSelectedSlot();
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

        if (target == null || !target.isAlive() || target.isRemoved()) { info("Muc tieu da chet / mat."); toggle(); return; }
        if (target instanceof PlayerEntity tp && !playerAllowed(p, tp)) {
            info("Muc tieu khong con hop le (invisible / blacklist). Dung.");
            toggle();
            return;
        }

        prevCenter = curCenter;
        curCenter = target.getBoundingBox().getCenter();
        tVel = tVel.multiply(0.5).add(curCenter.subtract(prevCenter).multiply(0.5));

        if (pearlCooldown > 0) pearlCooldown--;

        // --- pearl chase chiem quyen dieu khien tam thoi ---
        if (pearlChase.get()) {
            if (chasingPearl) { doPearlChase(p); return; }
            checkIncomingPearl(p);
        }

        duel(p);
    }

    // ================= DUEL BINH THUONG =================
    private void duel(ClientPlayerEntity p) {
        double d = distToBox(p);
        boolean silent = rotation.get() == RotationMode.Silent;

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
            Rotations.rotate(newYaw, newPitch, 100, doHit ? hit : () -> {});
        } else {
            p.setYaw(newYaw);
            p.setPitch(newPitch);
            if (doHit) hit.run();
        }

        if (doHit) { if (wTap.get()) wTapTicks = 2; readyTicks = 0; }
    }

    // ================= PEARL CHASE =================
    // Phat hien pearl moi ban ra gan vi tri muc tieu (chu so huu khop voi muc tieu).
    private void checkIncomingPearl(ClientPlayerEntity p) {
        if (pearlCooldown > 0) return;
        if (target == null) return;
        if (p.distanceTo(target) < pearlMinDistance.get()) return;

        Box box = target.getBoundingBox().expand(3);
        for (Entity e : mc.world.getEntitiesByClass(EnderPearlEntity.class, box, en -> !handledPearls.contains(en.getId()))) {
            handledPearls.add(e.getId());
            Entity owner = ((EnderPearlEntity) e).getOwner();
            if (owner == target) {
                
private void checkIncomingPearl(ClientPlayerEntity p) {
    if (pearlCooldown > 0) return;
    if (target == null) return;
    if (p.distanceTo(target) < pearlMinDistance.get()) return;

    Box box = target.getBoundingBox().expand(3);

    for (EnderPearlEntity e : mc.world.getEntitiesByClass(
        EnderPearlEntity.class,
        box,
        pearl -> !handledPearls.contains(pearl.getId())
    )) {
        handledPearls.add(e.getId());

        Entity owner = e.getOwner();

        if (owner == target) {
            Vec3d pearlPos = new Vec3d(
                e.getX(),
                e.getY(),
                e.getZ()
            );

            pearlLanding = simulateLanding(
                pearlPos,
                e.getVelocity()
            );

            chasingPearl = true;
            info("Phat hien pearl cua muc tieu, dang duoi theo...");
            return;
        }
    }
}
                chasingPearl = true;
                info("Phat hien pearl cua muc tieu, dang duoi theo...");
                return;
            }
        }
    }

    // Mo phong quy dao roi cua pearl (trong luc 0.03/tick, can 0.99/tick) de doan diem cham dat.
    private Vec3d simulateLanding(Vec3d pos, Vec3d vel) {
        Vec3d pt = pos, v = vel;
        for (int i = 0; i < 200; i++) {
            v = v.multiply(0.99);
            v = v.add(0, -0.03, 0);
            Vec3d next = pt.add(v);
            BlockPos bp = BlockPos.ofFloored(next);
            if (mc.world.getBlockState(bp).isSolidBlock(mc.world, bp)) return next;
            pt = next;
        }
        return pt;
    }

    private void doPearlChase(ClientPlayerEntity p) {
        int slot = hotbarOf(p, Items.ENDER_PEARL);
        if (slot == -1) { info("Thieu Ender Pearl, bo qua duoi theo."); chasingPearl = false; pearlCooldown = 20; return; }
        if (p.getInventory().getSelectedSlot() != slot) p.getInventory().setSelectedSlot(slot);

        Vec3d d = pearlLanding.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(d.y, flat));
        float max = pearlTurnSpeed.get().floatValue();
        float dy = MathHelper.clamp(MathHelper.wrapDegrees(wantYaw - p.getYaw()), -max, max);
        float dp = MathHelper.clamp(wantPitch - p.getPitch(), -max, max);
        p.setYaw(p.getYaw() + dy);
        p.setPitch(MathHelper.clamp(p.getPitch() + dp, -90f, 90f));

        boolean facing = Math.abs(MathHelper.wrapDegrees(wantYaw - p.getYaw())) < 5f && Math.abs(wantPitch - p.getPitch()) < 5f;
        if (facing) {
            mc.interactionManager.interactItem(p, Hand.MAIN_HAND);
            if (weaponSlot != -1) p.getInventory().setSelectedSlot(weaponSlot);
            chasingPearl = false;
            pearlCooldown = 20;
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
        return predictOn.get() ? base.add(tVel) : base;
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

    private int hotbarOf(ClientPlayerEntity p, net.minecraft.item.Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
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
