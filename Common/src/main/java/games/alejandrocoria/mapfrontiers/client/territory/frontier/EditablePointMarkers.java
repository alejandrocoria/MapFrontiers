package games.alejandrocoria.mapfrontiers.client.territory.frontier;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.gui.ColorConstants;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.MarkerOverlaySlot;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.OverlayActivation;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.OverlayDisplayState;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.OverlayPublisher;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.OverlayRefreshResult;
import games.alejandrocoria.mapfrontiers.client.territory.overlay.ReconciledOverlayList;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.model.MapImage;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.List;

final class EditablePointMarkers {
    private static final int FRAME_COUNT = 4;
    private static final int FRAME_TICKS = 2;
    private static final int PAUSE_TICKS = 25;
    private static final int CYCLE_TICKS = FRAME_COUNT * FRAME_TICKS + PAUSE_TICKS;
    private static final int DISPLAY_ORDER = 102; // Above Path point markers and their highlights.
    private static final String LAYER_NAME = "editable-points";
    private static final OverlayActivation ACTIVATION = OverlayActivation.of(Context.UI.Fullscreen, Context.MapType.values());

    private final Frame[] frames = new Frame[FRAME_COUNT];
    private final OverlayDisplayState displayState;
    private int animationTick;
    private int activeFrame;

    EditablePointMarkers(OverlayPublisher publisher, ResourceKey<Level> dimension, int displaySize) {
        displayState = new OverlayDisplayState(dimension, ACTIVATION, 0, 0, DISPLAY_ORDER,
                null, null, null, null, null, null);
        for (int index = 0; index < frames.length; ++index) {
            MapImage image = new MapImage(
                    ResourceLocation.fromNamespaceAndPath(MapFrontiers.MODID, "textures/markers/editable/" + index + ".png"),
                    0, 0, MarkerImageConstants.TEXTURE_SIZE, MarkerImageConstants.TEXTURE_SIZE,
                    ColorConstants.TEXTURE_TINT_NONE, index == 0 ? 1.f : 0.f);
            MarkerImageConstants.applyDisplaySize(image, displaySize);
            frames[index] = new Frame(image,
                    new ReconciledOverlayList<>(() -> new MarkerOverlaySlot(MapFrontiers.MODID, publisher)));
        }
    }

    void tick() {
        animationTick = (animationTick + 1) % CYCLE_TICKS;
        int frame = animationTick / FRAME_TICKS;
        setActiveFrame(frame < FRAME_COUNT ? frame : -1);
    }

    void reconcile(List<BlockPos> points, int selectedIndex) {
        OverlayRefreshResult result = new OverlayRefreshResult();
        for (Frame frame : frames) {
            ReconciledOverlayList<MarkerOverlaySlot> markers = frame.markers();
            markers.beginReconcile();
            for (int index = 0; index < points.size(); ++index) {
                MarkerOverlaySlot slot = markers.acquire();
                if (index == selectedIndex) {
                    slot.reconcileVisibility(false, result, LAYER_NAME);
                } else {
                    slot.reconcile(points.get(index), frame.image(), frame.image(), displayState,
                            true, result, LAYER_NAME);
                }
            }
            markers.finishReconcile(result, LAYER_NAME);
        }
        logFailures(result);
    }

    void setDisplaySize(int displaySize) {
        for (Frame frame : frames) {
            MarkerImageConstants.applyDisplaySize(frame.image(), displaySize);
        }
    }

    void clear() {
        setActiveFrame(-1);
        OverlayRefreshResult result = new OverlayRefreshResult();
        for (Frame frame : frames) {
            frame.markers().clear(result, LAYER_NAME);
        }
        logFailures(result);
    }

    private void setActiveFrame(int frame) {
        if (frame == activeFrame) {
            return;
        }
        if (activeFrame >= 0) {
            frames[activeFrame].image().setOpacity(0.f);
        }
        activeFrame = frame;
        if (activeFrame >= 0) {
            frames[activeFrame].image().setOpacity(1.f);
        }
    }

    private static void logFailures(OverlayRefreshResult result) {
        if (result.hasFailures()) {
            MapFrontiers.LOGGER.error("Failed to update editable point markers: {}",
                    result.getFailureSummaries(), result.getFirstFailure());
        }
    }

    private record Frame(MapImage image, ReconciledOverlayList<MarkerOverlaySlot> markers) {
    }
}
