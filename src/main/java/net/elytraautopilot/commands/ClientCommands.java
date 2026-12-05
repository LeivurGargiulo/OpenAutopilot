package net.elytraautopilot.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.elytraautopilot.ElytraAutoPilot;
import net.elytraautopilot.config.ModConfig;
import net.elytraautopilot.input.FlightInputController;
import net.elytraautopilot.strategy.FlightMode;
import net.elytraautopilot.utils.FreeCameraState;
import net.elytraautopilot.waypoints.WaypointResolver;
import net.elytraautopilot.waypoints.WaypointSources;
import net.elytraautopilot.waypoints.WaypointSuggestionProvider;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * All commands live under {@code /autopilot}:
 * <ul>
 * <li>{@code /autopilot flyto <waypoint | X Z>}</li>
 * <li>{@code /autopilot takeoff [waypoint | X Z]}</li>
 * <li>{@code /autopilot land}</li>
 * <li>{@code /autopilot mode <saving|fast>}</li>
 * </ul>
 * Waypoint names come from OpenWaypoints (optional); coordinates always work.
 */
public class ClientCommands {
    private static final int MAX_COORD = 2000000000;

    public static void register(Minecraft minecraftClient) {
        ClientCommandRegistrationCallback.EVENT
                .register((dispatcher,
                        registryAccess) -> dispatcher.register(literal("autopilot")
                                .then(literal("flyto")
                                        .then(argument("Name", StringArgumentType.string())
                                                .suggests(new WaypointSuggestionProvider()).executes(
                                                        context -> withWaypoint(minecraftClient, context,
                                                                (x, z) -> startFlyTo(minecraftClient,
                                                                        context.getSource(), x, z))))
                                        .then(argument("X", IntegerArgumentType.integer(-MAX_COORD, MAX_COORD))
                                                .then(argument("Z", IntegerArgumentType.integer(-MAX_COORD, MAX_COORD))
                                                        .executes(context -> startFlyTo(minecraftClient,
                                                                context.getSource(),
                                                                IntegerArgumentType.getInteger(context, "X"),
                                                                IntegerArgumentType.getInteger(context, "Z"))))))
                                .then(literal("takeoff")
                                        .then(argument("Name",
                                                StringArgumentType.string())
                                                .suggests(new WaypointSuggestionProvider()).executes(
                                                        context -> withWaypoint(
                                                                minecraftClient, context,
                                                                (x, z) -> startTakeoff(x, z))))
                                        .then(argument("X", IntegerArgumentType.integer(-MAX_COORD, MAX_COORD))
                                                .then(argument("Z", IntegerArgumentType.integer(-MAX_COORD, MAX_COORD))
                                                        .executes(context -> startTakeoff(
                                                                IntegerArgumentType.getInteger(context, "X"),
                                                                IntegerArgumentType.getInteger(context, "Z")))))
                                        .executes(context -> { // Without a destination
                                            ElytraAutoPilot.takeoff();
                                            return 1;
                                        }))
                                .then(literal("mode")
                                        .then(literal("saving").executes(
                                                context -> setMode(minecraftClient, FlightMode.FIREWORK_SAVING)))
                                        .then(literal("fast")
                                                .executes(context -> setMode(minecraftClient, FlightMode.FAST_TRAVEL))))
                                .then(literal("stop").executes(context -> {
                                    ElytraAutoPilot.stop();
                                    return 1;
                                })).then(literal("land").executes(context -> land(minecraftClient)))));
    }

    private interface Destination {
        int go(int x, int z);
    }

    /**
     * Resolves the typed waypoint name through OpenWaypoints and runs
     * {@code action} on its X/Z.
     */
    private static int withWaypoint(Minecraft minecraftClient, CommandContext<FabricClientCommandSource> context,
            Destination action) {
        LocalPlayer player = minecraftClient.player;
        if (player == null)
            return 0;

        String name = StringArgumentType.getString(context, "Name");
        WaypointResolver.Result result = WaypointResolver.resolve(WaypointSources.current(), name);
        switch (result.status()) {
            case FOUND :
                return action.go(result.x(), result.z());
            case OTHER_DIMENSION :
                player.sendOverlayMessage(
                        Component
                                .translatable("text.elytraautopilot.waypoint.otherDimension", name,
                                        WaypointResolver.prettyDimension(result.dimension()))
                                .withStyle(ChatFormatting.RED));
                return 0;
            case NO_PROVIDER :
                player.sendOverlayMessage(Component.translatable("text.elytraautopilot.waypoint.needsOpenWaypoints")
                        .withStyle(ChatFormatting.RED));
                return 0;
            default :
                player.sendOverlayMessage(Component.translatable("text.elytraautopilot.waypoint.notFound", name)
                        .withStyle(ChatFormatting.RED));
                return 0;
        }
    }

