package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DuelBot extends Module {
    public enum RotationMode { Silent, Normal }
    public enum AimPoint { Hitbox, Center, Eyes, Feet }
    public enum CritMode { JumpCrit, EdgeCrit, Off }
    public enum Priority { Closest, LowestHealth }
    private enum Mode { PRE_BUFF, NORMAL, BREAK_WEB, FLEE_HEAL, DODGE_MACE }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgCrit = settings.createGroup("Crit & Shield");
    private final SettingGroup sgMulti = settings.createGroup("Multi Target");
    private final SettingGroup sgMove = settings.createGroup("Movement & Clutch");
    private final SettingGroup sgItems = settings.createGroup("Items & Survival");
    private final SettingGroup sgMace = settings.createGroup("Mace");
    private final SettingGroup sgFilter = settings.createGroup("Filter");

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities").defaultValue(EntityType.PLAYER).build());
    private final Setting<Double> targetRange = sg.add(new DoubleSetting.Builder()
        .name("target-range").defaultValue(24).min(6).sliderMax(64).build());
    private final Setting<Double> attackRange = sg.add(new DoubleSetting.Builder()
        .name("attack-range").defaultValue(3).min(2).sliderMax(4.5).build());
    private final Setting<Boolean> wTap = sg.add(new BoolSetting.Builder()
        .name("w-tap").defaultValue(true).build());
    private final Setting<Boolean> strafe = sg.add(new BoolSetting.Builder()
        .name("strafe").defaultValue(true).build());
    private final Setting<Boolean> autoWeapon = sg.add(new BoolSetting.Builder()
        .name("auto-weapon").defaultValue(true).build());

    private final Setting<RotationMode> rotation = sgAim.add(new EnumSetting.Builder<RotationMode>()
        .name("rotation").defaultValue(RotationMode.Silent).build());
    private final Setting<AimPoint> aimPoint = sgAim.add(new EnumSetting.Builder<AimPoint>()
        .name("aim-point").defaultValue(AimPoint.Hitbox).build());
    private final Setting<Boolean> predictOn = sgAim.add(new BoolSetting.Builder()
        .name("predict").defaultValue(true).build());
    private final Setting<Double> turnSpeed = sgAim.add(new DoubleSetting.Builder()
        .name("turn-speed").defaultValue(35).min(5).sliderMax(180).build());
    private final Setting<Double> smoothing = sgAim.add(new DoubleSetting.Builder()
        .name("smoothing").defaultValue(0.5).min(0.1).max(1).sliderMax(1).build());

    private final Setting<CritMode> critMode = sgCrit.add(new EnumSetting.Builder<CritMode>()
        .name("crit-mode").defaultValue(CritMode.EdgeCrit).build());
    private final Setting<Integer> jumpCritCooldown = sgCrit.add(new IntSetting.Builder()
        .name("jump-crit-cooldown").defaultValue(14).min(6).sliderMax(30).build());
    private final Setting<Boolean> shieldBreaker = sgCrit.add(new BoolSetting.Builder()
        .name("shield-breaker").defaultValue(true).build());
    private final Setting<Integer> weaponHoldTicks = sgCrit.add(new IntSetting.Builder()
        .name("weapon-hold-ticks").description("Giu nguyen vu khi it nhat tung nay tick truoc khi doi lai, tranh mat dame.")
        .defaultValue(10).min(2).sliderMax(30).build());
    private final Setting<Boolean> autoShieldMicro = sgCrit.add(new BoolSetting.Builder()
        .name("auto-shield-micro").defaultValue(true).build());

    private final Setting<Priority> priority = sgMulti.add(new EnumSetting.Builder<Priority>()
        .name("priority").defaultValue(Priority.LowestHealth).build());
    private final Setting<Double> switchThreshold = sgMulti.add(new DoubleSetting.Builder()
        .name("switch-threshold").defaultValue(2).min(0).sliderMax(10).build());

    private final Setting<Boolean> breakWeb = sgMove.add(new BoolSetting.Builder()
        .name("break-web").defaultValue(true).build());
    private final Setting<Boolean> blockClutch = sgMove.add(new BoolSetting.Builder()
        .name("block-clutch").defaultValue(true).build());

    private final Setting<Boolean> autoEatFood = sgItems.add(new BoolSetting.Builder()
        .name("auto-eat-food").description("Tu an do an thuong khi doi (khong dung tao vang).").defaultValue(true).build());
    private final Setting<Double> fleeHealth = sgItems.add(new DoubleSetting.Builder()
        .name("flee-health").description("Mau <= gia tri nay (tinh ca absorption) thi bo chay an tao vang.")
        .defaultValue(6).min(2).sliderMax(16).build());
    private final Setting<Boolean> preBuff = sgItems.add(new BoolSetting.Builder()
        .name("pre-fight-potions").defaultValue(true).build());
    private final Setting<Boolean> autoTotem = sgItems.add(new BoolSetting.Builder()
        .name("auto-totem").defaultValue(true).build());
    private final Setting<Double> totemHealth = sgItems.add(new DoubleSetting.Builder()
        .name("totem-health").defaultValue(10).min(2).sliderMax(20).build());

    private final Setting<Boolean> ownMace = sgMace.add(new BoolSetting.Builder()
        .name("use-own-mace").defaultValue(true).build());
    private final Setting<Boolean> dodgeMace = sgMace.add(new BoolSetting.Builder()
        .name("dodge-mace").defaultValue(true).build());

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

    private Mode mode;
    private Entity target;
    private Vec3d prevCenter, curCenter, tVel = Vec3d.ZERO;
    private int prevSlot = -1, strafeTimer, strafeDir = 1, wTapTicks, readyTicks;
    private float rotYaw, rotPitch;

    private int buffTimer, buffStage, buffWait;
    private BlockPos webPos;
    private int fleeStage, fleeTimer, fleeCooldown;
    private boolean fleeAnnounced;
    private final Set<Integer> handledPearls = new HashSet<>();
    private boolean chasingPearl, pearlReady;
    private Vec3d pearlLanding;
    private int pearlThrowDelay;
    private int dodgeTimer, jumpCd, weaponHoldTimer;
    private boolean lastWasAxe;

    public DuelBot() {
        super(AddonTemplate.TOOLS_CATEGORY, "duel-bot",
            "Bot PvP toan dien: multi-target, crit, shield micro, phong web, clutch block, pearl/trident chase & flee, " +
            "buff truoc tran, auto totem, ne/dung mace. Chi dung thao tac nguoi choi.");
    }

    @Override
    public void onActivate() {
        strafeTimer = 0; wTapTicks = 0; readyTicks = 0; tVel = Vec3d.ZERO;
        chasingPearl = false; pearlReady = false; pearlThrowDelay = 0; handledPearls.clear();
        buffTimer = 0; buffStage = 0; buffWait = 0;
        fleeStage = 0; fleeTimer = 0; fleeCooldown = 0; fleeAnnounced = false;
        webPos = null; dodgeTimer = 0;
        jumpCd = 0; weaponHoldTimer = 0; lastWasAxe = false;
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
                weaponHoldTimer = weaponHoldTicks.get();
            }
        }
        mode = preBuff.get() ? Mode.PRE_BUFF : Mode.NORMAL;
    }

    @Override
    public void onDeactivate() {
        releaseKeys();
        mc.options.useKey.setPressed(false);
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;

        if (weaponHoldTimer > 0) weaponHoldTimer--;
        if (fleeCooldown > 0) fleeCooldown--;

        if (mode == Mode.PRE_BUFF) { preBuffTick(p); return; }
        if (mode == Mode.FLEE_HEAL) { fleeHealTick(p); return; }

        if (fleeCooldown == 0 && p.getHealth() + p.getAbsorptionAmount() <= fleeHealth.get()) {
            mode = Mode.FLEE_HEAL; fleeStage = 1; fleeTimer = 0; fleeAnnounced = false;
            return;
        }

        if (breakWeb.get()) {
            if (mode == Mode.BREAK_WEB) { breakWebTick(p); return; }
            if (inCobweb(p)) { mode = Mode.BREAK_WEB; webPos = p.getBlockPos(); return; }
        }

        if (autoEatFood.get()) autoEat(p);

        updateTarget(p);
        if (target == null) { restoreSlot(); return; }

        prevCenter = curCenter;
        curCenter = target.getBoundingBox().getCenter();
        tVel = tVel.multiply(0.5).add(curCenter.subtract(prevCenter).multiply(0.5));

        if (autoTotem.get()) ensureTotem(p);

        boolean maceThreat = targetHasMace() && target.getVelocity().y < -0.2
            && target.getY() - p.getY() > 0 && target.getY() - p.getY() < 6;
        if (dodgeMace.get() && maceThreat) dodgeTimer = 6;
        if (dodgeTimer > 0) { dodgeMaceTick(p); dodgeTimer--; return; }

        if (chasingPearl) { doPearlChase(p); return; }
        checkIncomingPearl(p);

        if (ownMace.get() && tryOwnMace(p)) return;

        duel(p);
    }

    // ================= PRE-FIGHT BUFFS =================
    private void preBuffTick(ClientPlayerEntity p) {
        buffTimer++;
        if (buffWait > 0) { buffWait--; return; }

        var effects = new net.minecraft.registry.entry.RegistryEntry[]{
            StatusEffects.STRENGTH, StatusEffects.SPEED, StatusEffects.FIRE_RESISTANCE
        };
        if (buffStage < effects.length) {
            @SuppressWarnings("unchecked")
            var eff = (net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect>) effects[buffStage];
            if (p.hasStatusEffect(eff)) { buffStage++; return; }

            int idx = findPotionWithEffect(p, eff);
            if (idx == -1) { buffStage++; return; }
            int slot = bringIndexToHotbar(p, idx, 8);
            p.getInventory().setSelectedSlot(slot);
            lookDownForPotion(p);
            mc.options.useKey.setPressed(true);
            if (buffTimer % 32 == 0) { mc.options.useKey.setPressed(false); buffStage++; buffWait = 2; }
            return;
        }

        mc.options.useKey.setPressed(false);
        mode = Mode.NORMAL;
    }

    // ================= FLEE & HEAL =================
    private void fleeHealTick(ClientPlayerEntity p) {
        fleeTimer++;
        if (!fleeAnnounced) { info("Mau thap, dang rut lui..."); fleeAnnounced = true; }

        switch (fleeStage) {
            case 1 -> {
                // Luon xoay ra xa va chay lui, du co pearl hay khong
                aimAwayFromTarget(p);
                mc.options.backKey.setPressed(true);
                mc.options.sprintKey.setPressed(false);

                int pearlIdx = findItemIndex(p, Items.ENDER_PEARL);
                if (pearlIdx != -1 && fleeTimer >= 2) {
                    int slot = bringIndexToHotbar(p, pearlIdx, 7);
                    p.getInventory().setSelectedSlot(slot);
                    mc.interactionManager.interactItem(p, Hand.MAIN_HAND);
                    fleeStage = 2; fleeTimer = 0;
                } else if (fleeTimer > 15) {
                    fleeStage = 2; fleeTimer = 0;
                }
            }
            case 2 -> {
                mc.options.backKey.setPressed(false);
                int food = findItemIndex(p, Items.ENCHANTED_GOLDEN_APPLE);
                if (food == -1) food = findItemIndex(p, Items.GOLDEN_APPLE);
                if (food != -1) {
                    int slot = bringIndexToHotbar(p, food, 7);
                    p.getInventory().setSelectedSlot(slot);
                    lookDownForPotion(p);
                    mc.options.useKey.setPressed(true);
                    if (fleeTimer > 34) { mc.options.useKey.setPressed(false); fleeStage = 3; fleeTimer = 0; }
                } else {
                    fleeStage = 3; fleeTimer = 0;
                }
            }
            case 3 -> {
                int heal = findPotionWithEffect(p, StatusEffects.INSTANT_HEALTH);
                if (heal != -1 && fleeTimer < 40) {
                    int slot = bringIndexToHotbar(p, heal, 7);
                    p.getInventory().setSelectedSlot(slot);
                    lookDownForPotion(p);
                    mc.options.useKey.setPressed(true);
                    if (fleeTimer > 10) { mc.options.useKey.setPressed(false); fleeStage = 4; fleeTimer = 0; }
                } else {
                    fleeStage = 4; fleeTimer = 0;
                }
            }
            default -> {
                mc.options.useKey.setPressed(false);
                mc.options.backKey.setPressed(false);
                restoreSlot();
                fleeStage = 0;
                mode = Mode.NORMAL;
                fleeCooldown = 60;
                info("Da on dinh, quay lai chien dau.");
            }
        }
    }

    private void aimAwayFromTarget(ClientPlayerEntity p) {
        if (target == null) return;
        float away = (float) (Math.toDegrees(Math.atan2(p.getZ() - target.getZ(), p.getX() - target.getX())) - 90f);
        p.setYaw(away);
        p.setPitch(-10f);
    }

    // Ngoi xuong, cui/ngua dau mot it de dung thuoc theo kieu nguoi choi that (khong bat buoc dung im 90 do)
    private void lookDownForPotion(ClientPlayerEntity p) {
        p.setSneaking(true);
    }

    // ================= WEB BREAK =================
    private boolean inCobweb(ClientPlayerEntity p) {
        Box b = p.getBoundingBox();
        for (double y = b.minY; y <= b.maxY; y += 0.5) {
            BlockPos bp = BlockPos.ofFloored(p.getX(), y, p.getZ());
            if (mc.world.getBlockState(bp).isOf(Blocks.COBWEB)) return true;
        }
        return false;
    }

    private void breakWebTick(ClientPlayerEntity p) {
        if (webPos == null || !mc.world.getBlockState(webPos).isOf(Blocks.COBWEB)) { mode = Mode.NORMAL; return; }
        Vec3d center = Vec3d.ofCenter(webPos);
        Vec3d d = center.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f));
        p.setPitch((float) -Math.toDegrees(Math.atan2(d.y, flat)));
        mc.interactionManager.attackBlock(webPos, net.minecraft.util.math.Direction.UP);
        mc.interactionManager.updateBlockBreakingProgress(webPos, net.minecraft.util.math.Direction.UP);
        p.swingHand(Hand.MAIN_HAND);
    }

    // ================= MULTI TARGET =================
    private void updateTarget(ClientPlayerEntity p) {
        if (target != null && (!target.isAlive() || target.isRemoved()
            || (target instanceof PlayerEntity tp && !playerAllowed(p, tp))
            || p.distanceTo(target) > targetRange.get())) {
            target = null;
        }

        Entity best = null; double bestScore = Double.MAX_VALUE;
        for (Entity e : mc.world.getEntities()) {
            if (e == p || !e.isAlive()) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (e instanceof PlayerEntity pl && !playerAllowed(p, pl)) continue;
            double dd = p.distanceTo(e);
            if (dd >= targetRange.get()) continue;
            double score = priority.get() == Priority.LowestHealth && e instanceof LivingEntity le ? le.getHealth() : dd;
            if (score < bestScore) { best = e; bestScore = score; }
        }

        if (target == null) { target = best; return; }
        if (best != null && best != target) {
            double curScore = priority.get() == Priority.LowestHealth && target instanceof LivingEntity cl ? cl.getHealth() : p.distanceTo(target);
            if (curScore - bestScore >= switchThreshold.get()) target = best;
        }
    }

    // ================= MACE DODGE =================
    private boolean targetHasMace() {
        return target instanceof LivingEntity le && le.getMainHandStack().isOf(Items.MACE);
    }

    private void dodgeMaceTick(ClientPlayerEntity p) {
        mc.options.leftKey.setPressed(strafeDir < 0);
        mc.options.rightKey.setPressed(strafeDir > 0);
        mc.options.forwardKey.setPressed(false);
        mc.options.backKey.setPressed(false);
        if (dodgeTimer == 6) strafeDir = -strafeDir;
    }

    // ================= OWN MACE SMASH =================
    private boolean tryOwnMace(ClientPlayerEntity p) {
        int macePos = findItemIndex(p, Items.MACE);
        if (macePos == -1) return false;

        boolean targetFallingNear = target.getY() - p.getY() > 1.0 && target.getY() - p.getY() < 10
            && target.getVelocity().y < -0.05 && !p.isOnGround();
        if (!targetFallingNear) return false;

        int slot = bringIndexToHotbar(p, macePos, 7);
        if (p.getInventory().getSelectedSlot() != slot) { p.getInventory().setSelectedSlot(slot); return true; }
        weaponHoldTimer = 0; // mace la truong hop dac biet, cho phep gop lai vu khi thuong ngay sau do

        boolean facing = rotate(p, aimPoint(p));
        boolean ready = p.getAttackCooldownProgress(0.5f) >= 0.85f;
        if (ready && facing && distToBox(p) <= attackRange.get() + 1 && p.fallDistance > 1.0f) {
            mc.interactionManager.attackEntity(p, target);
            p.swingHand(Hand.MAIN_HAND);
        }
        return true;
    }

    // ================= DUEL BINH THUONG =================
    private void duel(ClientPlayerEntity p) {
        p.setSneaking(false);
        double d = distToBox(p);

        if (shieldBreaker.get() && target instanceof PlayerEntity tp && tp.isBlocking()) {
            if (weaponHoldTimer == 0) {
                int axePos = findItemIndex(p, null);
                int axe = hotbarAxe(p);
                if (axe == -1) axe = findAxeAnywhere(p);
                if (axe != -1) {
                    int slot = bringIndexToHotbar(p, axe, currentWeaponSlot(p));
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
                int slot = bringIndexToHotbar(p, sword, currentWeaponSlot(p));
                p.getInventory().setSelectedSlot(slot);
                weaponHoldTimer = weaponHoldTicks.get();
                lastWasAxe = false;
            }
        }

        float cd = p.getAttackCooldownProgress(0.5f);
        boolean shieldHeld = p.getOffHandStack().isOf(Items.SHIELD) || p.getMainHandStack().isOf(Items.SHIELD);
        boolean wantShield = autoShieldMicro.get() && shieldHeld && d <= attackRange.get() + 1 && cd < 0.4f;
        mc.options.useKey.setPressed(wantShield);

        boolean facing = rotate(p, aimPoint(p));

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

        clutchTick(p);

        if (jumpCd > 0) jumpCd--;
        boolean canJumpCrit = critMode.get() == CritMode.JumpCrit && jumpCd == 0
            && p.isOnGround() && p.getVelocity().y <= 0.05
            && d <= attackRange.get() + 1.5 && facing;
        if (canJumpCrit) { p.jump(); jumpCd = jumpCritCooldown.get(); }

        boolean falling = !p.isOnGround() && p.getVelocity().y < 0 && p.fallDistance > 0;
        boolean ready = cd >= 0.95f;
        readyTicks = ready ? readyTicks + 1 : 0;
        boolean critOk = critMode.get() == CritMode.Off || falling || readyTicks > 12;
        boolean doHit = ready && critOk && d <= attackRange.get() && facing && !wantShield;

        if (doHit) {
            mc.options.useKey.setPressed(false);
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

    // ================= CLUTCH BLOCK =================
    private void clutchTick(ClientPlayerEntity p) {
        if (!blockClutch.get()) return;
        if (p.isOnGround() || p.getVelocity().y >= -0.3) return;

        BlockPos below = p.getBlockPos().down();
        if (!mc.world.getBlockState(below).isAir()) return;
        BlockPos support = below.down();
        if (mc.world.getBlockState(support).isAir()) return;

        int blockIdx = findBuildingBlock(p);
        if (blockIdx == -1) return;
        int slot = bringIndexToHotbar(p, blockIdx, 6);
        p.getInventory().setSelectedSlot(slot);

        Vec3d facePos = Vec3d.ofCenter(support).add(0, 0.5, 0);
        float yaw = (float) (Math.toDegrees(Math.atan2(facePos.z - p.getEyePos().z, facePos.x - p.getEyePos().x)) - 90f);
        p.setYaw(yaw);
        p.setPitch(80f);
        mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
            new net.minecraft.util.hit.BlockHitResult(facePos, net.minecraft.util.math.Direction.UP, support, false));
    }

    private int findBuildingBlock(ClientPlayerEntity p) {
        Item[] blocks = {Items.COBBLESTONE, Items.DIRT, Items.NETHERRACK, Items.OBSIDIAN, Items.STONE};
        for (Item b : blocks) {
            int i = findItemIndex(p, b);
            if (i != -1) return i;
        }
        return -1;
    }

    // ================= PEARL CHASE (doi thu bo chay) =================
    private void checkIncomingPearl(ClientPlayerEntity p) {
        if (target == null) return;
        if (p.distanceTo(target) < 6) return;
        Box box = target.getBoundingBox().expand(3);
        for (Entity e : mc.world.getEntitiesByClass(EnderPearlEntity.class, box, en -> !handledPearls.contains(en.getId()))) {
            handledPearls.add(e.getId());
            if (((EnderPearlEntity) e).getOwner() == target) {
                pearlLanding = simulateLanding(new Vec3d(e.getX(), e.getY(), e.getZ()), e.getVelocity());
                chasingPearl = true;
                pearlReady = false;
                pearlThrowDelay = 3;
                return;
            }
        }
    }

    private Vec3d simulateLanding(Vec3d pos, Vec3d vel) {
        Vec3d pt = pos, v = vel;
        for (int i = 0; i < 200; i++) {
            v = v.multiply(0.99).add(0, -0.03, 0);
            Vec3d next = pt.add(v);
            BlockPos bp = BlockPos.ofFloored(next);
            if (mc.world.getBlockState(bp).isSolidBlock(mc.world, bp)) return next;
            pt = next;
        }
        return pt;
    }

    private void doPearlChase(ClientPlayerEntity p) {
        int pearlIdx = findItemIndex(p, Items.ENDER_PEARL);
        int tridentIdx = findItemIndex(p, Items.TRIDENT);

        if (pearlIdx == -1 && tridentIdx == -1) {
            mc.options.forwardKey.setPressed(true);
            mc.options.sprintKey.setPressed(true);
            if (p.isOnGround()) p.jump();
            chasingPearl = false;
            return;
        }

        int idx = pearlIdx != -1 ? pearlIdx : tridentIdx;
        int slot = bringIndexToHotbar(p, idx, 7);
        p.getInventory().setSelectedSlot(slot);

        Vec3d d = pearlLanding.subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(d.y, flat)) - 10f; // ngua len them de bay xa hon
        p.setYaw(wantYaw);
        p.setPitch(MathHelper.clamp(wantPitch, -90f, 90f));

        if (pearlThrowDelay > 0) { pearlThrowDelay--; return; }

        if (pearlIdx != -1) {
            mc.interactionManager.interactItem(p, Hand.MAIN_HAND);
            chasingPearl = false;
        } else if (p.isTouchingWater() || mc.world.isRaining()) {
            mc.options.useKey.setPressed(true);
            if (p.isUsingItem() && p.getItemUseTimeLeft() <= 0) { mc.options.useKey.setPressed(false); chasingPearl = false; }
        } else {
            mc.options.forwardKey.setPressed(true);
            mc.options.sprintKey.setPressed(true);
            if (p.isOnGround()) p.jump();
            chasingPearl = false;
        }
    }

    // ================= TOTEM =================
    private void ensureTotem(ClientPlayerEntity p) {
        boolean need = p.getHealth() + p.getAbsorptionAmount() <= totemHealth.get() || targetHasMace();
        if (!need || p.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) return;
        int idx = findItemIndex(p, Items.TOTEM_OF_UNDYING);
        if (idx == -1) return;
        mc.interactionManager.clickSlot(0, screenSlot(idx), 45, SlotActionType.SWAP, p);
    }

    // ================= AUTO EAT  =================
    private void autoEat(ClientPlayerEntity p) {
    // Khong can thiep neu dang su dung vat pham
    if (p.isUsingItem() || mc.options.useKey.isPressed()) return;

    // Kiem tra mau mat it nhat 50%
    boolean lowHealth = p.getHealth() <= p.getMaxHealth() * 0.5f
        && p.getAbsorptionAmount() < 1.0f;

    // Uu tien tao vang khi mau thap
    if (lowHealth) {
        int apple = findItemIndex(p, Items.ENCHANTED_GOLDEN_APPLE);

        if (apple == -1) {
            apple = findItemIndex(p, Items.GOLDEN_APPLE);
        }

        if (apple != -1) {
            int slot = bringIndexToHotbar(p, apple, 7);
            p.getInventory().setSelectedSlot(slot);
            mc.options.useKey.setPressed(true);
            return;
        }
    }

    // An thuc an thuong khi do no thap
    if (p.getHungerManager().getFoodLevel() >= 18) return;

    Item[] foods = {
        Items.COOKED_BEEF,
        Items.COOKED_PORKCHOP,
        Items.BREAD,
        Items.CARROT,
        Items.BAKED_POTATO
    };

    for (Item food : foods) {
        int idx = findItemIndex(p, food);

        if (idx != -1) {
            int slot = bringIndexToHotbar(p, idx, 7);
            p.getInventory().setSelectedSlot(slot);
            mc.options.useKey.setPressed(true);
            return;
        }
    }
}

    // ================= AIM =================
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

    private boolean rotate(ClientPlayerEntity p, Vec3d aim) {
        Vec3d diff = aim.subtract(p.getEyePos());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float wantYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90f);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(diff.y, flat));

        boolean silent = rotation.get() == RotationMode.Silent;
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
        rotYaw = newYaw; rotPitch = newPitch;
        boolean facing = Math.abs(dy - stepY) < 25f && Math.abs(dp - stepP) < 25f;

        if (silent) {
            Rotations.rotate(newYaw, newPitch, 100, () -> {});
        } else {
            p.setYaw(newYaw);
            p.setPitch(newPitch);
        }
        return facing;
    }

    private Vec3d nearestOnBox(Box b, Vec3d eye, Vec3d fallback) {
        double m = 0.1;
        Vec3d pt = new Vec3d(
            MathHelper.clamp(eye.x, b.minX + m, b.maxX - m),
            MathHelper.clamp(eye.y, b.minY + m, b.maxY - m),
            MathHelper.clamp(eye.z, b.minZ + m, b.maxZ - m));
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

    // ================= TIEN ICH DO / SLOT =================
    // Dua vat pham ve hotbar: neu da co san trong hotbar (0-8) thi DUNG DUNG o do, khong ep ve o khac.
    // Chi khi vat pham dang o trong tui chinh (9-35) moi can doi vao preferredSlot.
    private int bringIndexToHotbar(ClientPlayerEntity p, int idx, int preferredSlot) {
        if (idx < 9) return idx;
        mc.interactionManager.clickSlot(0, screenSlot(idx), preferredSlot, SlotActionType.SWAP, p);
        return preferredSlot;
    }

    private int screenSlot(int invIndex) { return invIndex < 9 ? 36 + invIndex : invIndex; }

    private int findItemIndex(ClientPlayerEntity p, Item item) {
        if (item == null) return -1;
        for (int i = 0; i < 36; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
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

    private int hotbarAxe(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            String path = Registries.ITEM.getId(p.getInventory().getStack(i).getItem()).getPath();
            if (path.endsWith("_axe")) return i;
        }
        return -1;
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

    private int findPotionWithEffect(ClientPlayerEntity p, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (!s.isOf(Items.POTION) && !s.isOf(Items.SPLASH_POTION)) continue;
            PotionContentsComponent pc = s.get(DataComponentTypes.POTION_CONTENTS);
            if (pc == null) continue;
            boolean has = false;
            for (StatusEffectInstance inst : pc.getEffects()) {
                if (inst.getEffectType().equals(effect)) { has = true; break; }
            }
            if (has) return i;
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

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    private void releaseKeys() {
        mc.options.forwardKey.setPressed(false);
        mc.options.backKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);
        mc.options.sprintKey.setPressed(false);
        if (mc.player != null) mc.player.setSneaking(false);
    }
}
