package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.api.MapFrontiersClientAPIImpl;
import games.alejandrocoria.mapfrontiers.client.settings.ClientSettingsProfileEvents;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientCollectionEvents;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientCollectionRuntime;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionLocalOverrides;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionOverlayManager;
import games.alejandrocoria.mapfrontiers.client.territory.collection.CollectionUiStateStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientFrontierEvents;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.FrontierLocalOverrides;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.FrontiersOverlayManager;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameEvents;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameRepository;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameSource;
import games.alejandrocoria.mapfrontiers.platform.Services;
import journeymap.api.v2.client.IClientAPI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

@ParametersAreNonnullByDefault
public class ClientTerritoryRuntime {
    private static final int STORAGE_RETRY_TICKS = 20;

    private final IClientAPI journeyMapApi;
    private final PlayerId localPlayer;
    private final boolean localServer;
    private final Connection connection;
    private final String serverAddress;
    private @Nullable File localDirectory;
    private boolean waitingForJourneyMapWorldId;
    private @Nullable ClientPersonalStorageMigration personalStorageMigration;
    private int ticksUntilStorageRetry;
    private PlayerNameRepository playerNameRepository;
    private FrontiersOverlayManager globalFrontiersOverlayManager;
    private FrontiersOverlayManager personalFrontiersOverlayManager;
    private CollectionOverlayManager collectionOverlayManager;
    private ClientCollectionRuntime collectionRuntime;
    private ClientLocalPersonalFrontierStore localPersonalFrontierStore;
    private ClientLocalPersonalCollectionStore localPersonalCollectionStore;
    private ClientFrontierEvents frontierEvents;
    private ClientCollectionEvents collectionEvents;
    private ClientSettingsProfileEvents settingsProfileEvents;
    private ClientTerritoryOperationService operationService;
    private ClientTerritorySyncService syncService;
    private ClientLocalPersistenceCoordinator localPersistenceCoordinator;
    private FrontierLocalOverrides localOverrides;
    private CollectionLocalOverrides collectionLocalOverrides;
    private CollectionUiStateStore collectionUiStateStore;
    private MapFrontiersClientAPIImpl clientApi;

    public ClientTerritoryRuntime(IClientAPI journeyMapApi, Connection connection) {
        this.journeyMapApi = journeyMapApi;
        this.connection = connection;
        Minecraft client = Minecraft.getInstance();
        localPlayer = new PlayerId(Objects.requireNonNull(client.player).getUUID());
        localServer = client.isLocalServer();
        ServerData server = client.getCurrentServer();
        serverAddress = server == null ? Objects.toString(connection.getRemoteAddress(), "") : server.ip;
    }

    boolean resolveLocalDirectory() {
        if (localDirectory != null) {
            return true;
        }

        ticksUntilStorageRetry = STORAGE_RETRY_TICKS;
        Minecraft client = Minecraft.getInstance();
        File directory;
        try {
            directory = localServer ? ClientMapFrontiersStorageHelper.resolveSingleplayerModDir(client)
                    : resolveMultiplayerDirectory(client);
        } catch (Exception e) {
            MapFrontiers.LOGGER.debug("Failed to resolve the local territory directory", e);
            return false;
        }
        if (directory == null) {
            return false;
        }

        bindLocalDirectory(client, directory);
        return true;
    }

    private void bindLocalDirectory(Minecraft client, File directory) {
        localDirectory = directory;
        if (!localServer && !syncService.isLocalPersonalDataDeferred()) {
            localPersonalFrontierStore.bindDirectory(directory);
            localPersonalCollectionStore.bindDirectory(directory);
        }

        File legacyDirectory = null;
        if (localServer) {
            try {
                legacyDirectory = ClientMapFrontiersStorageHelper.resolveJourneyMapModDir(client);
            } catch (Exception e) {
                MapFrontiers.LOGGER.warn("Failed to resolve the legacy singleplayer territory directory", e);
            }
        }
        localOverrides.load(directory, legacyDirectory);
        collectionLocalOverrides.load(directory, legacyDirectory);
        collectionUiStateStore.load(directory);

        refreshLocalVisibility(globalFrontiersOverlayManager);
        refreshLocalVisibility(personalFrontiersOverlayManager);
        collectionOverlayManager.syncFromCurrentRuntime();
    }

