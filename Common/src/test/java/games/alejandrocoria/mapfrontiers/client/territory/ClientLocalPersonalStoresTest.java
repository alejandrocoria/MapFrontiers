package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionUiStateStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameRepository;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameSource;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientLocalPersonalStoresTest {
    private static final ResourceKey<net.minecraft.world.level.Level> OVERWORLD = ResourceKey.create(
            Registries.DIMENSION, Identifier.fromNamespaceAndPath("minecraft", "overworld"));

    @Test
    void storesWriteToTheDirectoryOfTheirOwnSession(@TempDir Path tempDir) throws IOException {
        File firstDirectory = Files.createDirectory(tempDir.resolve("first")).toFile();
        File secondDirectory = Files.createDirectory(tempDir.resolve("second")).toFile();
        PlayerNameRepository names = new PlayerNameRepository();
        PlayerId owner = new PlayerId(UUID.randomUUID());
        FrontierData frontier = personalFrontier(owner, "First", null);
        CollectionData collection = personalCollection(owner, "FirstCollection");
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
    void saveOwnedMirrorPreservesOtherOwnersFrontiersCollectionsAndHints(@TempDir Path tempDir) {
        File directory = tempDir.toFile();
        PlayerId firstPlayer = new PlayerId(new UUID(0L, 1L));
        PlayerId secondPlayer = new PlayerId(new UUID(0L, 2L));

        PlayerNameRepository firstNames = new PlayerNameRepository();
        firstNames.observe(firstPlayer, "Alice", PlayerNameSource.CONNECTED_PROFILE);
        CollectionData firstCollection = personalCollection(firstPlayer, "AliceCollection");
        FrontierData firstFrontierInCollection = personalFrontier(firstPlayer, "AliceBase", firstCollection.getId());
        FrontierData firstStandaloneFrontier = personalFrontier(firstPlayer, "AliceOutpost", null);
        new ClientLocalPersonalFrontierStore(firstNames, directory)
                .saveOwnedFrontierMirror(List.of(firstFrontierInCollection, firstStandaloneFrontier), firstPlayer);
        new ClientLocalPersonalCollectionStore(firstNames, directory)
                .saveOwnedCollectionMirror(List.of(firstCollection), firstPlayer);

        PlayerNameRepository secondNames = new PlayerNameRepository();
        secondNames.observe(secondPlayer, "Bob", PlayerNameSource.CONNECTED_PROFILE);
        List<PlayerId> liveNameEvents = new ArrayList<>();
        secondNames.getEvents().subscribeChanged(this, liveNameEvents::add);
        CollectionData secondCollection = personalCollection(secondPlayer, "BobCollection");
        FrontierData secondFrontier = personalFrontier(secondPlayer, "BobCamp", secondCollection.getId());
        new ClientLocalPersonalFrontierStore(secondNames, directory)
                .saveOwnedFrontierMirror(List.of(firstFrontierInCollection, firstStandaloneFrontier, secondFrontier), secondPlayer);
        new ClientLocalPersonalCollectionStore(secondNames, directory)
                .saveOwnedCollectionMirror(List.of(firstCollection, secondCollection), secondPlayer);

        assertTrue(liveNameEvents.isEmpty());
        assertNull(secondNames.resolveName(firstPlayer));

        PlayerNameRepository reloadedNames = new PlayerNameRepository();
        List<FrontierData> reloadedFrontiers = new ClientLocalPersonalFrontierStore(reloadedNames, directory).loadFrontiers();
        List<CollectionData> reloadedCollections = new ClientLocalPersonalCollectionStore(reloadedNames, directory).loadCollections();

        assertEquals(Set.of(firstFrontierInCollection.getId(), firstStandaloneFrontier.getId(), secondFrontier.getId()),
                reloadedFrontiers.stream().map(FrontierData::getId).collect(Collectors.toSet()));
        assertEquals(Set.of(firstCollection.getId(), secondCollection.getId()),
                reloadedCollections.stream().map(CollectionData::getId).collect(Collectors.toSet()));
        FrontierData reloadedAliceFrontier = reloadedFrontiers.stream()
                .filter(frontier -> frontier.getId().equals(firstFrontierInCollection.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals(firstCollection.getId(), reloadedAliceFrontier.getCollectionId());
        assertEquals("Alice", reloadedNames.resolveName(firstPlayer));
        assertEquals("Bob", reloadedNames.resolveName(secondPlayer));
    }

    @Test
    void saveOwnedMirrorExcludesNonOwnedInMemoryEntriesWhilePreservingDiskEntries(@TempDir Path tempDir) {
        File directory = tempDir.toFile();
        PlayerId diskOwner = new PlayerId(new UUID(0L, 1L));
        PlayerId currentPlayer = new PlayerId(new UUID(0L, 2L));
        PlayerId sharedOwner = new PlayerId(new UUID(0L, 3L));

        PlayerNameRepository diskNames = new PlayerNameRepository();
        diskNames.observe(diskOwner, "Alice", PlayerNameSource.CONNECTED_PROFILE);
        FrontierData diskFrontier = personalFrontier(diskOwner, "AliceLocal", null);
        CollectionData diskCollection = personalCollection(diskOwner, "AliceLocalCollection");
        new ClientLocalPersonalFrontierStore(diskNames, directory)
                .saveOwnedFrontierMirror(List.of(diskFrontier), diskOwner);
        new ClientLocalPersonalCollectionStore(diskNames, directory)
                .saveOwnedCollectionMirror(List.of(diskCollection), diskOwner);

        PlayerNameRepository currentNames = new PlayerNameRepository();
        currentNames.observe(currentPlayer, "Bob", PlayerNameSource.CONNECTED_PROFILE);
        currentNames.observe(sharedOwner, "Charlie", PlayerNameSource.CONNECTED_PROFILE);
        FrontierData currentFrontier = personalFrontier(currentPlayer, "BobOwned", null);
        FrontierData serverSharedFrontier = personalFrontier(sharedOwner, "CharlieShared", null);
        CollectionData currentCollection = personalCollection(currentPlayer, "BobOwnedCollection");
        CollectionData serverSharedCollection = personalCollection(sharedOwner, "CharlieSharedCollection");

        new ClientLocalPersonalFrontierStore(currentNames, directory)
                .saveOwnedFrontierMirror(List.of(currentFrontier, serverSharedFrontier), currentPlayer);
        new ClientLocalPersonalCollectionStore(currentNames, directory)
                .saveOwnedCollectionMirror(List.of(currentCollection, serverSharedCollection), currentPlayer);

        PlayerNameRepository verifyNames = new PlayerNameRepository();
        Set<UUID> savedFrontierIds = new ClientLocalPersonalFrontierStore(verifyNames, directory).loadFrontiers().stream()
                .map(FrontierData::getId)
                .collect(Collectors.toSet());
        Set<UUID> savedCollectionIds = new ClientLocalPersonalCollectionStore(verifyNames, directory).loadCollections().stream()
                .map(CollectionData::getId)
                .collect(Collectors.toSet());

        assertEquals(Set.of(diskFrontier.getId(), currentFrontier.getId()), savedFrontierIds);
        assertEquals(Set.of(diskCollection.getId(), currentCollection.getId()), savedCollectionIds);
        assertEquals("Alice", verifyNames.resolveName(diskOwner));
        assertEquals("Bob", verifyNames.resolveName(currentPlayer));
        assertNull(verifyNames.resolveName(sharedOwner));
    }

    @Test
    void saveOwnedMirrorRemovesDeletedOwnedEntriesWithoutErasingOtherOwners(@TempDir Path tempDir) {
        File directory = tempDir.toFile();
        PlayerId firstPlayer = new PlayerId(new UUID(0L, 1L));
        PlayerId secondPlayer = new PlayerId(new UUID(0L, 2L));

        PlayerNameRepository names = new PlayerNameRepository();
        names.observe(firstPlayer, "Alice", PlayerNameSource.CONNECTED_PROFILE);
        names.observe(secondPlayer, "Bob", PlayerNameSource.CONNECTED_PROFILE);
        ClientLocalPersonalFrontierStore frontierStore = new ClientLocalPersonalFrontierStore(names, directory);
        ClientLocalPersonalCollectionStore collectionStore = new ClientLocalPersonalCollectionStore(names, directory);

        FrontierData firstFrontier = personalFrontier(firstPlayer, "AliceKeep", null);
        FrontierData secondFrontierToDelete = personalFrontier(secondPlayer, "BobDelete", null);
        FrontierData secondFrontierToKeep = personalFrontier(secondPlayer, "BobKeep", null);
        CollectionData firstCollection = personalCollection(firstPlayer, "AliceCollection");
        CollectionData secondCollection = personalCollection(secondPlayer, "BobCollection");

        frontierStore.saveFrontiers(List.of(firstFrontier, secondFrontierToDelete, secondFrontierToKeep));
        collectionStore.saveCollections(List.of(firstCollection, secondCollection));

        frontierStore.saveOwnedFrontierMirror(List.of(secondFrontierToKeep), secondPlayer);
        assertEquals(Set.of(firstFrontier.getId(), secondFrontierToKeep.getId()),
                frontierStore.loadFrontiers().stream().map(FrontierData::getId).collect(Collectors.toSet()));

        frontierStore.saveOwnedFrontierMirror(List.of(), secondPlayer);
        collectionStore.saveOwnedCollectionMirror(List.of(), secondPlayer);
        assertEquals(Set.of(firstFrontier.getId()),
                frontierStore.loadFrontiers().stream().map(FrontierData::getId).collect(Collectors.toSet()));
        assertEquals(Set.of(firstCollection.getId()),
                collectionStore.loadCollections().stream().map(CollectionData::getId).collect(Collectors.toSet()));
    }

    @Test
    void saveOwnedMirrorBacksUpUnreadableExistingFilesBeforeSaving(@TempDir Path tempDir) throws IOException {
        File directory = tempDir.toFile();
        Files.writeString(tempDir.resolve(ClientLocalPersonalFrontierStore.FILENAME), "corrupt frontier file");
        Files.writeString(tempDir.resolve(ClientLocalPersonalCollectionStore.FILENAME), "corrupt collection file");

        PlayerNameRepository names = new PlayerNameRepository();
        PlayerId owner = new PlayerId(new UUID(0L, 1L));
        FrontierData frontier = personalFrontier(owner, "Recovered", null);
        CollectionData collection = personalCollection(owner, "RecoveredCollection");

        assertTrue(new ClientLocalPersonalFrontierStore(names, directory)
                .saveOwnedFrontierMirror(List.of(frontier), owner));
        assertTrue(new ClientLocalPersonalCollectionStore(names, directory)
                .saveOwnedCollectionMirror(List.of(collection), owner));

        assertEquals("corrupt frontier file",
                Files.readString(tempDir.resolve(ClientLocalPersonalFrontierStore.FILENAME + ".bak1")));
        assertEquals("corrupt collection file",
                Files.readString(tempDir.resolve(ClientLocalPersonalCollectionStore.FILENAME + ".bak1")));
        assertEquals(List.of(frontier.getId()),
                new ClientLocalPersonalFrontierStore(names, directory).loadFrontiers().stream().map(FrontierData::getId).toList());
        assertEquals(List.of(collection.getId()),
                new ClientLocalPersonalCollectionStore(names, directory).loadCollections().stream().map(CollectionData::getId).toList());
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

    private static FrontierData personalFrontier(PlayerId owner, String name, UUID collectionId) {
        FrontierData frontier = new FrontierData(owner);
        frontier.setId(UUID.randomUUID());
        frontier.setPersonal(true);
        frontier.setDimension(OVERWORLD);
        frontier.setName1(name);
        frontier.setCollectionId(collectionId);
        return frontier;
    }

    private static CollectionData personalCollection(PlayerId owner, String name) {
        CollectionData collection = new CollectionData(owner);
        collection.setId(UUID.randomUUID());
        collection.setPersonal(true);
        collection.setName(name);
        return collection;
    }
}
