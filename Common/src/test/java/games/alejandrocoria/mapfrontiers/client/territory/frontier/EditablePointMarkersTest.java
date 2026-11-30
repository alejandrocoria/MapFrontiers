package games.alejandrocoria.mapfrontiers.client.territory.frontier;

import games.alejandrocoria.mapfrontiers.client.territory.overlay.FakeOverlayPublisher;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.display.MarkerOverlay;
import journeymap.api.v2.client.model.MapImage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditablePointMarkersTest {
    private static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.withDefaultNamespace("overworld"));
    private static final BlockPos FIRST = new BlockPos(1, 70, 2);
    private static final BlockPos SECOND = new BlockPos(3, 70, 4);

    @Test
    void tick_cyclesSharedFramesAndPausesWithoutPublishingOverlays() {
        FakeOverlayPublisher publisher = new FakeOverlayPublisher();
        EditablePointMarkers markers = new EditablePointMarkers(publisher, DIMENSION, 24);
        markers.reconcile(List.of(FIRST, SECOND), -1);

        assertEquals(8, publisher.operations().size());
        List<MapImage> images = publisher.operations().stream()
                .map(operation -> ((MarkerOverlay) operation.overlay()).getIcon()).toList();
        assertSame(images.get(0), images.get(1));
        assertSame(images.get(2), images.get(3));
        assertSame(images.get(4), images.get(5));
        assertSame(images.get(6), images.get(7));
        assertTrue(publisher.operations().stream().allMatch(operation ->
                ((MarkerOverlay) operation.overlay()).getActiveUIs().equals(Set.of(Context.UI.Fullscreen))));
        publisher.clearOperations();

        List<MapImage> frames = List.of(images.get(0), images.get(2), images.get(4), images.get(6));
        assertOpacities(frames, 1.f, 0.f, 0.f, 0.f);
        markers.tick();
        assertOpacities(frames, 1.f, 0.f, 0.f, 0.f);
        markers.tick();
        assertOpacities(frames, 0.f, 1.f, 0.f, 0.f);
        markers.tick();
        assertOpacities(frames, 0.f, 1.f, 0.f, 0.f);
        markers.tick();
        assertOpacities(frames, 0.f, 0.f, 1.f, 0.f);
        markers.tick();
        assertOpacities(frames, 0.f, 0.f, 1.f, 0.f);
        markers.tick();
        assertOpacities(frames, 0.f, 0.f, 0.f, 1.f);
        markers.tick();
        assertOpacities(frames, 0.f, 0.f, 0.f, 1.f);
        for (int tick = 0; tick < 25; ++tick) {
            markers.tick();
            assertOpacities(frames, 0.f, 0.f, 0.f, 0.f);
        }
        markers.tick();
        assertOpacities(frames, 1.f, 0.f, 0.f, 0.f);
        assertTrue(publisher.operations().isEmpty());

        markers.clear();
        assertOpacities(frames, 0.f, 0.f, 0.f, 0.f);
        assertEquals(8, publisher.operations().size());
        assertTrue(publisher.operations().stream().allMatch(operation ->
                operation.type() == FakeOverlayPublisher.OperationType.REMOVE));
    }

    @Test
    void reconcile_excludesSelectedIndexAndKeepsAnimationPhaseWhenPointsMove() {
        FakeOverlayPublisher publisher = new FakeOverlayPublisher();
        EditablePointMarkers markers = new EditablePointMarkers(publisher, DIMENSION, 24);
        markers.reconcile(List.of(FIRST, SECOND), 0);
        assertEquals(4, publisher.operations().size());
        List<MarkerOverlay> original = publisher.operations().stream()
                .map(operation -> (MarkerOverlay) operation.overlay()).toList();
        assertTrue(original.stream().allMatch(overlay -> overlay.getPoint().equals(SECOND)));
        markers.tick();
        markers.tick();

        publisher.clearOperations();
        BlockPos moved = SECOND.offset(1, 0, 1);
        markers.reconcile(List.of(FIRST, moved), 0);
        assertEquals(4, publisher.operations().size());
        for (int frame = 0; frame < original.size(); ++frame) {
            assertSame(original.get(frame), publisher.operations().get(frame).overlay());
            assertEquals(moved, original.get(frame).getPoint());
        }
        assertOpacities(original.stream().map(MarkerOverlay::getIcon).toList(), 0.f, 1.f, 0.f, 0.f);

        publisher.clearOperations();
        markers.reconcile(List.of(FIRST, moved), 1);
        assertEquals(8, publisher.operations().size());
        assertTrue(publisher.operations().stream().allMatch(operation -> {
            MarkerOverlay overlay = (MarkerOverlay) operation.overlay();
            return overlay.getPoint().equals(operation.type() == FakeOverlayPublisher.OperationType.SHOW ? FIRST : moved);
        }));
    }

    @Test
    void reconcile_insertingSelectedPointPublishesEndpointAbovePathHighlight() {
        FakeOverlayPublisher publisher = new FakeOverlayPublisher();
        EditablePointMarkers markers = new EditablePointMarkers(publisher, DIMENSION, 24);
        markers.reconcile(List.of(FIRST, SECOND), -1);
        publisher.clearOperations();

        BlockPos inserted = new BlockPos(2, 70, 3);
        markers.reconcile(List.of(FIRST, inserted, SECOND), 1);

        List<MarkerOverlay> added = publisher.operations().stream()
                .filter(operation -> operation.type() == FakeOverlayPublisher.OperationType.SHOW)
                .map(operation -> (MarkerOverlay) operation.overlay()).toList();
        assertEquals(4, added.size());
        assertTrue(added.stream().allMatch(overlay ->
                overlay.getPoint().equals(SECOND) && overlay.getDisplayOrder() > 101));
    }

    private static void assertOpacities(List<MapImage> frames, Float... opacities) {
        assertEquals(List.of(opacities), frames.stream().map(MapImage::getOpacity).toList());
    }
}