    private @Nullable File resolveMultiplayerDirectory(Minecraft client) throws IOException {
        String worldId = Services.JOURNEYMAP.getWorldId();
        boolean provisional = worldId == null || worldId.isBlank();
        File worldDirectory = Services.JOURNEYMAP.getJMWorldDirForWorldId(client, provisional ? null : worldId);
        if (worldDirectory == null) {
            return null;
        }

        Path world = normalizedPath(worldDirectory);
        boolean canMigrate = !serverAddress.isEmpty() && isMultiplayerWorldDirectory(client, world);
        if (canMigrate && provisional
                && ClientPersonalStorageMigration.isPending(ClientMapFrontiersStorageHelper.journeyMapModDir(world))) {
            // Wait for JourneyMap to identify the destination before loading a source from an unfinished move.
            return null;
        }
        if (canMigrate && !provisional) {
            File provisionalDirectory = Services.JOURNEYMAP.getJMWorldDirForWorldId(client, null);
            if (provisionalDirectory != null) {
                Path origin = normalizedPath(provisionalDirectory);
                if (!world.equals(origin) && isMultiplayerWorldDirectory(client, origin)) {
                    migrationBetween(origin, world).resume();
                }
            }
        }

        File directory = ClientMapFrontiersStorageHelper.resolveJourneyMapModDir(worldDirectory);
        waitingForJourneyMapWorldId = canMigrate && provisional && directory != null;
        return directory;
    }

    private void detectJourneyMapWorldId(boolean allowRebinding) {
        if (!waitingForJourneyMapWorldId || localDirectory == null) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        ClientPacketListener listener = client.getConnection();
        if (client.level == null || listener == null || listener.getConnection() != connection) {
            return;
        }

        String worldId = Services.JOURNEYMAP.getWorldId();
        if (worldId == null || worldId.isBlank()) {
            return;
        }

        File provisionalDirectory = Services.JOURNEYMAP.getJMWorldDirForWorldId(client, null);
        File worldDirectory = Services.JOURNEYMAP.getJMWorldDirForWorldId(client, worldId);
        Path origin = normalizedPath(localDirectory).getParent();
        if (worldDirectory == null || provisionalDirectory == null || !origin.equals(normalizedPath(provisionalDirectory))) {
            return;
        }

        Path destination = normalizedPath(worldDirectory);
        if (origin.equals(destination) || !isMultiplayerWorldDirectory(client, destination)) {
            return;
        }

        ClientPersonalStorageMigration migration = migrationBetween(origin, destination);
        if (allowRebinding && !syncService.isLocalPersonalDataDeferred() && localPersistenceCoordinator.isUnused()
                && !migration.hasSourceFiles() && !ClientPersonalStorageMigration.isPending(migration.source())) {
            // A reconnect can start in the now-empty provisional directory before JourneyMap receives the ID.
            File directory = ClientMapFrontiersStorageHelper.resolveJourneyMapModDir(worldDirectory);
            if (directory == null) {
                return;
            }
            bindLocalDirectory(client, directory);
            syncService.loadLocalPersonalDataAndRefresh();
        } else {
            personalStorageMigration = migration;
        }
        waitingForJourneyMapWorldId = false;
    }

    private ClientPersonalStorageMigration migrationBetween(Path origin, Path destination) {
        return new ClientPersonalStorageMigration(ClientMapFrontiersStorageHelper.journeyMapModDir(origin),
                ClientMapFrontiersStorageHelper.journeyMapModDir(destination), serverAddress);
    }

    private static boolean isMultiplayerWorldDirectory(Minecraft client, Path world) {
        return normalizedPath(client.gameDirectory).resolve("journeymap/data/mp").equals(world.getParent());
    }

    private static Path normalizedPath(File directory) {
        return directory.toPath().toAbsolutePath().normalize();
    }

    private void refreshLocalVisibility(FrontiersOverlayManager manager) {
        manager.getAllFrontiers().values().forEach(frontiers -> frontiers.forEach(frontier -> {
            frontier.setVisibilityOverride(localOverrides.getVisibility(frontier.getId()));
            frontier.markCollectionPresentationDirty();
        }));
    }

