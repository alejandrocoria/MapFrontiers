package games.alejandrocoria.mapfrontiers.client.territory.collection;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameRepository;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameResolver;
import games.alejandrocoria.mapfrontiers.common.identity.nbt.PlayerReferenceNbtReadContext;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.util.InvalidNbtFormatException;
import games.alejandrocoria.mapfrontiers.common.util.NbtFileHelper;
import games.alejandrocoria.mapfrontiers.common.util.NbtReadHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@ParametersAreNonnullByDefault
public class ClientLocalPersonalCollectionStore {
    public static final String FILENAME = "personal_collections.dat";
    private final PlayerNameRepository playerNames;
    private final PlayerReferenceNbtReadContext playerReferenceReadContext;
    private @Nullable File modDir;

    private enum FileLoadStatus {
        MISSING,
        LOADED,
        FAILED
    }

    private record LoadedFile(FileLoadStatus status, CompoundTag tag) {
    }

    public ClientLocalPersonalCollectionStore(PlayerNameRepository playerNames, @Nullable File modDir) {
        this.playerNames = playerNames;
        this.modDir = modDir;
        playerReferenceReadContext = PlayerReferenceNbtReadContext.uuidOnly(playerNames);
    }

    public void bindDirectory(@Nullable File directory) {
        modDir = directory;
    }

    public List<CollectionData> loadCollections() {
        List<CollectionData> collections = new ArrayList<>();
        if (modDir == null) {
            return collections;
        }

        LoadedFile loadedFile = loadFile(FILENAME);
        if (loadedFile.status() == FileLoadStatus.LOADED && !loadedFile.tag().isEmpty()) {
            if (readFromNBT(loadedFile.tag(), collections, playerReferenceReadContext)) {
                NbtFileHelper.createBackup(modDir, FILENAME);
                saveCollections(collections);
            }
        }

        return collections;
    }

    public boolean saveCollections(Collection<? extends CollectionData> collections) {
        return saveCollections(collections, playerNames);
    }

    private boolean saveCollections(Collection<? extends CollectionData> collections, PlayerNameResolver nameResolver) {
        if (modDir == null) {
            return false;
        }

        List<? extends CollectionData> persistentPersonalCollections = collections.stream()
                .filter(ClientLocalPersonalCollectionStore::shouldPersist)
                .toList();

        CompoundTag nbtCollections = new CompoundTag();
        writeToNBT(nbtCollections, persistentPersonalCollections, nameResolver);
        return NbtFileHelper.saveCompressedNbtSafely(modDir, FILENAME, nbtCollections);
    }

    public boolean saveOwnedCollectionMirror(Collection<? extends CollectionData> collections, PlayerId currentPlayer) {
        if (modDir == null) {
            return false;
        }

        List<CollectionData> ownedCollections = collections.stream()
                .filter(ClientLocalPersonalCollectionStore::shouldPersist)
                .filter(collection -> collection.getOwner().equals(currentPlayer))
                .map(CollectionData.class::cast)
                .toList();

        Set<UUID> seenIds = new HashSet<>();
        for (CollectionData collection : ownedCollections) {
            seenIds.add(collection.getId());
        }

        try (PlayerNameRepository preservedPlayerNames = new PlayerNameRepository()) {
            List<CollectionData> mergedCollections = new ArrayList<>();
            LoadedFile existingFile = loadFile(FILENAME);
            if (existingFile.status() == FileLoadStatus.FAILED) {
                NbtFileHelper.createBackup(modDir, FILENAME);
            } else if (existingFile.status() == FileLoadStatus.LOADED && !existingFile.tag().isEmpty()) {
                List<CollectionData> existingCollections = new ArrayList<>();
                boolean needBackup = readFromNBT(existingFile.tag(), existingCollections,
                        PlayerReferenceNbtReadContext.uuidOnly(preservedPlayerNames));
                if (needBackup) {
                    NbtFileHelper.createBackup(modDir, FILENAME);
                }
                for (CollectionData existing : existingCollections) {
                    if (!existing.getOwner().equals(currentPlayer) && seenIds.add(existing.getId())) {
                        mergedCollections.add(existing);
                    }
                }
            }

            mergedCollections.addAll(ownedCollections);

            PlayerNameResolver nameResolver = playerId -> {
                String resolved = playerNames.resolveName(playerId);
                return resolved != null ? resolved : preservedPlayerNames.resolveName(playerId);
            };
            return saveCollections(mergedCollections, nameResolver);
        }
    }

