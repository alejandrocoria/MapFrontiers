package games.alejandrocoria.mapfrontiers.client.territory.frontier;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameRepository;
import games.alejandrocoria.mapfrontiers.common.identity.PlayerNameResolver;
import games.alejandrocoria.mapfrontiers.common.identity.nbt.PlayerReferenceNbtReadContext;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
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
public class ClientLocalPersonalFrontierStore {
    public static final String FILENAME = "personal_frontiers.dat";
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

    public ClientLocalPersonalFrontierStore(PlayerNameRepository playerNames, @Nullable File modDir) {
        this.playerNames = playerNames;
        this.modDir = modDir;
        playerReferenceReadContext = PlayerReferenceNbtReadContext.uuidOnly(playerNames);
    }

    public void bindDirectory(@Nullable File directory) {
        modDir = directory;
    }

    public List<FrontierData> loadFrontiers() {
        List<FrontierData> frontiers = new ArrayList<>();
        if (modDir == null) {
            return frontiers;
        }

        LoadedFile loadedFile = loadFile(FILENAME);
        if (loadedFile.status() == FileLoadStatus.LOADED && !loadedFile.tag().isEmpty()) {
            if (readFromNBT(loadedFile.tag(), frontiers, playerReferenceReadContext)) {
                NbtFileHelper.createBackup(modDir, FILENAME);
                saveFrontiers(frontiers);
            }
        }

        return frontiers;
    }

    public boolean saveFrontiers(Collection<? extends FrontierData> frontiers) {
        return saveFrontiers(frontiers, playerNames);
    }

    private boolean saveFrontiers(Collection<? extends FrontierData> frontiers, PlayerNameResolver nameResolver) {
        if (modDir == null) {
            return false;
        }

        List<? extends FrontierData> persistentPersonalFrontiers = frontiers.stream()
                .filter(ClientLocalPersonalFrontierStore::shouldPersist)
                .toList();

        CompoundTag nbtFrontiers = new CompoundTag();
        writeToNBT(nbtFrontiers, persistentPersonalFrontiers, nameResolver);
        return NbtFileHelper.saveCompressedNbtSafely(modDir, FILENAME, nbtFrontiers);
    }

    public boolean saveOwnedFrontierMirror(Collection<? extends FrontierData> frontiers, PlayerId currentPlayer) {
        if (modDir == null) {
            return false;
        }

        List<FrontierData> ownedFrontiers = frontiers.stream()
                .filter(ClientLocalPersonalFrontierStore::shouldPersist)
                .filter(frontier -> frontier.getOwner().equals(currentPlayer))
                .map(FrontierData.class::cast)
                .toList();

        Set<UUID> seenIds = new HashSet<>();
        for (FrontierData frontier : ownedFrontiers) {
            seenIds.add(frontier.getId());
        }

        try (PlayerNameRepository preservedPlayerNames = new PlayerNameRepository()) {
            List<FrontierData> mergedFrontiers = new ArrayList<>();
            LoadedFile existingFile = loadFile(FILENAME);
            if (existingFile.status() == FileLoadStatus.FAILED) {
                NbtFileHelper.createBackup(modDir, FILENAME);
            } else if (existingFile.status() == FileLoadStatus.LOADED && !existingFile.tag().isEmpty()) {
                List<FrontierData> existingFrontiers = new ArrayList<>();
                boolean needBackup = readFromNBT(existingFile.tag(), existingFrontiers,
                        PlayerReferenceNbtReadContext.uuidOnly(preservedPlayerNames));
                if (needBackup) {
                    NbtFileHelper.createBackup(modDir, FILENAME);
                }
                for (FrontierData existing : existingFrontiers) {
                    if (!existing.getOwner().equals(currentPlayer) && seenIds.add(existing.getId())) {
                        mergedFrontiers.add(existing);
                    }
                }
            }

            mergedFrontiers.addAll(ownedFrontiers);

            PlayerNameResolver nameResolver = playerId -> {
                String resolved = playerNames.resolveName(playerId);
                return resolved != null ? resolved : preservedPlayerNames.resolveName(playerId);
            };
            return saveFrontiers(mergedFrontiers, nameResolver);
        }
    }

    public void clear() {
        saveFrontiers(List.of());
    }

    private boolean readFromNBT(CompoundTag nbt, List<FrontierData> frontiers,
                                PlayerReferenceNbtReadContext readContext) {
        boolean needBackup = false;
        try {
            int version = nbt.getIntOr("Version", 0);
            if (version == 0) {
                MapFrontiers.LOGGER.warn("Data version in personal_frontiers not found, expected {}", MapFrontiers.FRONTIER_DATA_VERSION);
                needBackup = true;
            } else if (version > MapFrontiers.FRONTIER_DATA_VERSION) {
                MapFrontiers.LOGGER.warn("Data version in personal_frontiers higher than expected. The mod uses {}", MapFrontiers.FRONTIER_DATA_VERSION);
                needBackup = true;
            }

            ListTag frontiersTagList = nbt.getListOrEmpty("frontiers");
            for (int i = 0; i < frontiersTagList.size(); ++i) {
                try {
                    CompoundTag frontierTag = NbtReadHelper.requireCompound(frontiersTagList, i, "frontiers");
                    FrontierData.NbtReadResult result = FrontierData.readFromNBT(frontierTag, version, readContext);
                    FrontierData frontier = result.frontier();
                    needBackup |= result.changedDuringLoad();
                    if (!shouldPersist(frontier)) {
                        needBackup = true;
                        continue;
                    }
                    frontiers.add(frontier);
                } catch (InvalidNbtFormatException e) {
                    MapFrontiers.LOGGER.warn("Skipping invalid personal frontier at frontiers[{}]: {}", i, e.getMessage());
                    needBackup = true;
                }
            }
        } catch (Exception e) {
            MapFrontiers.LOGGER.warn("Failed to read personal_frontiers.dat: {}", e.getMessage());
            return true;
        }

        return needBackup;
    }

    private void writeToNBT(CompoundTag nbt, Collection<? extends FrontierData> frontiers, PlayerNameResolver nameResolver) {
        ListTag frontiersTagList = new ListTag();
        int skippedFrontiers = 0;
        for (FrontierData frontier : frontiers) {
            try {
                CompoundTag frontierTag = new CompoundTag();
                frontier.writeToNBT(frontierTag, nameResolver);
                frontiersTagList.add(frontierTag);
            } catch (RuntimeException e) {
                skippedFrontiers++;
                MapFrontiers.LOGGER.error("Skipping personal frontier during local save because serialization failed. id={}, personal={}, lifetime={}",
                        frontier.getId(), frontier.getPersonal(), frontier.getLifetime(), e);
            }
        }
        nbt.put("frontiers", frontiersTagList);
        nbt.putInt("Version", MapFrontiers.FRONTIER_DATA_VERSION);

        if (skippedFrontiers > 0) {
            MapFrontiers.LOGGER.warn("Local personal frontier save skipped invalid entries. savedFrontiers={}, skippedFrontiers={}",
                    frontiersTagList.size(), skippedFrontiers);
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

    private static boolean shouldPersist(FrontierData frontier) {
        return frontier.getPersonal() && frontier.isPersistent();
    }
}