    public void ensureInitialized() {
        if (playerNameRepository == null) {
            playerNameRepository = new PlayerNameRepository();
        }

        if (globalFrontiersOverlayManager == null) {
            globalFrontiersOverlayManager = new FrontiersOverlayManager(journeyMapApi);
        }

        if (personalFrontiersOverlayManager == null) {
            personalFrontiersOverlayManager = new FrontiersOverlayManager(journeyMapApi);
        }

        if (collectionRuntime == null) {
            collectionRuntime = new ClientCollectionRuntime();
        }

        if (collectionOverlayManager == null) {
            collectionOverlayManager = new CollectionOverlayManager(collectionRuntime, journeyMapApi);
        }

        if (localPersonalFrontierStore == null) {
            localPersonalFrontierStore = new ClientLocalPersonalFrontierStore(playerNameRepository, null);
        }

        if (localPersonalCollectionStore == null) {
            localPersonalCollectionStore = new ClientLocalPersonalCollectionStore(playerNameRepository, null);
        }

        if (frontierEvents == null) {
            frontierEvents = new ClientFrontierEvents();
        }

        if (collectionEvents == null) {
            collectionEvents = new ClientCollectionEvents();
        }

        if (settingsProfileEvents == null) {
            settingsProfileEvents = new ClientSettingsProfileEvents();
        }

        if (localPersistenceCoordinator == null) {
            localPersistenceCoordinator = new ClientLocalPersistenceCoordinator(
                    personalFrontiersOverlayManager,
                    collectionRuntime,
                    localPersonalFrontierStore,
                    localPersonalCollectionStore,
                    localPlayer,
                    localServer
            );
        }

        if (operationService == null) {
            operationService = new ClientTerritoryOperationService(this, globalFrontiersOverlayManager,
                    personalFrontiersOverlayManager, collectionRuntime, frontierEvents, collectionEvents);
        }

        if (localOverrides == null) {
            localOverrides = new FrontierLocalOverrides();
        }

        if (collectionLocalOverrides == null) {
            collectionLocalOverrides = new CollectionLocalOverrides();
        }

        if (collectionUiStateStore == null) {
            collectionUiStateStore = new CollectionUiStateStore();
        }

        if (syncService == null) {
            syncService = new ClientTerritorySyncService(this, globalFrontiersOverlayManager,
                    personalFrontiersOverlayManager, collectionRuntime, localPersonalFrontierStore, localPersonalCollectionStore, localServer);
            if (resolveLocalDirectory()) {
                syncService.bootstrapLocalPersonalData();
            }
        }

        playerNameRepository.getEvents().subscribeChanged(this, this::onPlayerNameChanged);
        observeLocalPlayerProfile();
    }

    public boolean hasInitializedManagers() {
        return globalFrontiersOverlayManager != null && personalFrontiersOverlayManager != null;
    }

    public FrontiersOverlayManager getGlobalFrontiersOverlayManager() {
        ensureInitialized();
        return globalFrontiersOverlayManager;
    }

    public PlayerNameRepository getPlayerNameRepository() {
        ensureInitialized();
        return playerNameRepository;
    }

    public PlayerNameEvents getPlayerNameEvents() {
        ensureInitialized();
        return playerNameRepository.getEvents();
    }

    public FrontiersOverlayManager getPersonalFrontiersOverlayManager() {
        ensureInitialized();
        return personalFrontiersOverlayManager;
    }

    public FrontierLocalOverrides getLocalOverrides() {
        ensureInitialized();
        return localOverrides;
    }

    public ClientCollectionRuntime getCollectionRuntime() {
        ensureInitialized();
        return collectionRuntime;
    }

    public CollectionLocalOverrides getCollectionLocalOverrides() {
        ensureInitialized();
        return collectionLocalOverrides;
    }

    public ClientTerritoryOperationService getOperationService() {
        ensureInitialized();
        return operationService;
    }

    public CollectionOverlayManager getCollectionOverlayManager() {
        ensureInitialized();
        return collectionOverlayManager;
    }

    public ClientFrontierEvents getFrontierEvents() {
        ensureInitialized();
        return frontierEvents;
    }

    public ClientSettingsProfileEvents getSettingsProfileEvents() {
        ensureInitialized();
        return settingsProfileEvents;
    }

    public ClientCollectionEvents getCollectionEvents() {
        ensureInitialized();
        return collectionEvents;
    }

    public ClientTerritorySyncService getSyncService() {
        ensureInitialized();
        return syncService;
    }

    public CollectionUiStateStore getCollectionUiStateStore() {
        ensureInitialized();
        return collectionUiStateStore;
    }

    public MapFrontiersClientAPIImpl getOrCreateClientApi() {
        ensureInitialized();
        if (clientApi == null) {
            clientApi = new MapFrontiersClientAPIImpl(frontierEvents, collectionEvents, playerNameRepository);
        }

        return clientApi;
    }

    void markDirty() {
        ensureInitialized();
        localPersistenceCoordinator.markDirty();
    }

    public boolean isLocalPreferencesReady() {
        return localDirectory != null;
    }

    public boolean isLocalPersonalDataReady() {
        return localServer || syncService.isLocalPersonalDataLoaded();
    }

    public void tickPersistence(boolean serverSyncReady, boolean serverHasMod) {
        ensureInitialized();
        if ((localDirectory == null || waitingForJourneyMapWorldId) && --ticksUntilStorageRetry <= 0) {
            if (localDirectory == null) {
                if (resolveLocalDirectory()) {
                    syncService.bootstrapLocalPersonalData();
                }
            } else {
                ticksUntilStorageRetry = STORAGE_RETRY_TICKS;
                detectJourneyMapWorldId(!serverHasMod);
            }
        }
        localPersistenceCoordinator.tickPersistence(serverSyncReady && syncService.isLocalPersonalDataLoaded());
    }