    private static int startFlyTo(Minecraft minecraftClient, FabricClientCommandSource source, int x, int z) {
        return flyToNow(minecraftClient, x, z, false) ? 1 : 0;
    }

    private static int startTakeoff(int x, int z) {
        takeoffToNow(x, z, false);
        return 1;
    }

    /**
     * Starts the fly-to autopilot toward X/Z. Needs the player to be flying
     * already, high enough.
     *
     * @param landAtDestination
     *            land on arrival even if Auto Landing is off in the config
     * @return false (after telling the player why) if it could not start
     */
    public static boolean flyToNow(Minecraft minecraftClient, int x, int z, boolean landAtDestination) {
        LocalPlayer player = minecraftClient.player;
        if (player == null)
            return false;

        if (!player.isFallFlying()) {
            player.sendOverlayMessage(Component.translatable("text.elytraautopilot.flytoFail.flyingRequired")
                    .withStyle(ChatFormatting.RED));
            return false;
        }
        if (ElytraAutoPilot.groundheight <= ModConfig.INSTANCE.minHeight) {
            player.sendOverlayMessage(
                    Component.translatable("text.elytraautopilot.autoFlightFail.tooLow").withStyle(ChatFormatting.RED));
            return false;
        }

        ElytraAutoPilot.landAtDestination = landAtDestination;
        ElytraAutoPilot.autoFlight = true;
        ElytraAutoPilot.argXpos = x;
        ElytraAutoPilot.argZpos = z;
        ElytraAutoPilot.isflytoActive = true;
        ElytraAutoPilot.pitchMod = 3f;
        FreeCameraState.init();

        player.sendOverlayMessage(
                Component.translatable("text.elytraautopilot.flyto", x, z).withStyle(ChatFormatting.GREEN));
        return true;
    }

    /**
     * Takes off (with the usual elytra / firework / sky checks), then chains the
     * fly-to toward X/Z.
     */
    public static void takeoffToNow(int x, int z, boolean landAtDestination) {
        ElytraAutoPilot.landAtDestination = landAtDestination;
        ElytraAutoPilot.argXpos = x;
        ElytraAutoPilot.argZpos = z;
        ElytraAutoPilot.isChained = true; // Chains fly-to command
        ElytraAutoPilot.takeoff();
        if (!ElytraAutoPilot.isBusy()) {
            // The take-off was refused (no fireworks, no elytra...): do not leave the chain
            // armed for the next take-off.
            ElytraAutoPilot.isChained = false;
            ElytraAutoPilot.landAtDestination = false;
        }
    }

    private static int setMode(Minecraft minecraftClient, FlightMode mode) {
        ModConfig.INSTANCE.flightMode = mode;
        ElytraAutoPilot.fastTravelFallback = false;
        ModConfig.INSTANCE.saveConfig(ModConfig.CONFIG_FILE.toFile());
        if (minecraftClient.player != null) {
            minecraftClient.player
                    .sendOverlayMessage(
                            Component
                                    .translatable("text.elytraautopilot.mode.set",
                                            Component.translatable(mode == FlightMode.FAST_TRAVEL
                                                    ? "text.elytraautopilot.mode.fast"
                                                    : "text.elytraautopilot.mode.saving"))
                                    .withStyle(ChatFormatting.GREEN));
        }
        return 1;
    }

    private static int land(Minecraft minecraftClient) {
        if (!ElytraAutoPilot.autoFlight)
            return 0;
        LocalPlayer player = minecraftClient.player;
        if (player == null)
            return 0;
        player.sendOverlayMessage(
                Component.translatable("text.elytraautopilot.landing").withStyle(ChatFormatting.BLUE));
        SoundEvent soundEvent = SoundEvent
                .createVariableRangeEvent(Identifier.parse(ModConfig.INSTANCE.playSoundOnLanding));
        player.playSound(soundEvent, 1.3f, 1f);
        FlightInputController.reset();
        ElytraAutoPilot.forceLand = true;
        return 1;
    }
}
