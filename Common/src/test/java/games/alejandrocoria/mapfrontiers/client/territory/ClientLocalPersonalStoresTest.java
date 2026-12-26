package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionUiStateStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameRepository;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientLocalPersonalStoresTest {
    @Test
    void storesWriteToTheDirectoryOfTheirOwnSession(@TempDir Path tempDir) throws IOException {
        File firstDirectory = Files.createDirectory(tempDir.resolve("first")).toFile();
        File secondDirectory = Files.createDirectory(tempDir.resolve("second")).toFile();
        PlayerNameRepository names = new PlayerNameRepository();
        PlayerId owner = new PlayerId(UUID.randomUUID());
        FrontierData frontier = new FrontierData(owner);
        frontier.setPersonal(true);
        frontier.setDimension(ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("minecraft", "overworld")));
        frontier.setId(UUID.randomUUID());
        CollectionData collection = new CollectionData(owner);
        collection.setPersonal(true);
        ClientLocalPersonalFrontierStore firstFrontiers = new ClientLocalPersonalFrontierStore(names, firstDirectory);
        ClientLocalPersonalCollectionStore firstCollections = new ClientLocalPersonalCollectionStore(names, firstDirectory);
        ClientLocalPersonalFrontierStore secondFrontiers = new ClientLocalPersonalFrontierStore(names, secondDirectory);
        ClientLocalPersonalCollectionStore secondCollections = new ClientLocalPersonalCollectionStore(names, secondDirectory);

        firstFrontiers.saveOwnedFrontierMirror(List.of(frontier), owner);
        firstCollections.saveOwnedCollectionMirror(List.of(collection), owner);

        assertTrue(secondFrontiers.loadFrontiers().isEmpty());
        assertTrue(secondCollections.loadCollections().isEmpty());
        assertEquals(frontier.getId(), firstFrontiers.loadFrontiers().getFirst().getId());
        assertEquals(collection.getId(), firstCollections.loadCollections().getFirst().getId());

        ClientLocalPersonalFrontierStore waitingFrontiers = new ClientLocalPersonalFrontierStore(names, null);
        ClientLocalPersonalCollectionStore waitingCollections = new ClientLocalPersonalCollectionStore(names, null);
        waitingFrontiers.saveFrontiers(List.of());
        waitingCollections.saveCollections(List.of());
        waitingFrontiers.bindDirectory(firstDirectory);
        waitingCollections.bindDirectory(firstDirectory);
        assertEquals(frontier.getId(), waitingFrontiers.loadFrontiers().getFirst().getId());
        assertEquals(collection.getId(), waitingCollections.loadCollections().getFirst().getId());
    }

    @Test
    void uiStateLoadsExistingRowsAfterTheDirectoryBecomesAvailable(@TempDir Path tempDir) {
        CollectionUiStateStore saved = new CollectionUiStateStore();
        saved.load(tempDir.toFile());
        saved.setCollapsed("existing", true);

        CollectionUiStateStore waiting = new CollectionUiStateStore();
        waiting.setCollapsed("pending", true);
        waiting.prune(List.of("pending"));
        assertFalse(waiting.isLoaded());

        waiting.load(tempDir.toFile());
        assertTrue(waiting.isCollapsed("existing"));
        assertFalse(waiting.isCollapsed("pending"));
    }
}
