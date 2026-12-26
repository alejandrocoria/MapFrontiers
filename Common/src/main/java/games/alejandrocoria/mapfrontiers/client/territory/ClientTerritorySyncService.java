package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientCollectionRuntime;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionScope;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.FrontierOverlay;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.FrontiersOverlayManager;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.network.PacketHandler;
import games.alejandrocoria.mapfrontiers.common.network.PacketPersonalCollection;
import games.alejandrocoria.mapfrontiers.common.network.PacketPersonalFrontier;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
import net.minecraft.client.Minecraft;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@ParametersAreNonnullByDefault
public class ClientTerritorySyncService {
    private static final Minecraft mc = Minecraft.getInstance();

    private final ClientTerritoryRuntime runtime;
    private final FrontiersOverlayManager globalManager;
    private final FrontiersOverlayManager personalManager;
    private final ClientCollectionRuntime collectionRuntime;
    private final ClientLocalPersonalFrontierStore localPersonalStore;
    private final ClientLocalPersonalCollectionStore localPersonalCollectionStore;
    private final boolean localServer;
    private boolean localPersonalDataLoaded;
    private boolean localPersonalDataDeferred;

    public ClientTerritorySyncService(ClientTerritoryRuntime runtime,
                                      FrontiersOverlayManager globalManager,
                                      FrontiersOverlayManager personalManager,
                                      ClientCollectionRuntime collectionRuntime,
                                      ClientLocalPersonalFrontierStore localPersonalStore,
                                      ClientLocalPersonalCollectionStore localPersonalCollectionStore,
                                      boolean localServer) {
        this.runtime = runtime;
        this.globalManager = globalManager;
        this.personalManager = personalManager;
        this.collectionRuntime = collectionRuntime;
        this.localPersonalStore = localPersonalStore;
        this.localPersonalCollectionStore = localPersonalCollectionStore;
        this.localServer = localServer;
    }

    boolean isLocalPersonalDataLoaded() {
        return localPersonalDataLoaded;
    }

    boolean isLocalPersonalDataDeferred() {
        return localPersonalDataDeferred;
    }

    public void bootstrapLocalPersonalData() {
        if (localServer || localPersonalDataLoaded || localPersonalDataDeferred) {
            return;
        }

        loadLocalPersonalDataAndRefresh();
    }

    void loadLocalPersonalDataAndRefresh() {
        loadLocalPersonalData();
        replaceCollectionRuntimeFrontierIndexes();
    }

