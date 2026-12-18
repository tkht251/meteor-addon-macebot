package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.vehicle.TntMinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class TntCartModule extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Integer> amount = sg.add(new IntSetting.Builder()
        .name("amount").defaultValue(10).min(1).sliderMax(64).build());
    private final Setting<Boolean> autoIgnite = sg.add(new BoolSetting.Builder()
        .name("auto-ignite").defaultValue(true).build());

    private int placed, prevSlot = -1, cooldown;
    private boolean waitingIgnite;

    public TntCartModule() {
        super(AddonTemplate.TOOLS_CATEGORY, "tnt-cart", "Tu dat TNT minecart len duong ray va mo hoa, dung tuong tac that.");
    }

    @Override
    public void onActivate() { placed = 0; prevSlot = -1; waitingIgnite = false; }

    @Override
    public void onDeactivate() { restoreSlot(); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;
        if (cooldown > 0) { cooldown--; return; }

        if (placed >= amount.get()) { info("Da dat " + placed + " TNT cart."); toggle(); return; }

        if (waitingIgnite) { igniteNearest(p); return; }

        int slot = hotbarOf(p, Items.TNT_MINECART);
        if (slot == -1) { error("Thieu TNT Minecart trong hotbar."); toggle(); return; }
        if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);

        p.setPitch(90f);
        HitResult hr = mc.crosshairTarget;
        if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK
            && mc.world.getBlockState(bhr.getBlockPos()).getBlock().getTranslationKey().contains("rail")
            && p.getEyePos().distanceTo(bhr.getPos()) <= 4.5) {
            mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, bhr);
            placed++;
            cooldown = 4;
            if (autoIgnite.get()) waitingIgnite = true;
        }
    }

    private void igniteNearest(ClientPlayerEntity p) {
        int slot = hotbarOf(p, Items.FLINT_AND_STEEL);
        if (slot == -1) { waitingIgnite = false; return; }

        var carts = mc.world.getEntitiesByClass(TntMinecartEntity.class, p.getBoundingBox().expand(5), c -> true);
        if (carts.isEmpty()) { waitingIgnite = false; return; }
        var cart = carts.get(carts.size() - 1);

        Vec3d d = new Vec3d(cart.getX(), cart.getY(), cart.getZ()).subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f));
        p.setPitch(MathHelper.clamp((float) -Math.toDegrees(Math.atan2(d.y, flat)), -90f, 90f));

        if (p.getInventory().getSelectedSlot() != slot) p.getInventory().setSelectedSlot(slot);
        if (p.getEyePos().distanceTo(new Vec3d(cart.getX(), cart.getY(), cart.getZ())) <= 4) {
            mc.interactionManager.interactEntity(p, cart, Hand.MAIN_HAND);
            waitingIgnite = false;
            cooldown = 4;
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
