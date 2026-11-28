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
        .defaultValue(55).min(20).sliderMax(80).build());
    private final Setting<Double> swapHeight = sg.add(new DoubleSetting.Builder()
        .name("swap-height").description("Cach muc tieu bao nhieu block thi doi giap.")
        .defaultValue(9).min(4).sliderMax(20).build());
    private final Setting<Double> swapRange = sg.add(new DoubleSetting.Builder()
        .name("swap-range").description("Khoang cach ngang toi da khi doi giap.")
        .defaultValue(7).min(3).sliderMax(15).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").description("Khoang cach danh.")
        .defaultValue(3).min(2).sliderMax(6).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").description("Tam tim muc tieu.")
        .defaultValue(64).min(16).sliderMax(128).build());
    private final Setting<Double> predictTicks = sg.add(new DoubleSetting.Builder()
        .name("predict-ticks").description("Du doan vi tri muc tieu.")
        .defaultValue(3).min(0).sliderMax(8).build());
    private final Setting<Boolean> useFirework = sg.add(new BoolSetting.Builder()
        .name("use-firework").description("Dung firework de cat canh va leo cao.")
        .defaultValue(true).build());
    private final Setting<Boolean> pingComp = sg.add(new BoolSetting.Builder()
        .name("ping-compensation").description("Bu ping.")
        .defaultValue(true).build());

    private State state;
    private Entity target;
    private Vec3d prevPos, curPos;
    private int prevSlot = -1, cooldown, fwCooldown;
    private float climbYaw;

    public MaceElytraBot() {
        super(Categories.Combat, "mace-elytra-bot",
            "Leo cao, lao xuong, doi giap, mace smash, wind burst, lap lai den khi muc tieu chet.");
    }

    @Override
    public void onActivate() {
        state = State.CLIMB; cooldown = 0; fwCooldown = 0; target = null;
        if (mc.player == null || mc.world == null) { toggle(); return; }
        target = findTarget();
        if (target == null) { error("Khong co muc tieu."); toggle(); return; }
        curPos = prevPos = posOf(target);
        climbYaw = mc.player.getYaw();
    }

    @Override
    public void onDeactivate() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (target == null || !target.isAlive() || target.isRemoved()) {
            info("Muc tieu da chet / mat.");
            toggle();
            return;
        }
        prevPos = curPos; curPos = posOf(target);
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

    // 1) Leo cao: nguoc len troi, khong nhin muc tieu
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
            firework(p);
            return;
        }

        if (p.getY() - target.getY() >= diveHeight.get()) {
            // du cao: doi sang mace ngay bay gio de cooldown kip hoi truoc luc danh
            int mace = hotbarOf(p, Items.MACE);
            if (mace == -1) { error("Thieu mace trong hotbar."); toggle(); return; }
            selectSlot(p, mace);
            state = State.DIVE;
            return;
        }

        p.setYaw(climbYaw);
        p.setPitch(-climbPitch.get().floatValue());
        if (p.getVelocity().length() < 1.2) firework(p);
    }

    // 2) Lao xuong: luc nay moi aim muc tieu
    private void dive(ClientPlayerEntity p) {
        if (p.isOnGround() || !p.isGliding()) { state = State.CLIMB; return; }
        aimAt(p, predict());

        double alt = p.getY() - target.getY();
        double h = horizontal(p, target);
        if (alt <= swapHeight.get() && h <= swapRange.get()) state = State.SWAP;
        else if (alt < 2) state = State.CLIMB;   // bay lo, leo lai
    }

    // 3) Doi giap nguc (khong doi o, mace da duoc cam san)
    private void swapToArmor(ClientPlayerEntity p) {
        int chest = hotbarChestplate(p);
        if (chest == -1) { error("Thieu giap nguc trong hotbar."); toggle(); return; }
        equipChest(chest);
        state = State.SMASH;
        cooldown = ticks(1);
    }

    // 4) Danh bang mace
    private void smash(ClientPlayerEntity p) {
        aimAt(p, predict());
        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.9f;
        if (ready && p.distanceTo(target) <= attackRange.get() && p.fallDistance > 1.5f) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
            state = State.RISE;
            cooldown = ticks(2);
        } else if (p.isOnGround()) {
            state = State.CLIMB;
        }
    }

    // 5) Wind Burst hat len, cho gan dinh roi doi lai elytra
    private void rise(ClientPlayerEntity p) {
        if (p.getVelocity().y > 0.1 && !p.isOnGround()) return;
        int e = hotbarOf(p, Items.ELYTRA);
        if (e != -1) equipChest(e);
        climbYaw = p.getYaw();
        state = State.CLIMB;
        cooldown = ticks(2);
    }

    private int ping() {
        if (!pingComp.get() || mc.getNetworkHandler() == null) return 0;
        PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        return e != null ? e.getLatency() : 0;
    }

    private int ticks(int base) { return base + ping() / 50; }

    private Vec3d predict() {
        Vec3d vel = curPos.subtract(prevPos);
        return target.getEyePos().add(vel.multiply(predictTicks.get() + ping() / 50.0));
    }

    private void equipChest(int hotbarSlot) {
        mc.interactionManager.clickSlot(0, 6, hotbarSlot, SlotActionType.SWAP, mc.player);
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private int hotbarChestplate(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (Registries.ITEM.getId(s.getItem()).getPath().endsWith("_chestplate")) return i;
        }
        return -1;
    }

    private void firework(ClientPlayerEntity p) {
        if (!useFirework.get() || fwCooldown > 0) return;
        int f = hotbarOf(p, Items.FIREWORK_ROCKET);
        if (f == -1) return;
        selectSlot(p, f);
        mc.interactionManager.interactItem(p, Hand.MAIN_HAND);
        fwCooldown = 15;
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

    private Vec3d posOf(Entity e) {
        return new Vec3d(e.getX(), e.getY(), e.getZ());
    }

    private double horizontal(Entity a, Entity b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void aimAt(ClientPlayerEntity p, Vec3d pos) {
        Vec3d d = pos.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        p.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));
    }
}
