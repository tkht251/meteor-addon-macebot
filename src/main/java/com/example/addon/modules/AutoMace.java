package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class AutoMace extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgFilter = settings.createGroup("Filter");

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> minFall = sg.add(new DoubleSetting.Builder()
        .name("min-fall").description("Do cao roi toi thieu de kich hoat.").defaultValue(3).min(1.5).sliderMax(20).build());
    private final Setting<Double> swapRange = sg.add(new DoubleSetting.Builder()
        .name("swap-range").description("Muc tieu trong tam nay thi doi sang mace.").defaultValue(8).min(3).sliderMax(20).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").defaultValue(3).min(2).sliderMax(6).build());
    private final Setting<Boolean> windCharge = sg.add(new BoolSetting.Builder()
        .name("wind-charge").description("Dung duoi dat thi nhay va nem Wind Charge xuong chan de bay len.")
        .defaultValue(false).build());
    private final Setting<Double> windRange = sg.add(new DoubleSetting.Builder()
        .name("wind-range").description("Chi nem khi co muc tieu trong tam nay (rieng cho wind charge).")
        .defaultValue(12).min(4).sliderMax(20).build());
    private final Setting<Boolean> switchBack = sg.add(new BoolSetting.Builder()
        .name("switch-back").defaultValue(true).build());

    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").defaultValue(40).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").defaultValue(0.6).min(0.1).max(1).sliderMax(1).build());

    private final Setting<List<String>> blacklist = sgFilter.add(new StringListSetting.Builder()
        .name("blacklist").defaultValue(new ArrayList<>()).build());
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

    private int prevSlot = -1, windCooldown, restoreTimer;
    // trang thai ném wind charge: tranh nem lien tuc khi dung gan dich
    private boolean waitingAirborne;

    public AutoMace() {
        super(Categories.Combat, "auto-mace",
            "Dang roi tu cao xuong thi tu doi sang mace va danh de ra smash attack. Camera that, khong packet.");
    }

    @Override
    public void onActivate() { prevSlot = -1; windCooldown = 0; restoreTimer = 0; waitingAirborne = false; }

    @Override
    public void onDeactivate() { restoreSlot(); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null || mc.currentScreen != null) return;

        if (windCooldown > 0) windCooldown--;
        if (restoreTimer > 0 && --restoreTimer == 0) restoreSlot();

        // dang cho xac nhan da bay len: khong lam gi khac cho den khi roi mat dat
        if (waitingAirborne) {
            if (!p.isOnGround()) waitingAirborne = false;
            else return;
        }

        Entity t = findTarget(p);
        if (t == null) { if (restoreTimer == 0) restoreSlot(); return; }

        double d = distToBox(p, t);
        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance >= minFall.get();

        if (p.isOnGround()) {
            if (windCharge.get() && windCooldown == 0 && d <= windRange.get()) launch(p);
            return;
        }

        if (!falling || d > swapRange.get()) return;

        int mace = hotbarOf(p, Items.MACE);
        if (mace == -1) return;
        if (p.getInventory().getSelectedSlot() != mace) {
            if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(mace);
            return;
        }
        restoreTimer = 0;

        Vec3d aim = nearestOnBox(t.getBoundingBox(), p.getEyePos());
        Vec3d diff = aim.subtract(p.getEyePos());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(diff.y, flat));

        boolean facing = rotate(p, wantYaw, wantPitch);
        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.9f;

        if (ready && facing && d <= attackRange.get() && p.fallDistance > 1.5f) {
            mc.interactionManager.attackEntity(p, t);
            p.swingHand(Hand.MAIN_HAND);
            if (switchBack.get()) restoreTimer = 3;
        }
    }

    // Xoay camera that, muot dan. Tra ve true khi da nhin du gan huong muc tieu.
    private boolean rotate(ClientPlayerEntity p, float wantYaw, float wantPitch) {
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

    private void launch(ClientPlayerEntity p) {
        int wind = hotbarOf(p, Items.WIND_CHARGE);
        if (wind == -1) return;
        if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();

        p.jump();
        p.setPitch(90f);
        p.getInventory().setSelectedSlot(wind);
        mc.interactionManager.interactItem(p, Hand.MAIN_HAND);

        windCooldown = 40;     // cho lau hon truoc khi cho phep nem lan tiep
        waitingAirborne = true; // khong lam gi nua cho den khi xac nhan roi mat dat
    }

    private Vec3d nearestOnBox(Box b, Vec3d eye) {
        double m = 0.1;
        return new Vec3d(
            MathHelper.clamp(eye.x, b.minX + m, b.maxX - m),
            MathHelper.clamp(eye.y, b.minY + m, b.maxY - m),
            MathHelper.clamp(eye.z, b.minZ + m, b.maxZ - m));
    }

    private double distToBox(ClientPlayerEntity p, Entity e) {
        Box b = e.getBoundingBox();
        Vec3d eye = p.getEyePos();
        double x = Math.max(b.minX, Math.min(eye.x, b.maxX));
        double y = Math.max(b.minY, Math.min(eye.y, b.maxY));
        double z = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
        return eye.distanceTo(new Vec3d(x, y, z));
    }

    private Entity findTarget(ClientPlayerEntity p) {
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == p || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (e instanceof PlayerEntity pl && !playerAllowed(p, pl)) continue;
            double d = distToBox(p, e);
            if (d < swapRange.get() + 4 && d < bestDist) { best = e; bestDist = d; }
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

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null && switchBack.get()) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }
}
