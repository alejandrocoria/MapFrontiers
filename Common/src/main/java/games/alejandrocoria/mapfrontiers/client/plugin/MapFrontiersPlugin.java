package games.alejandrocoria.mapfrontiers.client.plugin;

import com.mojang.blaze3d.platform.InputConstants;
import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.MapFrontiersClient;
import games.alejandrocoria.mapfrontiers.client.event.ClientGlobalEvents;
import games.alejandrocoria.mapfrontiers.client.gui.FullscreenMap;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.event.FullscreenMapEvent;
import journeymap.api.v2.client.fullscreen.ModPopupMenu;
import journeymap.api.v2.client.fullscreen.ThemeButtonDisplay;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.Context;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.ClientEventRegistry;
import journeymap.api.v2.common.event.FullscreenEventRegistry;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
@JourneyMapPlugin(apiVersion = "2.0.0-SNAPSHOT")
public class MapFrontiersPlugin implements IClientPlugin {
    private static FullscreenMap fullscreenMap;

    @Override
    public void initialize(final IClientAPI jmAPI) {
        MapFrontiersClient.setJmAPI(jmAPI);

        FullscreenEventRegistry.FULLSCREEN_MAP_CLICK_EVENT.subscribe(MapFrontiers.MODID, (clickEvent) -> {
            if (fullscreenMap == null) {
                return;
            }

            FullscreenMapEvent.Stage relevantStage;
            if (clickEvent.getButton() == InputConstants.MOUSE_BUTTON_RIGHT) {
                relevantStage = FullscreenMapEvent.Stage.PRE;
            } else {
                relevantStage = FullscreenMapEvent.Stage.POST;
            }
            if (clickEvent.getStage() == relevantStage) {
                boolean cancel = fullscreenMap.mapClicked(clickEvent.dimension, clickEvent.getLocation(), clickEvent.getButton());
                if (cancel) {
                    clickEvent.cancel();
                }
            }
        });

        FullscreenEventRegistry.FULLSCREEN_MAP_DRAG_EVENT.subscribe(MapFrontiers.MODID, (mouseDraggedEvent) -> {
            if (fullscreenMap == null) {
                return;
            }

            if (mouseDraggedEvent.getStage() == FullscreenMapEvent.Stage.PRE) {
                boolean cancel = fullscreenMap.mapDragged(mouseDraggedEvent.dimension, mouseDraggedEvent.getLocation());
                if (cancel) {
                    mouseDraggedEvent.cancel();
                }
            }
        });

        FullscreenEventRegistry.FULLSCREEN_MAP_MOVE_EVENT.subscribe(MapFrontiers.MODID, (mouseMoveEvent) -> {
            if (fullscreenMap == null) {
                return;
            }

            fullscreenMap.mouseMoved(mouseMoveEvent.dimension, mouseMoveEvent.getLocation());
        });

        ClientEventRegistry.DISPLAY_UPDATE_EVENT.subscribe(MapFrontiers.MODID, (displayUpdateEvent) -> {
            if (fullscreenMap == null || !MapFrontiersClient.hasActiveTerritorySession()) {
                return;
            }

            if (displayUpdateEvent.uiState.ui == Context.UI.Fullscreen) {
                if (displayUpdateEvent.uiState.active) {
                    fullscreenMap.updateButtons();
                } else {
                    UIState current = jmAPI.getUIState(Context.UI.Fullscreen);
                    if (current != null && current.active) {
                        return;
                    }

                    FullscreenMap closingMap = fullscreenMap;
                    fullscreenMap = null;
                    try {
                        closingMap.stopEditing();
                    } finally {
                        closingMap.close();
                    }
                }
            }
        });

        FullscreenEventRegistry.ADDON_BUTTON_DISPLAY_EVENT.subscribe(MapFrontiers.MODID, (addonButtonDisplayEvent) -> {
            ThemeButtonDisplay buttonDisplay = addonButtonDisplayEvent.getThemeButtonDisplay();
            ClientGlobalEvents.postAddonButtonDisplayEvent(buttonDisplay);
        });

        FullscreenEventRegistry.FULLSCREEN_POPUP_MENU_EVENT.subscribe(MapFrontiers.MODID, (fullscreenPopupMenuEvent) -> {
            ModPopupMenu popupMenu = fullscreenPopupMenuEvent.getPopupMenu();
            ClientGlobalEvents.postFullscreenPopupMenuEvent(popupMenu);
        });

        ClientGlobalEvents.subscribeAddonButtonDisplayEvent(MapFrontiersPlugin.class, (buttonDisplay) -> {
            if (!MapFrontiersClient.hasActiveTerritorySession()) {
                return;
            }

            if (fullscreenMap == null) {
                fullscreenMap = new FullscreenMap(jmAPI);
            }

            fullscreenMap.addButtons(buttonDisplay);
        });

        ClientGlobalEvents.subscribeFullscreenPopupMenuEvent(MapFrontiersPlugin.class, popupMenu -> {
            if (fullscreenMap != null) {
                fullscreenMap.addPopupMenu(popupMenu);
            }
        });
    }

    @Override
    public String getModId() {
        return MapFrontiers.MODID;
    }

    public static boolean isEditing() {
        return fullscreenMap != null && (fullscreenMap.isEditingVertices() || fullscreenMap.isEditingPaths() || fullscreenMap.isEditingChunks());
    }

    public static void closeSession() {
        FullscreenMap closingMap = fullscreenMap;
        fullscreenMap = null;
        if (closingMap != null) {
            closingMap.closeForDisconnect();
        }
    }
}
