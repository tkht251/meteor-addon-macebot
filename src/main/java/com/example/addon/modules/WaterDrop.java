package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class WaterDrop extends Module {
    private enum State { IDLE, PLACE, WAIT, PICKUP }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Double> minFall = sg.add(new DoubleSetting.Builder()
        .name("min-fall").description("Do cao roi toi thieu de kich hoat (block).")
        .defaultValue(4).min(3).sliderMax(30).build());
    private final Setting<Double> placeDistance = sg.add(new DoubleSetting.Builder()
        .name("place-distance").description("Do nuoc khi block ben duoi trong tam nay (toi da 4.5).")
        .defaultValue(4).min(2).max(4.5).sliderMax(4.5).build());
    private final Setting<Double> rotateSpeed = sg.add(new DoubleSetting.Builder()
        .name("rotate-speed").description("Do camera ha xuong moi tick.")
        .defaultValue(40).min(10).sliderMax(90).build());
    private final Setting<Boolean> pickup = sg.add(new BoolSetting.Builder()
        .name("pickup").description("Muc nuoc lai sau khi ha canh.")
        .defaultValue(true).build());
    private final Setting<Integer> pickupDelay = sg.add(new IntSetting.Builder()
        .name("pickup-delay").description("So tick cho truoc khi muc nuoc lai.")
        .defaultValue(2).min(0).sliderMax(10).build());
    private final Setting<Boolean> switchBack = sg.add(new BoolSetting.Builder()
        .name("switch-back").description("Doi lai o cu sau khi xong.")
        .defaultValue(true).build());

    private State state = State.IDLE;
    private int prevSlot = -1, timer, cooldown, warn;

    public WaterDrop() {
        super(Categories.Combat, "water-drop",
            "Dang roi tu cao thi tu do nuoc xuong chan roi muc lai (MLG), chi dung thao tac nguoi choi.");
    }

    @Override
    public void onActivate() { state = State.IDLE; prevSlot = -1; timer = 0; cooldown = 0; }

    @Override
    public void onDeactivate() {
        mc.options.useKey.setPressed(false);
        restoreSlot();
        state = State.IDLE;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (cooldown > 0) cooldown--;
        if (warn > 0) warn--;

        switch (state) {
            case IDLE -> idle(p);
            case PLACE -> place(p);
            case WAIT -> waitLand(p);
            case PICKUP -> pickupWater(p);
        }
    }

    private void idle(ClientPlayerEntity p) {
        if (cooldown > 0 || !shouldDrop(p)) return;

        int slot = hotbarOf(p, Items.WATER_BUCKET);
        if (slot == -1) {
            if (warn == 0) { error("Thieu xo nuoc trong hotbar."); warn = 100; }
            return;
        }

        double dist = groundDistance(p);
        if (dist < 0) return;
        double lookAhead = Math.max(2.0, -p.getVelocity().y * 2.5);
        if (dist > placeDistance.get() + lookAhead) return;

        prevSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);
        state = State.PLACE;
        timer = 0;
    }

    private void place(ClientPlayerEntity p) {
        timer++;
        if (p.isOnGround() || p.isTouchingWater() || timer > 60) {
            if (p.getMainHandStack().isOf(Items.BUCKET)) { state = State.WAIT; timer = 0; mc.options.useKey.setPressed(false); }
            else finish();
            return;
        }

        lookDown(p);

        if (p.getPitch() >= 85f && p.getMainHandStack().isOf(Items.WATER_BUCKET)) {
            HitResult hr = mc.crosshairTarget;
            if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK
                && p.getEyePos().distanceTo(bhr.getPos()) <= placeDistance.get()) {
                mc.options.useKey.setPressed(true);
            }
        }

        if (p.getMainHandStack().isOf(Items.BUCKET)) {
            mc.options.useKey.setPressed(false);
            state = State.WAIT;
            timer = 0;
        }
    }

    private void waitLand(ClientPlayerEntity p) {
        mc.options.useKey.setPressed(false);
        timer++;
        if (!pickup.get()) { finish(); return; }
        if ((p.isOnGround() || p.isTouchingWater()) && timer >= pickupDelay.get()) { state = State.PICKUP; timer = 0; return; }
        if (timer > 60) finish();
    }

    private void pickupWater(ClientPlayerEntity p) {
        timer++;
        lookDown(p);
        if (p.getMainHandStack().isOf(Items.WATER_BUCKET) || timer > 25) { finish(); return; }
        if (p.getPitch() >= 85f && p.getMainHandStack().isOf(Items.BUCKET)) mc.options.useKey.setPressed(true);
    }

    private void lookDown(ClientPlayerEntity p) {
        float pitch = p.getPitch();
        if (pitch < 90f) p.setPitch(Math.min(90f, pitch + rotateSpeed.get().floatValue()));
    }

    private boolean shouldDrop(ClientPlayerEntity p) {
        return !p.isOnGround()
            && p.getVelocity().y < -0.5
            && p.fallDistance >= minFall.get()
            && !p.isTouchingWater()
            && !p.isGliding()
            && !p.getAbilities().flying
            && !p.isClimbing();
    }

    // Khoang cach tu chan toi mat dat ben duoi. -1 neu khong co dat hoac da co nuoc san.
    private double groundDistance(ClientPlayerEntity p) {
        Vec3d from = new Vec3d(p.getX(), p.getY(), p.getZ());
        Vec3d to = from.add(0, -20, 0);
        BlockHitResult r = mc.world.raycast(new RaycastContext(from, to,
            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, p));
        if (r.getType() == HitResult.Type.MISS) return -1;
        if (mc.world.getFluidState(r.getBlockPos()).isIn(FluidTags.WATER)) return -1;
        return from.y - r.getPos().y;
    }

    private int hotbarOf(ClientPlayerEntity p, net.minecraft.item.Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private void finish() {
        mc.options.useKey.setPressed(false);
        restoreSlot();
        state = State.IDLE;
        cooldown = 20;
    }

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null && switchBack.get())
            mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }
              }
