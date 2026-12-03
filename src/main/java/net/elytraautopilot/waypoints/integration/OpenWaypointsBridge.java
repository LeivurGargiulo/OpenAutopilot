package net.elytraautopilot.waypoints.integration;

import dev.leivur.openwaypoints.api.OpenWaypointsApi;
import net.elytraautopilot.waypoints.WaypointSource;

import java.util.List;
import java.util.Optional;

/**
 * The only class that references the OpenWaypoints API. Never load it unless
 * OpenWaypoints is installed.
 */
public final class OpenWaypointsBridge implements WaypointSource {
    @Override
    public List<Target> list() {
        return OpenWaypointsApi.flyable().stream().map(p -> new Target(p.name(), p.x(), p.z())).toList();
    }

    @Override
    public Optional<Target> find(String name) {
        return OpenWaypointsApi.find(name).map(p -> new Target(p.name(), p.x(), p.z()));
    }

    @Override
    public String dimensionOfOther(String name) {
        return OpenWaypointsApi.dimensionOfOther(name);
    }
}