    public void clear() {
        saveCollections(List.of());
    }

    private boolean readFromNBT(CompoundTag nbt, List<CollectionData> collections,
                                PlayerReferenceNbtReadContext readContext) {
        boolean needBackup = false;
        try {
            int version = nbt.getIntOr("Version", 0);
            if (version == 0) {
                MapFrontiers.LOGGER.warn("Data version in personal_collections not found, expected {}", MapFrontiers.FRONTIER_DATA_VERSION);
                needBackup = true;
            } else if (version > MapFrontiers.FRONTIER_DATA_VERSION) {
                MapFrontiers.LOGGER.warn("Data version in personal_collections higher than expected. The mod uses {}", MapFrontiers.FRONTIER_DATA_VERSION);
                needBackup = true;
            }

            ListTag collectionsTagList = nbt.getListOrEmpty("collections");
            for (int i = 0; i < collectionsTagList.size(); ++i) {
                try {
                    CompoundTag collectionTag = NbtReadHelper.requireCompound(collectionsTagList, i, "collections");
                    CollectionData.NbtReadResult result = CollectionData.readFromNBT(collectionTag, version, readContext);
                    CollectionData collection = result.collection();
                    needBackup |= result.changedDuringLoad();
                    if (!shouldPersist(collection)) {
                        needBackup = true;
                        continue;
                    }
                    collections.add(collection);
                } catch (InvalidNbtFormatException e) {
                    MapFrontiers.LOGGER.warn("Skipping invalid personal collection at collections[{}]: {}", i, e.getMessage());
                    needBackup = true;
                }
            }
        } catch (Exception e) {
            MapFrontiers.LOGGER.warn("Failed to read personal_collections.dat: {}", e.getMessage());
            return true;
        }

        return needBackup;
    }

    private void writeToNBT(CompoundTag nbt, Collection<? extends CollectionData> collections, PlayerNameResolver nameResolver) {
        ListTag collectionsTagList = new ListTag();
        int skippedCollections = 0;
        for (CollectionData collection : collections) {
            try {
                CompoundTag collectionTag = new CompoundTag();
                collection.writeToNBT(collectionTag, nameResolver);
                collectionsTagList.add(collectionTag);
            } catch (RuntimeException e) {
                skippedCollections++;
                MapFrontiers.LOGGER.error("Skipping personal collection during local save because serialization failed. id={}, personal={}, lifetime={}",
                        collection.getId(), collection.getPersonal(), collection.getLifetime(), e);
            }
        }
        nbt.put("collections", collectionsTagList);
        nbt.putInt("Version", MapFrontiers.FRONTIER_DATA_VERSION);

        if (skippedCollections > 0) {
            MapFrontiers.LOGGER.warn("Local personal collection save skipped invalid entries. savedCollections={}, skippedCollections={}",
                    collectionsTagList.size(), skippedCollections);
        }
    }

    private LoadedFile loadFile(String filename) {
        File file = new File(modDir, filename);
        if (!file.exists()) {
            return new LoadedFile(FileLoadStatus.MISSING, new CompoundTag());
        }

        try (FileInputStream inputStream = new FileInputStream(file)) {
            return new LoadedFile(FileLoadStatus.LOADED, NbtIo.readCompressed(inputStream, NbtAccounter.unlimitedHeap()));
        } catch (Exception e) {
            MapFrontiers.LOGGER.error(e.getMessage(), e);
            return new LoadedFile(FileLoadStatus.FAILED, new CompoundTag());
        }
    }

    private static boolean shouldPersist(CollectionData collection) {
        return collection.getPersonal() && collection.isPersistent();
    }
}
