package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.MapFrontiers;
import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import games.alejandrocoria.mapfrontiers.common.util.NbtFileHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

record ClientPersonalStorageMigration(Path source, Path destination, String serverAddress) {
    private static final String JOURNAL = ".personal_migration";
    private static final String STAGING_PREFIX = ".personal_migration-";
    private static final String CONFLICTS = "migration_conflicts";
    private static final List<String> PERSONAL_FILES = Stream.of(
                    ClientLocalPersonalFrontierStore.FILENAME, ClientLocalPersonalCollectionStore.FILENAME)
            .flatMap(filename -> Arrays.stream(NbtFileHelper.relatedFilenames(filename)))
            .toList();

    static boolean isPending(Path source) {
        return Files.exists(source.resolve(JOURNAL), NOFOLLOW_LINKS);
    }

    boolean hasSourceFiles() {
        return !existingPersonalFiles(source).isEmpty();
    }

    void transfer() throws IOException {
        if (!isPending(source)) {
            prepare();
        }
        if (isPending(source) && !resume()) {
            throw new IOException("Another personal territory migration is pending in " + source);
        }
    }

    void prepare() throws IOException {
        List<String> files = existingPersonalFiles(source);
        if (files.isEmpty()) {
            return;
        }

        checkDirectories();
        for (String filename : files) {
            requireRegularFile(source.resolve(filename));
        }

        String archive = "";
        if (hasDestinationData()) {
            Path conflicts = source.resolve(CONFLICTS);
            checkDirectory(conflicts);
            long timestamp = System.currentTimeMillis();
            while (Files.exists(conflicts.resolve(Long.toString(timestamp)), NOFOLLOW_LINKS)) {
                ++timestamp;
            }
            archive = Long.toString(timestamp);
        }

        Path staging = Files.createTempDirectory(source, STAGING_PREFIX);
        Properties journal = new Properties();
        journal.setProperty("server", serverAddress);
        journal.setProperty("destination", destination.getParent().getFileName().toString());
        journal.setProperty("staging", staging.getFileName().toString());
        journal.setProperty("archive", archive);
        journal.setProperty("files", String.join(",", files));
        Path temporaryJournal = staging.resolve("journal.tmp");
        try (var output = Files.newOutputStream(temporaryJournal)) {
            journal.store(output, null);
        }
        Files.move(temporaryJournal, source.resolve(JOURNAL));
    }

    boolean resume() throws IOException {
        if (!isPending(source)) {
            return false;
        }

        checkDirectories();
        Path journalPath = source.resolve(JOURNAL);
        requireRegularFile(journalPath);
        Properties journal = new Properties();
        try (var input = Files.newInputStream(journalPath)) {
            journal.load(input);
        }
        if (!destination.getParent().getFileName().toString().equals(journal.getProperty("destination"))) {
            return false;
        }
        if (!serverAddress.equals(journal.getProperty("server"))) {
            throw new IOException("Personal territory migration belongs to a different server");
        }

        String stagingName = journal.getProperty("staging", "");
        String archive = journal.getProperty("archive", "");
        List<String> files = List.of(journal.getProperty("files", "").split(",", -1));
        if (!stagingName.matches("\\.personal_migration-[0-9]+") || !archive.matches("[0-9]*")
                || !PERSONAL_FILES.containsAll(files)) {
            throw new IOException("Invalid personal territory migration journal " + journalPath);
        }

        Path staging = source.resolve(stagingName);
        Path target = archive.isEmpty() ? destination : source.resolve(CONFLICTS).resolve(archive);
        checkDirectory(staging);
        if (!archive.isEmpty()) {
            checkDirectory(target.getParent());
        }
        checkDirectory(target);
        if (!files.containsAll(existingPersonalFiles(source)) || !files.containsAll(existingPersonalFiles(target))
                || (archive.isEmpty() && !existingPersonalFiles(legacyDestination()).isEmpty())) {
            throw new IOException("Unexpected personal territory files while resuming migration");
        }

        // Keep the staged group until every destination file is present and the originals have been retired.
        Files.createDirectories(staging);
        Path temporaryFile = staging.resolve("file.tmp");
        for (String filename : files) {
            Path original = source.resolve(filename);
            Path staged = staging.resolve(filename);
            if (Files.notExists(staged, NOFOLLOW_LINKS)) {
                requireRegularFile(original);
                Files.copy(original, temporaryFile, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporaryFile, staged);
            }
            requireRegularFile(staged);
            if (Files.exists(original, NOFOLLOW_LINKS)) {
                requireMatchingFiles(staged, original);
            }
            Path published = target.resolve(filename);
            if (Files.exists(published, NOFOLLOW_LINKS)) {
                requireMatchingFiles(staged, published);
            }
        }

        Files.createDirectories(target);
        for (String filename : files) {
            Path published = target.resolve(filename);
            if (Files.notExists(published, NOFOLLOW_LINKS)) {
                Files.copy(staging.resolve(filename), temporaryFile, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporaryFile, published);
            }
            requireMatchingFiles(staging.resolve(filename), published);
        }

        for (String filename : files) {
            Path original = source.resolve(filename);
            if (Files.exists(original, NOFOLLOW_LINKS)) {
                requireMatchingFiles(staging.resolve(filename), original);
                Files.delete(original);
            }
        }
        Files.delete(journalPath);
        try {
            for (String filename : files) {
                Files.deleteIfExists(staging.resolve(filename));
            }
            Files.deleteIfExists(temporaryFile);
            Files.delete(staging);
        } catch (IOException e) {
            MapFrontiers.LOGGER.warn("Could not clean up personal territory migration staging at {}", staging, e);
        }
        if (archive.isEmpty()) {
            MapFrontiers.LOGGER.info("Moved personal territory files from {} to {}", source, target);
        } else {
            MapFrontiers.LOGGER.warn("Personal territory files already exist in {}. Preserved the source files at {}", destination, target);
        }
        return true;
    }

    private boolean hasDestinationData() {
        return !existingPersonalFiles(destination).isEmpty() || !existingPersonalFiles(legacyDestination()).isEmpty();
    }

    private Path legacyDestination() {
        return destination.resolveSibling(ClientMapFrontiersStorageHelper.LEGACY_MOD_DIR_NAME);
    }

    private void checkDirectories() throws IOException {
        checkDirectory(source.getParent());
        checkDirectory(destination.getParent());
        checkDirectory(source);
        checkDirectory(destination);
        if (Files.exists(destination) && Files.isSameFile(source, destination)) {
            throw new IOException("Personal territory migration paths refer to the same directory");
        }
    }

    private static List<String> existingPersonalFiles(Path directory) {
        return PERSONAL_FILES.stream().filter(filename -> Files.exists(directory.resolve(filename), NOFOLLOW_LINKS)).toList();
    }

    private static void checkDirectory(Path directory) throws IOException {
        if (Files.exists(directory, NOFOLLOW_LINKS) && !Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            throw new IOException("Expected a directory at " + directory);
        }
    }

    private static void requireRegularFile(Path file) throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            throw new IOException("Expected a regular file at " + file);
        }
    }

    private static void requireMatchingFiles(Path staged, Path file) throws IOException {
        requireRegularFile(file);
        if (Files.mismatch(staged, file) != -1) {
            throw new IOException("Personal territory migration file differs from staged copy: " + file);
        }
    }
}
