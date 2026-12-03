package net.elytraautopilot.waypoints;

import net.elytraautopilot.waypoints.integration.OpenWaypointsBridge;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Finds the waypoint provider. OpenWaypoints is optional, so its classes are
 * only touched when it is loaded.
 */
public final class WaypointSources {
    private static final boolean OPEN_WAYPOINTS = FabricLoader.getInstance().isModLoaded("openwaypoints");
    private static WaypointSource cached;

    private WaypointSources() {
    }

    /** The provider, or null if OpenWaypoints is not installed. */
    public static WaypointSource current() {
        if (!OPEN_WAYPOINTS) {
            return null;
        }
        if (cached == null) {
            cached = new OpenWaypointsBridge(); // only here is the OpenWaypoints API class loaded
        }
        return cached;
    }
}
