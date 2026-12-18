package com.example.addon;

import com.example.addon.modules.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import com.example.addon.commands.CommandExample;
import com.example.addon.hud.HudExample;
import com.example.addon.modules.AutoCombat;
import com.example.addon.modules.AutoMace;
import com.example.addon.modules.AutoVault;
import com.example.addon.modules.BaseFinder;
import com.example.addon.modules.DuelBot;
import com.example.addon.modules.MaceElytraBot;
import com.example.addon.modules.PvPModule;
import com.example.addon.modules.SmpModule;
import com.example.addon.modules.TntCartModule;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    
    public static final Category CATEGORY = Categories.Combat;
    public static final Category TOOLS_CATEGORY = new Category("PvP Tools");
    public static final HudGroup HUD_GROUP = new HudGroup("Example");

    @Override
    public void onInitialize() {
        LOG.info("Initializing Meteor Addon Template");

        // Modules trong Combat (dung Categories.Combat co san, khai bao ngay trong tung file)
        Modules.get().add(new MaceElytraBot());
        Modules.get().add(new DuelBot());
        Modules.get().add(new AutoCombat());
        Modules.get().add(new AutoVault());
        Modules.get().add(new AutoMace());

        // Modules rieng trong cot "PvP Tools"
        Modules.get().add(new PvPModule());
        Modules.get().add(new BaseFinder());
        Modules.get().add(new TntCartModule());
        Modules.get().add(new SmpModule());
        Modules.get().add(new KillAura());
        Modules.get().add(new AutoCrystal());
        Modules.get().add(new Surround());
        Modules.get().add(new AutoTotem());
        Modules.get().add(new Velocity());
        Modules.get().add(new PacketKickFix());
        Modules.get().add(new AntiPacketKick());
        Modules.get().add(new ServerCrasher());
        Modules.get().add(new DupeHelper());
        Modules.get().add(new TntCart());
        Modules.get().add(new BaseFinder());
        Modules.get().add(new AutoFarm());
        Modules.get().add(new AutoEat());
        Modules.get().add(new AutoReconnect());

        // Commands
        Commands.add(new CommandExample());

        // HUD
        Hud.get().register(HudExample.INFO);
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(TOOLS_CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.example.addon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("MeteorDevelopment", "meteor-addon-template");
    }
}