    public void processOverlayManagers() {
        ensureInitialized();
        globalFrontiersOverlayManager.processDirtyOverlays();
        personalFrontiersOverlayManager.processDirtyOverlays();
        collectionOverlayManager.processDirtyOverlays();
    }

    public void close(boolean serverSyncReady) {
        FrontiersOverlayManager globalManager = globalFrontiersOverlayManager;
        FrontiersOverlayManager personalManager = personalFrontiersOverlayManager;
        CollectionOverlayManager collectionManager = collectionOverlayManager;
        ClientCollectionRuntime collections = collectionRuntime;
        ClientTerritorySyncService sync = syncService;
        ClientLocalPersistenceCoordinator persistence = localPersistenceCoordinator;
        MapFrontiersClientAPIImpl api = clientApi;
        ClientFrontierEvents events = frontierEvents;
        ClientCollectionEvents collectionEventsState = collectionEvents;
        ClientSettingsProfileEvents settingsEvents = settingsProfileEvents;
        ClientTerritoryOperationService operations = operationService;
        PlayerNameRepository names = playerNameRepository;

        closeStep("last JourneyMap directory check", () -> detectJourneyMapWorldId(false));
        if (operations != null) {
            operations.clearPendingOptimisticUpdates();
        }

        if (persistence != null) {
            closeStep("local persistence flush", () -> {
                boolean saved = persistence.flushOnClose(serverSyncReady && sync != null && sync.isLocalPersonalDataLoaded());
                if (saved && personalStorageMigration != null && sync != null && !sync.isLocalPersonalDataDeferred()) {
                    localPersonalFrontierStore.bindDirectory(null);
                    localPersonalCollectionStore.bindDirectory(null);
                    migratePersonalStorage(personalStorageMigration);
                }
            });
        }

        globalFrontiersOverlayManager = null;
        personalFrontiersOverlayManager = null;
        collectionOverlayManager = null;
        collectionRuntime = null;
        syncService = null;
        localPersistenceCoordinator = null;
        clientApi = null;
        frontierEvents = null;
        collectionEvents = null;
        settingsProfileEvents = null;
        operationService = null;
        localPersonalFrontierStore = null;
        localPersonalCollectionStore = null;
        localOverrides = null;
        collectionLocalOverrides = null;
        collectionUiStateStore = null;
        playerNameRepository = null;

        closeStep("global frontier overlays", () -> {
            if (globalManager != null) {
                globalManager.close();
            }
        });
        closeStep("personal frontier overlays", () -> {
            if (personalManager != null) {
                personalManager.close();
            }
        });
        closeStep("collection overlays", () -> {
            if (collectionManager != null) {
                collectionManager.close();
            }
        });
        closeStep("client collection runtime", () -> {
            if (collections != null) {
                collections.clear();
            }
        });
        closeStep("frontier sync service", () -> {
            if (sync != null) {
                sync.close();
            }
        });
        closeStep("local persistence coordinator", () -> {
            if (persistence != null) {
                persistence.reset();
            }
        });
        closeStep("client API", () -> {
            if (api != null) {
                api.close();
            }
        });
        closeStep("frontier events", () -> {
            if (events != null) {
                events.close();
            }
        });
        closeStep("collection events", () -> {
            if (collectionEventsState != null) {
                collectionEventsState.close();
            }
        });
        closeStep("settings profile events", () -> {
            if (settingsEvents != null) {
                settingsEvents.close();
            }
        });
        closeStep("player name repository", () -> {
            if (names != null) {
                names.close();
            }
        });
    }

    private static void migratePersonalStorage(ClientPersonalStorageMigration migration) {
        try {
            migration.transfer();
        } catch (IOException e) {
            MapFrontiers.LOGGER.warn("Could not migrate personal territory files from {} to {}",
                    migration.source(), migration.destination(), e);
        }
    }

    private void observeLocalPlayerProfile() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }

        playerNameRepository.observe(new PlayerId(minecraft.player.getUUID()), minecraft.player.getGameProfile().getName(),
                PlayerNameSource.CONNECTED_PROFILE);
    }

    private void onPlayerNameChanged(PlayerId playerId) {
        localPersistenceCoordinator.onPlayerNameChanged(playerId);
        globalFrontiersOverlayManager.markPlayerNamePresentationDirty(playerId);
        personalFrontiersOverlayManager.markPlayerNamePresentationDirty(playerId);
        collectionOverlayManager.markPlayerNamePresentationDirty(playerId);
    }

    private static void closeStep(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            MapFrontiers.LOGGER.error("Failed to close {}", name, t);
        }
    }
}
