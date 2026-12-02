package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class AutoCombat extends Module {
    public enum RotationMode { Silent, Normal }
    public enum Priority { Closest, LowestHealth }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgFilter = settings.createGroup("Filter");
    private final SettingGroup sgTech = settings.createGroup("Technique");
    private final SettingGroup sgDef = settings.createGroup("Defense");
    private final SettingGroup sgBow = settings.createGroup("Bow");

    // ---- General ----
    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").description("Cac loai entity ma bot se danh.")
        .defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> range = sg.add(new DoubleSetting.Builder()
        .name("range").description("Khoang cach danh (tinh toi hitbox).")
        .defaultValue(3).min(2).sliderMax(6).build());
    private final Setting<Priority> priority = sg.add(new EnumSetting.Builder<Priority>()
        .name("priority").description("Uu tien muc tieu nao.")
        .defaultValue(Priority.Closest).build());
    private final Setting<RotationMode> rotation = sg.add(new EnumSetting.Builder<RotationMode>()
        .name("rotation").description("Silent: chi server thay xoay dau. Normal: xoay man hinh that.")
        .defaultValue(RotationMode.Silent).build());
    private final Setting<Double> turnSpeed = sg.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Do xoay toi da moi tick (che do Normal).")
        .defaultValue(40).min(5).sliderMax(180).build());
    private final Setting<Boolean> onlyOnClick = sg.add(new BoolSetting.Builder()
        .name("only-on-click").description("Click kill: chi danh khi ban dang giu chuot trai.")
        .defaultValue(false).build());
    private final Setting<Boolean> needWeapon = sg.add(new BoolSetting.Builder()
        .name("only-with-weapon").description("Chi danh khi dang cam kiem, riu hoac mace.")
        .defaultValue(true).build());
    private final Setting<Boolean> throughWalls = sg.add(new BoolSetting.Builder()
        .name("through-walls").description("Cho phep danh xuyen tuong.")
        .defaultValue(false).build());

    // ---- Filter ----
    private final Setting<List<String>> blacklist = sgFilter.add(new StringListSetting.Builder()
        .name("blacklist").description("Ten nguoi choi se KHONG bi danh (khong phan biet hoa thuong).")
        .defaultValue(new ArrayList<>()).build());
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

    // ---- Technique ----
    private final Setting<Boolean> critJump = sgTech.add(new BoolSetting.Builder()
        .name("crit-jump").description("Nhay roi danh luc dang roi de ra crit.")
        .defaultValue(true).build());
    private final Setting<Boolean> wTapOn = sgTech.add(new BoolSetting.Builder()
        .name("w-tap").description("Sau moi don nha phim tien va sprint de tang knockback.")
        .defaultValue(true).build());
    private final Setting<Integer> wTapTicks = sgTech.add(new IntSetting.Builder()
        .name("w-tap-ticks").description("So tick nha phim tien.")
        .defaultValue(2).min(1).sliderMax(5).build());
    private final Setting<Boolean> shieldBreaker = sgTech.add(new BoolSetting.Builder()
        .name("shield-breaker").description("Muc tieu gio khien thi doi sang riu danh, xong doi lai.")
        .defaultValue(true).build());

    // ---- Defense ----
    private final Setting<Boolean> autoGapple = sgDef.add(new BoolSetting.Builder()
        .name("auto-gapple").description("Tu an tao vang khi mau thap.")
        .defaultValue(true).build());
    private final Setting<Double> gappleHealth = sgDef.add(new DoubleSetting.Builder()
        .name("gapple-health").description("An khi mau (ca absorption) <= gia tri nay. 2 = 1 tim.")
        .defaultValue(10).min(2).sliderMax(20).build());
    private final Setting<Boolean> preferEnchanted = sgDef.add(new BoolSetting.Builder()
        .name("prefer-enchanted").description("Uu tien tao vang phu phep.")
        .defaultValue(true).build());
    private final Setting<Boolean> autoShield = sgDef.add(new BoolSetting.Builder()
        .name("auto-shield").description("Tu gio khien khi co nguoi gan va don danh cua ban dang hoi.")
        .defaultValue(false).build());
    private final Setting<Double> shieldRange = sgDef.add(new DoubleSetting.Builder()
        .name("shield-range").description("Co nguoi trong tam nay thi gio khien.")
        .defaultValue(5).min(2).sliderMax(10).build());

    // ---- Bow ----
    private final Setting<Boolean> bowAim = sgBow.add(new BoolSetting.Builder()
        .name("bow-aim").description("Dang keo cung thi tu aim co du doan duong bay mui ten.")
        .defaultValue(false).build());
    private final Setting<Double> bowRange = sgBow.add(new DoubleSetting.Builder()
        .name("bow-range").description("Tam tim muc tieu khi dung cung.")
        .defaultValue(40).min(10).sliderMax(80).build());

    private int prevSlot = -1, readyTicks, wHold, wait;
    private int eatSlot = -1, eatPrev = -1, eatStart, eatTimer;
    private boolean eating, shielding;
    private float lastCd = 1f;
    private Entity bowTarget;
    private Vec3d bowLast, bowVel = Vec3d.ZERO;

    public AutoCombat() {
        super(AddonTemplate.CATEGORY, "auto-combat",
            "Tu danh, silent rotation, click kill, blacklist, crit, w-tap, shield breaker, gapple, shield, bow aim.");
    }

    @Override
    public void onDeactivate() {
        if (eating) stopEating();
        if (shielding) { mc.options.useKey.setPressed(false); shielding = false; }
        restoreSlot();
        wHold = 0;
        KeyBinding.updatePressedStates();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null) return;
        if (wait > 0) wait--;
        if (mc.currentScreen != null) return;

        wTap(p);
        if (autoGapple.get() && gapple(p)) return;     // dang an: khong lam gi khac
        shield(p);
        if (bowAim.get() && bow(p)) return;
        combat(p);
    }

    // ================= COMBAT =================
    private void combat(ClientPlayerEntity p) {
        if (onlyOnClick.get() && !mc.options.attackKey.isPressed()) return;
        if (needWeapon.get() && !holdingWeapon(p)) return;

        Entity t = findTarget(p, range.get());
        if (t == null) { restoreSlot(); readyTicks = 0; return; }

        // shield breaker
        if (shieldBreaker.get() && t instanceof PlayerEntity pl && pl.isBlocking()) {
            int axe = hotbarAxe(p);
            if (axe != -1 && p.getInventory().getSelectedSlot() != axe) {
                if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
                p.getInventory().setSelectedSlot(axe);
                return;
            }
        } else {
            restoreSlot();
        }

        float cd = p.getAttackCooldownProgress(0.5f);
        boolean ready = cd >= 0.95f;
        readyTicks = ready ? readyTicks + 1 : 0;

        if (critJump.get() && p.isOnGround() && cd > 0.75f && !p.isTouchingWater()) p.jump();
        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance > 0;
        boolean critOk = !critJump.get() || falling || readyTicks > 10;
        boolean canHit = ready && critOk;

        Vec3d aim = t.getBoundingBox().getCenter();
        if (rotation.get() == RotationMode.Silent) {
            if (canHit) aimAt(p, aim, () -> hit(p, t));
        } else {
            aimAt(p, aim, canHit ? () -> hit(p, t) : null);
        }
    }

    private void hit(ClientPlayerEntity p, Entity t) {
        mc.interactionManager.attackEntity(p, t);
        p.swingHand(Hand.MAIN_HAND);
        readyTicks = 0;
    }

    // ================= W-TAP =================
    private void wTap(ClientPlayerEntity p) {
        float cd = p.getAttackCooldownProgress(0.5f);
        if (wTapOn.get() && lastCd > 0.8f && cd < 0.3f) wHold = wTapTicks.get();   // vua danh xong
        lastCd = cd;

        if (wHold > 0) {
            mc.options.forwardKey.setPressed(false);
            p.setSprinting(false);
            if (--wHold == 0) KeyBinding.updatePressedStates();
        }
    }

    // ================= AUTO GAPPLE =================
    private boolean gapple(ClientPlayerEntity p) {
        if (!eating) {
            if (wait > 0) return false;
            if (p.getHealth() + p.getAbsorptionAmount() > gappleHealth.get()) return false;
            int s = findGapple(p);
            if (s == -1) return false;
            if (shielding) { mc.options.useKey.setPressed(false); shielding = false; }
            eatPrev = p.getInventory().getSelectedSlot();
            eatSlot = s;
            p.getInventory().setSelectedSlot(s);
            eatStart = p.getInventory().getStack(s).getCount();
            eating = true; eatTimer = 0;
            return true;
        }
        eatTimer++;
        mc.options.useKey.setPressed(true);
        if (p.getInventory().getStack(eatSlot).getCount() < eatStart || eatTimer > 80) {
            stopEating();
            wait = 10;
        }
        return true;
    }

    private void stopEating() {
        mc.options.useKey.setPressed(false);
        if (eatPrev != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(eatPrev);
        eatPrev = -1; eating = false;
    }

    private int findGapple(ClientPlayerEntity p) {
        int ench = -1, gap = -1;
        for (int i = 0; i < 9; i++) {
            var s = p.getInventory().getStack(i);
            if (s.isOf(Items.ENCHANTED_GOLDEN_APPLE) && ench == -1) ench = i;
            if (s.isOf(Items.GOLDEN_APPLE) && gap == -1) gap = i;
        }
        if (preferEnchanted.get()) return ench != -1 ? ench : gap;
        return gap != -1 ? gap : ench;
    }

    // ================= AUTO SHIELD =================
    private void shield(ClientPlayerEntity p) {
        boolean has = p.getOffHandStack().isOf(Items.SHIELD) || p.getMainHandStack().isOf(Items.SHIELD);
        boolean should = autoShield.get() && has && p.getAttackCooldownProgress(0.5f) < 0.95f
            && mc.world.getPlayers().stream()
                .anyMatch(o -> o != p && o.isAlive() && p.distanceTo(o) <= shieldRange.get());
        if (should != shielding) {
            mc.options.useKey.setPressed(should);
            shielding = should;
        }
    }

    // ================= BOW AIM =================
    private boolean bow(ClientPlayerEntity p) {
        if (!p.isUsingItem() || !p.getActiveItem().isOf(Items.BOW)) { bowTarget = null; return false; }
        if (bowTarget == null || !bowTarget.isAlive()) {
            bowTarget = findTarget(p, bowRange.get());
            bowLast = null; bowVel = Vec3d.ZERO;
        }
        if (bowTarget == null) return false;

        Vec3d c = bowTarget.getBoundingBox().getCenter();
        if (bowLast != null) bowVel = bowVel.multiply(0.5).add(c.subtract(bowLast).multiply(0.5));
        bowLast = c;

        double t = p.getEyePos().distanceTo(c) / 3.0;          // mui ten ~3 block/tick khi keo day
        Vec3d pred = c.add(bowVel.multiply(t)).add(0, 0.5 * 0.05 * t * t, 0);   // bu trong luc
        aimAt(p, pred, null);
        return true;
    }

    // ================= TIEN ICH =================
    private void aimAt(ClientPlayerEntity p, Vec3d pos, Runnable onAimed) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float ty = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        float tp = (float) -Math.toDegrees(Math.atan2(d.y, flat));

        if (rotation.get() == RotationMode.Silent) {
            Rotations.rotate(ty, tp, 100, onAimed != null ? onAimed : () -> {});
        } else {
            float max = turnSpeed.get().floatValue();
            float dy = MathHelper.clamp(MathHelper.wrapDegrees(ty - p.getYaw()), -max, max);
            float dp = MathHelper.clamp(tp - p.getPitch(), -max, max);
            p.setYaw(p.getYaw() + dy);
            p.setPitch(MathHelper.clamp(p.getPitch() + dp, -90f, 90f));
            boolean facing = Math.abs(MathHelper.wrapDegrees(ty - p.getYaw())) < 12f
                && Math.abs(tp - p.getPitch()) < 12f;
            if (onAimed != null && facing) onAimed.run();
        }
    }

    private Entity findTarget(ClientPlayerEntity p, double rng) {
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == p || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (e instanceof PlayerEntity pl && !playerAllowed(p, pl)) continue;
            double dist = distToBox(p, e);
            if (dist > rng) continue;
            if (!throughWalls.get() && !p.canSee(e)) continue;

            double score = dist;
            if (priority.get() == Priority.LowestHealth && e instanceof LivingEntity le) score = le.getHealth();
            if (score < bestScore) { best = e; bestScore = score; }
        }
        return best;
    }

    private boolean playerAllowed(ClientPlayerEntity p, PlayerEntity pl) {
        String name = pl.getName().getString();
        for (String b : blacklist.get()) if (b.equalsIgnoreCase(name)) return false;
        if (ignoreFriends.get() && Friends.get().isFriend(pl)) return false;
        if (ignoreCreative.get() && (pl.isCreative() || pl.isSpectator())) return false;
        if (ignoreBots.get() && mc.getNetworkHandler() != null
            && mc.getNetworkHandler().getPlayerListEntry(pl.getUuid()) == null) return false;
        if (ignoreTeam.get() && p.isTeammate(pl)) return false;
        return true;
    }

    private boolean holdingWeapon(ClientPlayerEntity p) {
        String path = Registries.ITEM.getId(p.getMainHandStack().getItem()).getPath();
        return path.endsWith("_sword") || path.endsWith("_axe") || path.equals("mace");
    }

    private int hotbarAxe(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            String path = Registries.ITEM.getId(p.getInventory().getStack(i).getItem()).getPath();
            if (path.endsWith("_axe")) return i;
        }
        return -1;
    }

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    private double distToBox(ClientPlayerEntity p, Entity e) {
        Box b = e.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
    }
  }