    public void applyServerSnapshot(List<FrontierData> globalFrontiers,
                                    List<FrontierData> personalFrontiers,
                                    List<CollectionData> globalCollections,
                                    List<CollectionData> personalCollections) {
        runtime.getOperationService().clearPendingOptimisticUpdates();
        if (!localServer && !localPersonalDataLoaded && !localPersonalDataDeferred) {
            if (runtime.resolveLocalDirectory()) {
                loadLocalPersonalData();
            } else {
                localPersonalDataDeferred = true;
                MapFrontiers.LOGGER.info("Deferring local personal territory synchronization until reconnect because the server snapshot arrived before storage was available");
            }
        }

        List<CollectionData> persistentGlobalCollections = globalCollections.stream()
                .filter(CollectionData::isPersistent)
                .toList();
        List<CollectionData> persistentPersonalCollections = personalCollections.stream()
                .filter(CollectionData::isPersistent)
                .toList();

        globalManager.replaceFrontiers(globalFrontiers);
        if (localServer) {
            collectionRuntime.replaceCollections(persistentGlobalCollections, persistentPersonalCollections);
            personalManager.replaceFrontiers(personalFrontiers);
            replaceCollectionRuntimeFrontierIndexes();
            return;
        }

        PlayerId currentPlayer = mc.player == null ? null : new PlayerId(mc.player.getUUID());
        List<FrontierOverlay> existingLocalPersonal = personalManager.getAllFrontiers().values().stream()
                .flatMap(List::stream)
                .toList();
        List<CollectionData> existingLocalPersonalCollections = currentPlayer == null || localPersonalDataDeferred
                ? List.of()
                : collectionRuntime.getCollections(CollectionScope.PERSONAL_PERSISTENT).stream()
                        .filter(collection -> collection.getOwner().equals(currentPlayer))
                        .map(CollectionData::new)
                        .toList();
        Set<UUID> serverFrontierIds = new HashSet<>();
        Set<UUID> serverCollectionIds = new HashSet<>();

        for (CollectionData collection : persistentPersonalCollections) {
            serverCollectionIds.add(collection.getId());
        }

        collectionRuntime.replaceCollections(persistentGlobalCollections, persistentPersonalCollections);

        for (FrontierData data : personalFrontiers) {
            serverFrontierIds.add(data.getId());
            FrontierOverlay existing = personalManager.getFrontier(data.getId());
            if (existing != null) {
                existing.updateFromData(data);
            } else {
                personalManager.addFrontier(data);
            }
        }

        List<FrontierOverlay> localOnlyOwnedFrontiers = new ArrayList<>();
        List<FrontierOverlay> localFrontiersToDiscard = new ArrayList<>();
        List<CollectionData> localOnlyOwnedCollections = new ArrayList<>();
        if (currentPlayer != null) {
            for (FrontierOverlay localFrontier : existingLocalPersonal) {
                if (serverFrontierIds.contains(localFrontier.getId())) {
                    continue;
                }

                if (!localFrontier.getOwner().equals(currentPlayer) || (localPersonalDataDeferred && localFrontier.isPersistent())) {
                    localFrontiersToDiscard.add(localFrontier);
                } else if (localFrontier.isPersistent()) {
                    localOnlyOwnedFrontiers.add(localFrontier);
                }
            }

            for (CollectionData localCollection : existingLocalPersonalCollections) {
                if (!serverCollectionIds.contains(localCollection.getId())) {
                    localOnlyOwnedCollections.add(localCollection);
                    collectionRuntime.onCollectionUpserted(localCollection);
                }
            }
        }

        for (FrontierOverlay frontier : localFrontiersToDiscard) {
            personalManager.deleteFrontier(frontier.getDimension(), frontier.getId());
        }

        for (CollectionData collection : localOnlyOwnedCollections) {
            PacketHandler.sendToServer(new PacketPersonalCollection(collection, runtime.getPlayerNameRepository()));
        }

        for (FrontierOverlay frontier : localOnlyOwnedFrontiers) {
            frontier.removeAllUserAccesses();
            PacketHandler.sendToServer(new PacketPersonalFrontier(frontier, runtime.getPlayerNameRepository()));
        }
        replaceCollectionRuntimeFrontierIndexes();
        if (!localPersonalDataDeferred) {
            markOwnedPersonalDataDirty();
        }
    }

    public void close() {
        localPersonalDataLoaded = false;
        localPersonalDataDeferred = false;
        collectionRuntime.clear();
    }

    private void loadLocalPersonalData() {
        for (FrontierData frontier : localPersonalStore.loadFrontiers()) {
            if (!frontier.isPersistent()) {
                continue;
            }
            personalManager.addFrontier(frontier);
        }

        for (CollectionData collection : localPersonalCollectionStore.loadCollections()) {
            collectionRuntime.onCollectionUpserted(collection);
        }

        localPersonalDataLoaded = true;
    }

    private void replaceCollectionRuntimeFrontierIndexes() {
        collectionRuntime.replaceFrontierIndexes(globalManager, personalManager);
        markIndexedCollectionPresentationsDirty();
        runtime.getCollectionOverlayManager().syncFromCurrentRuntime();
    }

    private void markIndexedCollectionPresentationsDirty() {
        for (CollectionScope scope : CollectionScope.values()) {
            for (CollectionData collection : collectionRuntime.getCollections(scope)) {
                globalManager.markCollectionPresentationDirty(collection.getId());
                personalManager.markCollectionPresentationDirty(collection.getId());
            }
        }
    }

    private void markOwnedPersonalDataDirty() {
        if (localServer || mc.player == null) {
            return;
        }

        runtime.markDirty();
    }
}
