package net.elytraautopilot.waypoints.integration;

import dev.leivur.openwaypoints.api.FlightController;
import net.elytraautopilot.ElytraAutoPilot;
import net.elytraautopilot.commands.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Lets OpenWaypoints start and stop flights (entrypoint
 * {@code openwaypoints:flight}). Only OpenWaypoints instantiates it, so this
 * class is never loaded when OpenWaypoints is not installed.
 */
public final class OpenWaypointsFlight implements FlightController {
    @Override
    public void flyTo(String name, int x, int z) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null)
            return;
        if (player.isFallFlying()) {
            ClientCommands.flyToNow(Minecraft.getInstance(), x, z, true);
        } else {
            ClientCommands.takeoffToNow(x, z, true);
        }
    }

    @Override
    public boolean isActive() {
        return ElytraAutoPilot.isBusy();
    }

    @Override
    public void stop() {
        ElytraAutoPilot.stop();
    }
}
