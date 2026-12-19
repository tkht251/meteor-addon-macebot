package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.vehicle.TntMinecartEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class TntCartModule extends Module {
    public enum IgniteMethod { FlintAndSteel, FlameArrow }

    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Integer> amount = sg.add(new IntSetting.Builder()
        .name("amount").description("So TNT cart muon dat.").defaultValue(10).min(1).sliderMax(64).build());
    private final Setting<Boolean> autoIgnite = sg.add(new BoolSetting.Builder()
        .name("auto-ignite").description("Tu mo hoa sau khi dat.").defaultValue(true).build());
    private final Setting<IgniteMethod> igniteMethod = sg.add(new EnumSetting.Builder<IgniteMethod>()
        .name("ignite-method").description("Flint and Steel: cham truc tiep. Flame Arrow: ban cung co Flame.")
        .defaultValue(IgniteMethod.FlintAndSteel).build());
    private final Setting<Boolean> autoRail = sg.add(new BoolSetting.Builder()
        .name("auto-rail").description("Tu dat duong ray xuong chan neu chua co.").defaultValue(true).build());

    private int placed, prevSlot = -1, cooldown, drawTicks;
    private boolean waitingIgnite, drawing;
    private float pitch;

    public TntCartModule() {
        super(AddonTemplate.TOOLS_CATEGORY, "tnt-cart",
            "Tu dat duong ray (neu thieu), dat TNT minecart va mo hoa bang flint and steel hoac cung lua.");
    }

    @Override
    public void onActivate() { placed = 0; prevSlot = -1; waitingIgnite = false; drawing = false; drawTicks = 0; pitch = 0; }

    @Override
    public void onDeactivate() {
        if (drawing) mc.options.useKey.setPressed(false);
        restoreSlot();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.currentScreen != null) return;
        if (cooldown > 0) { cooldown--; return; }

        if (placed >= amount.get()) { info("Da dat " + placed + " TNT cart."); toggle(); return; }
        if (waitingIgnite) { igniteNearest(p); return; }

        pitch = Math.min(90f, pitch + 25f);
        p.setPitch(pitch);
        if (pitch < 85f) return;

        BlockPos below = rayDown(p);
        if (below == null) { if (cooldown == 0) info("Khong thay mat dat ben duoi."); cooldown = 20; return; }

        boolean isRail = mc.world.getBlockState(below).getBlock().getTranslationKey().contains("rail");

        if (!isRail) {
            if (!autoRail.get()) { error("Duoi chan khong phai duong ray. Bat auto-rail hoac tu dat ray."); toggle(); return; }
            int railSlot = hotbarOf(p, Items.RAIL);
            if (railSlot == -1) { error("Thieu Rail trong hotbar de tu dat."); toggle(); return; }

            BlockPos ground = below.down();
            if (!mc.world.getBlockState(ground).isSolidBlock(mc.world, ground)) {
                error("Khong co mat dat chac chan de dat ray."); toggle(); return;
            }
            if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(railSlot);
            Vec3d hitPos = Vec3d.ofCenter(ground).add(0, 0.5, 0);
            mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
                new BlockHitResult(hitPos, Direction.UP, ground, false));
            cooldown = 4;
            return;
        }

        int slot = hotbarOf(p, Items.TNT_MINECART);
        if (slot == -1) { error("Thieu TNT Minecart trong hotbar."); toggle(); return; }
        if (prevSlot == -1) prevSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);

        Vec3d hitPos = Vec3d.ofCenter(below).add(0, 0.5, 0);
        mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
            new BlockHitResult(hitPos, Direction.UP, below, false));
        placed++;
        cooldown = 4;
        if (autoIgnite.get()) waitingIgnite = true;
    }

    private BlockPos rayDown(ClientPlayerEntity p) {
        Vec3d from = p.getEyePos();
        Vec3d to = from.add(0, -5, 0);
        BlockHitResult r = mc.world.raycast(new RaycastContext(from, to,
            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        return r.getType() == HitResult.Type.BLOCK ? r.getBlockPos() : null;
    }

    private void igniteNearest(ClientPlayerEntity p) {
        var carts = mc.world.getEntitiesByClass(TntMinecartEntity.class, p.getBoundingBox().expand(8), c -> true);
        if (carts.isEmpty()) { waitingIgnite = false; drawing = false; return; }
        var cart = carts.get(carts.size() - 1);

        Vec3d d = new Vec3d(cart.getX(), cart.getY(), cart.getZ()).subtract(p.getEyePos());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYaw((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90f));
        p.setPitch(MathHelper.clamp((float) -Math.toDegrees(Math.atan2(d.y, flat)), -90f, 90f));

        if (igniteMethod.get() == IgniteMethod.FlintAndSteel) {
            int slot = hotbarOf(p, Items.FLINT_AND_STEEL);
            if (slot == -1) { error("Thieu Flint and Steel trong hotbar."); waitingIgnite = false; return; }
            if (p.getInventory().getSelectedSlot() != slot) p.getInventory().setSelectedSlot(slot);
            if (p.getEyePos().distanceTo(new Vec3d(cart.getX(), cart.getY(), cart.getZ())) <= 4) {
                mc.interactionManager.interactEntity(p, cart, Hand.MAIN_HAND);
                finishIgnite();
            }
            return;
        }

        // --- Flame Arrow ---
        int bowSlot = hotbarOf(p, Items.BOW);
        int arrowSlot = hotbarOfArrow(p);
        if (bowSlot == -1) { error("Thieu Bow trong hotbar."); waitingIgnite = false; return; }
        if (arrowSlot == -1) { error("Thieu Arrow trong hotbar (de bow ban duoc)."); waitingIgnite = false; return; }
        if (!hasFlame(p.getInventory().getStack(bowSlot))) {
            error("Bow khong co enchant Flame, khong the mo hoa qua mui ten.");
            waitingIgnite = false;
            return;
        }

        if (p.getInventory().getSelectedSlot() != bowSlot) { p.getInventory().setSelectedSlot(bowSlot); return; }
        double dist = p.getEyePos().distanceTo(new Vec3d(cart.getX(), cart.getY(), cart.getZ()));
        if (dist > 20) { waitingIgnite = false; return; }

        if (!drawing) { mc.options.useKey.setPressed(true); drawing = true; drawTicks = 0; return; }

        drawTicks++;
        if (drawTicks >= 20) {             // keo day du manh (~1 giay)
            mc.options.useKey.setPressed(false);
            drawing = false;
            finishIgnite();
        }
    }

    private void finishIgnite() {
        waitingIgnite = false;
        cooldown = 6;
        pitch = 0;
    }

    private boolean hasFlame(ItemStack s) {
        ItemEnchantmentsComponent c = s.get(DataComponentTypes.ENCHANTMENTS);
        if (c == null) return false;
        for (RegistryEntry<Enchantment> e : c.getEnchantments()) if (e.matchesKey(Enchantments.FLAME)) return true;
        return false;
    }

    private int hotbarOf(ClientPlayerEntity p, Item item) {
        for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }

    private int hotbarOfArrow(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            String path = net.minecraft.registry.Registries.ITEM.getId(p.getInventory().getStack(i).getItem()).getPath();
            if (path.endsWith("arrow")) return i;
        }
        return -1;
    }

    private void restoreSlot() {
        if (prevSlot != -1 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }
}
