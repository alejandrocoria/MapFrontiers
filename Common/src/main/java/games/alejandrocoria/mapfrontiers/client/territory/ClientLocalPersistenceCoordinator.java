package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientCollectionRuntime;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionScope;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.FrontiersOverlayManager;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerReferenceCollector;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
import games.alejandrocoria.mapfrontiers.common.util.DebouncedPersistenceController;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@ParametersAreNonnullByDefault
final class ClientLocalPersistenceCoordinator {
    private static final long LOCAL_PERSISTENCE_SAVE_DEBOUNCE_MS = 10_000L;
    private static final long LOCAL_PERSISTENCE_SAVE_MAX_DELAY_MS = 60_000L;

    private final FrontiersOverlayManager personalManager;
    private final ClientCollectionRuntime collectionRuntime;
    private final ClientLocalPersonalFrontierStore localPersonalFrontierStore;
    private final ClientLocalPersonalCollectionStore localPersonalCollectionStore;
    private final DebouncedPersistenceController persistenceController;
    private final PlayerId localPlayer;
    private final boolean localServer;
    private boolean lastSaveSucceeded = true;

    ClientLocalPersistenceCoordinator(FrontiersOverlayManager personalManager,
                                      ClientCollectionRuntime collectionRuntime,
                                      ClientLocalPersonalFrontierStore localPersonalFrontierStore,
                                      ClientLocalPersonalCollectionStore localPersonalCollectionStore,
                                      PlayerId localPlayer,
                                      boolean localServer) {
        this.personalManager = personalManager;
        this.collectionRuntime = collectionRuntime;
        this.localPersonalFrontierStore = localPersonalFrontierStore;
        this.localPersonalCollectionStore = localPersonalCollectionStore;
        this.localPlayer = localPlayer;
        this.localServer = localServer;
        this.persistenceController = new DebouncedPersistenceController(
                LOCAL_PERSISTENCE_SAVE_DEBOUNCE_MS,
                LOCAL_PERSISTENCE_SAVE_MAX_DELAY_MS
        );
    }

    void markDirty() {
        if (!localServer) {
            persistenceController.markDirty(System.currentTimeMillis());
        }
    }

    void tickPersistence(boolean ready) {
        long now = System.currentTimeMillis();
        if (ready && persistenceController.shouldFlushOnTick(now)) {
            flushSnapshot(now);
        }
    }

    boolean flushOnClose(boolean ready) {
        if (!hasUnsavedChanges()) {
            return true;
        }
        if (!ready) {
            MapFrontiers.LOGGER.debug("Skipping pending local territory save because local synchronization is incomplete");
            return false;
        }
        return flushSnapshot(System.currentTimeMillis());
    }

    boolean isUnused() {
        return !hasUnsavedChanges()
                && personalManager.getAllFrontiers().values().stream().allMatch(List::isEmpty)
                && getPersistentPersonalCollections().isEmpty()
                && collectionRuntime.getCollections(CollectionScope.PERSONAL_SESSION).isEmpty();
    }

    private boolean hasUnsavedChanges() {
        return persistenceController.hasPendingChanges() || !lastSaveSucceeded;
    }

    void reset() {
        persistenceController.reset();
    }

    void onPlayerNameChanged(PlayerId playerId) {
        if (localServer) {
            return;
        }

        if (referencesPlayerInOwnedPersistentData(getAllPersonalFrontiers(), getPersistentPersonalCollections(),
                localPlayer, playerId)) {
            markDirty();
        }
    }

    private boolean flushSnapshot(long now) {
        boolean frontiersSaved = localPersonalFrontierStore.saveOwnedFrontierMirror(getPersistablePersonalFrontiers(), localPlayer);
        boolean collectionsSaved = localPersonalCollectionStore.saveOwnedCollectionMirror(getPersistentPersonalCollections(), localPlayer);
        // Keep the normal debounce after a failed tick and retry the full group on close.
        persistenceController.markPersisted(now);
        lastSaveSucceeded = frontiersSaved && collectionsSaved;
        return lastSaveSucceeded;
    }

    static boolean referencesPlayerInOwnedPersistentData(Collection<? extends FrontierData> frontiers,
                                                          Collection<? extends CollectionData> collections,
                                                          PlayerId currentPlayer, PlayerId playerId) {
        return frontiers.stream()
                .filter(frontier -> frontier.getPersonal() && frontier.isPersistent()
                        && frontier.getOwner().equals(currentPlayer))
                .anyMatch(frontier -> PlayerReferenceCollector.collect(frontier).contains(playerId))
                || collections.stream()
                .filter(collection -> collection.getPersonal() && collection.isPersistent()
                        && collection.getOwner().equals(currentPlayer))
                .anyMatch(collection -> PlayerReferenceCollector.collect(collection).contains(playerId));
    }

    private Collection<FrontierData> getAllPersonalFrontiers() {
        return personalManager.getAllFrontiers().values().stream()
                .flatMap(List::stream)
                .map(FrontierData::new)
                .toList();
    }

    private Collection<FrontierData> getPersistablePersonalFrontiers() {
        return personalManager.getAllFrontiers().values().stream()
                .flatMap(List::stream)
                .map(frontier -> sanitizePersistentPersonalFrontierForStorage(new FrontierData(frontier)))
                .toList();
    }

    private Collection<CollectionData> getPersistentPersonalCollections() {
        return collectionRuntime.getCollections(CollectionScope.PERSONAL_PERSISTENT);
    }

    private FrontierData sanitizePersistentPersonalFrontierForStorage(FrontierData frontier) {
        if (!frontier.isPersistent()) {
            return frontier;
        }

        UUID collectionId = frontier.getCollectionId();
        if (collectionId == null) {
            return frontier;
        }

        CollectionData collection = collectionRuntime.getCollection(collectionId);
        if (collection == null || !collection.isPersistent()
                || collection.getPersonal() != frontier.getPersonal()
                || collection.getLifetime() != frontier.getLifetime()
                || (frontier.getPersonal() && !collection.getOwner().equals(frontier.getOwner()))) {
            frontier.setCollectionId(null);
        }

        return frontier;
    }
}
