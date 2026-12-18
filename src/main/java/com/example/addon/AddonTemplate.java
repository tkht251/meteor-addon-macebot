package com.example.addon;

import com.example.addon.modules.*;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        LOG.info("Initializing Full Arsenal Addon");

        // PvP
        Modules.get().add(new KillAura());
        Modules.get().add(new AutoCrystal());
        Modules.get().add(new Surround());
        Modules.get().add(new AutoTotem());
        Modules.get().add(new Velocity());

        // Server / Anti-Packet-Kick
        Modules.get().add(new PacketKickFix());
        Modules.get().add(new AntiPacketKick());
        Modules.get().add(new ServerCrasher());

        // Dupe
        Modules.get().add(new DupeHelper());

        // TNT Cart
        Modules.get().add(new TntCart());

        // Base Finder
        Modules.get().add(new BaseFinder());

        // SMP QoL
        Modules.get().add(new AutoFarm());
        Modules.get().add(new AutoEat());
        Modules.get().add(new AutoReconnect());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(Categories.Combat);
        Modules.registerCategory(Categories.Movement);
        Modules.registerCategory(Categories.Misc);
    }

    @Override
    public String getPackage() {
        return "com.example.addon";
    }
}
