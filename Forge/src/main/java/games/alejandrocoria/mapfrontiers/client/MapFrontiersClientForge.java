package games.alejandrocoria.mapfrontiers.client;

import com.mojang.blaze3d.platform.InputConstants;
import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.MapFrontiersForge;
import games.alejandrocoria.mapfrontiers.client.command.ClientCommandAccept;
import games.alejandrocoria.mapfrontiers.client.command.ClientCommandPacketDebug;
import games.alejandrocoria.mapfrontiers.client.event.ClientGlobalEvents;
import games.alejandrocoria.mapfrontiers.client.network.ClientPacketDelivery;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class MapFrontiersClientForge extends MapFrontiersClient {
    public static void onClientSetup(FMLClientSetupEvent event) {
        init();

        MapFrontiersForge.LOGGER.info("Forge clientSetup done");
    }

    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        Minecraft client = Minecraft.getInstance();
        if (event.getEntity() == client.player) {
            Player player = (Player) event.getEntity();
            ClientGlobalEvents.postPlayerTickEvent(client, player);
        }
    }

    public static void onClientTickPre(TickEvent.ClientTickEvent.Pre event) {
        ClientGlobalEvents.postClientTickEvent(Minecraft.getInstance());
    }

    public static void onAddGuiOverlayLayers(AddGuiOverlayLayersEvent event) {
        event.getLayeredDraw().add(Identifier.fromNamespaceAndPath(MapFrontiers.MODID, "hud"),
                (graphics, delta) -> ClientGlobalEvents.postHudRenderEvent(graphics));
    }

    public static void onClientConnectedToServer(ClientPlayerNetworkEvent.LoggingIn event) {
        ClientGlobalEvents.postClientConnectedEvent(event.getConnection());
    }

    public static void onClientDisconnectedFromServer(ClientPlayerNetworkEvent.LoggingOut event) {
        Connection connection = event.getConnection();
        if (connection != null) {
            ClientGlobalEvents.postClientDisconnectedEvent(connection);
        }
    }

    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == InputConstants.RELEASE) {
            ClientGlobalEvents.postMouseReleaseEvent(event.getButton());
        }
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        openSettingsKey = new KeyMapping("mapfrontiers.key.open_settings", KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, MapFrontiersClient.registerKeyMappingCategory(), 0);
        event.register(openSettingsKey);
    }

    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        ClientCommandAccept.register(event.getDispatcher());
        if (ClientPacketDelivery.isDebugEnabled()) {
            ClientCommandPacketDebug.register(event.getDispatcher());
        }
    }

    public static boolean onClientChat(ClientChatReceivedEvent event) {
        return ChatFrontiers.receiveFrontierFromChat(event.getMessage(), event.getSender());
    }
}
