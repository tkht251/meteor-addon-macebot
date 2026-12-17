package com.example.addon;

import com.example.addon.modules.WaterDrop;
import com.example.addon.modules.AutoMace;
import com.example.addon.modules.PlayerRadar;
import com.example.addon.modules.AutoVault;
import com.example.addon.commands.CommandExample;
import com.example.addon.hud.HudExample;
import com.example.addon.modules.AutoCombat;
import com.example.addon.modules.DuelBot;
import com.example.addon.modules.MaceElytraBot;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = Categories.Combat;
    public static final HudGroup HUD_GROUP = new HudGroup("Example");

    @Override
    public void onInitialize() {
        LOG.info("Initializing Meteor Addon Template");

        // Modules (tat ca nam trong Combat)
        Modules.get().add(new WaterDrop());
        Modules.get().add(new AutoMace());
        Modules.get().add(new PlayerRadar());
        Modules.get().add(new AutoVault());
        Modules.get().add(new MaceElytraBot());
        Modules.get().add(new DuelBot());
        Modules.get().add(new AutoCombat());

        // Commands
        Commands.add(new CommandExample());

        // HUD
        Hud.get().register(HudExample.INFO);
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
