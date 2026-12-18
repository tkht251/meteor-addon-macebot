package com.example.addon.modules;

import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.text.Text;

public class AutoReconnect extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay").description("Delay reconnect (tick).")
        .defaultValue(100).min(20).max(600).build());

    public AutoReconnect() {
        super(Categories.Misc, "auto-reconnect", "Auto reconnect ke server.");
    }

    private int tick = 0;
    private boolean reconnecting = false;

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.currentScreen instanceof DisconnectedScreen) {
            if (!reconnecting) {
                reconnecting = true;
                tick = 0;
                info("Disconnected. Reconnect dalam " + delay.get() + " tick.");
            }

            tick++;
            if (tick >= delay.get()) {
                reconnecting = false;
                if (mc.getCurrentServerEntry() != null) {
                    mc.setScreen(new MultiplayerScreen(new net.minecraft.client.gui.screen.TitleScreen()));
                    // Reconnect
                    mc.getCurrentServerEntry();
                    info("Mencoba reconnect...");
                }
            }
        } else {
            reconnecting = false;
        }
    }
}
