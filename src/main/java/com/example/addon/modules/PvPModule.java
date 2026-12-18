package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class PvPModule extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Double> range = sg.add(new DoubleSetting.Builder()
        .name("range").defaultValue(4).min(2).sliderMax(6).build());
    private final Setting<Boolean> autoCrystal = sg.add(new BoolSetting.Builder()
        .name("auto-crystal").defaultValue(true).build());
    private final Setting<Boolean> surround = sg.add(new BoolSetting.Builder()
        .name("surround").defaultValue(false).build());
    private final Setting<Double> turnSpeed = sg.add(new DoubleSetting.Builder()
        .name("turn-speed").defaultValue(40).min(5).sliderMax(180).build());

    private PlayerEntity target;

    public PvPModule() {
        super(AddonTemplate.TOOLS_CATEGORY, "pvp-module", "KillAura + AutoCrystal + Surround, dung camera that khong packet.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        target = findTarget(p);

        if (surround.get() && target != null && p.distanceTo(target) <= range.get() + 3) trySurround(p);
        if (target == null) return;
        if (autoCrystal.get()) tryCrystal(p);

        float yaw = (float) (Math.toDegrees(Math.atan2(target.getZ() - p.getZ(), target.getX() - p.getX())) - 90f);
        double flat = Math.hypot(target.getX() - p.getX(), target.getZ() - p.getZ());
        float pitch = (float) -Math.toDegrees(Math.atan2(target.getEyeY() - p.getEyeY(), flat));
        boolean facing = rotate(p, yaw, pitch);

        if (facing && p.distanceTo(target) <= range.get()) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
        }
    }

    private boolean rotate(ClientPlayerEntity p, float yaw, float pitch) {
        float dy = MathHelper.wrapDegrees(yaw - p.getYaw());
        float dp = pitch - p.getPitch();
        float max = turnSpeed.get().floatValue();
        float sy = MathHelper.clamp(dy, -max, max);
        float sp = MathHelper.clamp(dp, -max, max);
        p.setYaw(p.getYaw() + sy);
        p.setPitch(MathHelper.clamp(p.getPitch() + sp, -90f, 90f));
        return Math.abs(dy - sy) < 20f && Math.abs(dp - sp) < 20f;
    }

    private void tryCrystal(ClientPlayerEntity p) {
        BlockPos base = target.getBlockPos().down();
        if (!mc.world.getBlockState(base).isSolidBlock(mc.world, base)) return;
        if (!mc.world.getBlockState(base.up()).isAir() || !mc.world.getBlockState(base.up(2)).isAir()) return;

        for (var e : mc.world.getEntitiesByClass(EndCrystalEntity.class,
                p.getBoundingBox().expand(range.get() + 2), c -> c.getBlockPos().equals(base.up()))) {
            lookAt(p, new Vec3d(e.getX(), e.getY(), e.getZ()).add(0, 0.5, 0), () -> {
                mc.interactionManager.attackEntity(p, e);
                p.swingHand(Hand.MAIN_HAND);
            });
            return;
        }

        int slot = hotbarOf(p, Items.END_CRYSTAL);
        if (slot == -1) return;
        Vec3d facePos = Vec3d.ofCenter(base).add(0, 0.5, 0);
        if (p.getEyePos().distanceTo(facePos) > range.get() + 2) return;

        if (p.getInventory().getSelectedSlot() != slot) p.getInventory().setSelectedSlot(slot);
        lookAt(p, facePos, () -> {
            HitResult hr = mc.crosshairTarget;
            if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK && bhr.getBlockPos().equals(base)) {
                mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, bhr);
            }
        });
    }

    private void trySurround(ClientPlayerEntity p) {
        int slot = hotbarOf(p, Items.OBSIDIAN);
        if (slot == -1) return;
        BlockPos below = p.getBlockPos().down();
        if (!mc.world.getBlockState(below).isSolidBlock(mc.world, below)) return;

        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos side = below.offset(d);
            if (!mc.world.getBlockState(side).isAir()) continue;
            Vec3d facePos = Vec3d.ofCenter(below).add(d.getOffsetX() * 0.5, 0, d.getOffsetZ() * 0.5);
            if (p.getEyePos().distanceTo(facePos) > 3) continue;

            if (p.getInventory().getSelectedSlot() != slot) p.getInventory().setSelectedSlot(slot);
            lookAt(p, facePos, () -> {
                HitResult hr = mc.crosshairTarget;
                if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK && bhr.getBlockPos().equals(below)) {
                    mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, bhr);
                }
            });
            return;
        }
    }

    private void lookAt(ClientPlayerEntity p, Vec3d pos, Runnable onFacing) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, flat));
        if (rotate(p, yaw, pitch)) onFacing.run();
    }

    private PlayerEntity findTarget(ClientPlayerEntity p) {
        PlayerEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (PlayerEntity o : mc.world.getPlayers()) {
            if (o == p || !o.isAlive()) continue;
            double d = p.distanceTo(o);
            if (d <= range.get() + 2 && d < bestDist) { best = o; bestDist = d; }
        }
        return best;
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }
}
