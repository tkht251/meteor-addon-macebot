package com.example.addon.modules;

import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.VaultBlockEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AutoVault extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Double> range = sg.add(new DoubleSetting.Builder()
        .name("range").description("Khoang cach toi da toi vault.")
        .defaultValue(4).min(2).sliderMax(5).build());
    private final Setting<Integer> lookDelay = sg.add(new IntSetting.Builder()
        .name("look-delay").description("So tick phai nhin vao vault truoc khi mo. 0 = mo ngay.")
        .defaultValue(0).min(0).sliderMax(20).build());
    private final Setting<Boolean> waitForItem = sg.add(new BoolSetting.Builder()
        .name("wait-for-item").description("Chi mo khi vat pham dang hien tren vault dung y ban.")
        .defaultValue(true).build());
    private final Setting<Boolean> wantHeavyCore = sg.add(new BoolSetting.Builder()
        .name("want-heavy-core").description("Mo khi vault dang hien Heavy Core.")
        .defaultValue(true).build());
    private final Setting<Boolean> wantWindBurst = sg.add(new BoolSetting.Builder()
        .name("want-wind-burst").description("Mo khi vault dang hien sach Wind Burst.")
        .defaultValue(true).build());
    private final Setting<List<Item>> extraItems = sg.add(new ItemListSetting.Builder()
        .name("extra-items").description("Cac vat pham khac cung se kich hoat mo vault.")
        .defaultValue(new ArrayList<>()).build());
    private final Setting<Boolean> notifyLoot = sg.add(new BoolSetting.Builder()
        .name("notify-loot").description("Bao len chat khi co heavy core hoac sach Wind Burst roi ra.")
        .defaultValue(true).build());

    private final Set<BlockPos> tried = new HashSet<>();
    private final Set<Integer> seenLoot = new HashSet<>();
    private int lookTicks, restoreTimer, prevSlot = -1, warnCooldown;
    private BlockPos lastLogged;
    private String lastShown = "";

    public AutoVault() {
        super(Categories.Combat, "auto-vault",
            "Tu mo vault bang trial key ngay khi heavy core hoac Wind Burst vua hien tren vault.");
    }

    @Override
    public void onActivate() {
        tried.clear(); seenLoot.clear();
        lookTicks = 0; restoreTimer = 0; prevSlot = -1;
        lastLogged = null; lastShown = "";
    }

    @Override
    public void onDeactivate() { restoreSlot(); }

    // Kiem tra moi tick
    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (warnCooldown > 0) warnCooldown--;
        if (restoreTimer > 0 && --restoreTimer == 0) restoreSlot();
        if (notifyLoot.get()) scanLoot(mc.player);
        update(true);
    }

    // Kiem tra moi khung hinh: phan ung som hon tick
    @EventHandler
    private void onRender(Render3DEvent event) {
        update(false);
    }

    private void update(boolean fromTick) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null || mc.currentScreen != null) return;

        HitResult hr = mc.crosshairTarget;
        if (!(hr instanceof BlockHitResult bhr) || hr.getType() != HitResult.Type.BLOCK) { disarm(); return; }

        BlockPos pos = bhr.getBlockPos();
        BlockState state = mc.world.getBlockState(pos);
        if (!state.isOf(Blocks.VAULT) || p.getEyePos().distanceTo(Vec3d.ofCenter(pos)) > range.get()) { disarm(); return; }
        if (tried.contains(pos)) return;

        // --- cam san key ngay khi nhin vao vault ---
        boolean ominous = state.get(Properties.OMINOUS);
        Item keyItem = ominous ? Items.OMINOUS_TRIAL_KEY : Items.TRIAL_KEY;
        int slot = hotbarOf(p, keyItem);
        if (slot == -1) {
            if (warnCooldown == 0) {
                error("Thieu " + (ominous ? "Ominous Trial Key" : "Trial Key") + " trong hotbar.");
                warnCooldown = 100;
            }
            return;
        }
        if (p.getInventory().getSelectedSlot() != slot) {
            if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(slot);
        }
        restoreTimer = 0;

        if (fromTick) lookTicks++;

        // --- loc theo vat pham dang hien ---
        if (waitForItem.get()) {
            ItemStack shown = displayItem(pos);
            String name = shown == null || shown.isEmpty() ? "(trong)" : shown.getItem().getName().getString();
            if (!pos.equals(lastLogged) || !name.equals(lastShown)) {
                lastLogged = pos; lastShown = name;
                info("Vault dang hien: " + name);
            }
            if (!isWanted(shown)) return;
        }

        if (lookTicks < lookDelay.get()) return;

        // --- mo ngay ---
        mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, bhr);
        p.swingHand(Hand.MAIN_HAND);
        tried.add(pos);
        lookTicks = 0;
        restoreTimer = 5;
    }

    private boolean isWanted(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        if (wantHeavyCore.get() && s.isOf(Items.HEAVY_CORE)) return true;
        if (wantWindBurst.get() && hasWindBurst(s)) return true;
        return extraItems.get().contains(s.getItem());
    }

    private boolean hasWindBurst(ItemStack s) {
        ItemEnchantmentsComponent c = s.get(DataComponentTypes.STORED_ENCHANTMENTS);
        if (c == null) c = s.get(DataComponentTypes.ENCHANTMENTS);
        if (c == null) return false;
        for (RegistryEntry<Enchantment> e : c.getEnchantments()) {
            if (e.matchesKey(Enchantments.WIND_BURST)) return true;
        }
        return false;
    }

    private ItemStack displayItem(BlockPos pos) {
        BlockEntity be = mc.world.getBlockEntity(pos);
        if (be instanceof VaultBlockEntity vbe) return vbe.getSharedData().getDisplayItem();
        return null;
    }

    private void disarm() {
        lookTicks = 0;
        if (prevSlot != -1 && restoreTimer == 0) restoreSlot();
    }

    private void scanLoot(ClientPlayerEntity p) {
        Box box = p.getBoundingBox().expand(6);
        for (Entity e : mc.world.getEntitiesByClass(ItemEntity.class, box, i -> true)) {
            if (!seenLoot.add(e.getId())) continue;
            ItemEntity ie = (ItemEntity) e;
            if (ie.getStack().isOf(Items.HEAVY_CORE)) info("Roi ra HEAVY CORE!");
            else if (hasWindBurst(ie.getStack())) info("Roi ra sach WIND BURST!");
        }
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }
}
