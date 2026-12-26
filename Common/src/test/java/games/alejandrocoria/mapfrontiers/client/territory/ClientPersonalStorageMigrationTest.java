package games.alejandrocoria.mapfrontiers.client.territory;

import games.alejandrocoria.mapfrontiers.client.territory.collection.ClientLocalPersonalCollectionStore;
import games.alejandrocoria.mapfrontiers.client.territory.frontier.ClientLocalPersonalFrontierStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientPersonalStorageMigrationTest {
    private static final String FRONTIERS = ClientLocalPersonalFrontierStore.FILENAME;
    private static final String COLLECTIONS = ClientLocalPersonalCollectionStore.FILENAME;

    @TempDir
    Path directory;

    @Test
    void resumesPublishingAGroupWithoutTreatingItsOwnFilesAsAConflict() throws IOException {
        ClientPersonalStorageMigration migration = migration();
        Path source = migration.source();
        Path destination = migration.destination();
        Files.writeString(source.resolve(FRONTIERS), "frontiers");
        Files.writeString(source.resolve(COLLECTIONS), "collection with a frontier");
        Files.writeString(source.resolve(FRONTIERS + ".bak1"), "frontier backup");
        Files.writeString(destination.resolve("collection_ui_state.dat"), "existing preferences");

        migration.prepare();
        assertTrue(ClientPersonalStorageMigration.isPending(source));
        Files.copy(source.resolve(FRONTIERS), destination.resolve(FRONTIERS));

        assertTrue(new ClientPersonalStorageMigration(source, destination, "example.invalid:25565").resume());
        assertEquals("frontiers", Files.readString(destination.resolve(FRONTIERS)));
        assertEquals("collection with a frontier", Files.readString(destination.resolve(COLLECTIONS)));
        assertEquals("frontier backup", Files.readString(destination.resolve(FRONTIERS + ".bak1")));
        assertEquals("existing preferences", Files.readString(destination.resolve("collection_ui_state.dat")));
        assertFalse(Files.exists(source.resolve(FRONTIERS)));
        assertFalse(Files.exists(source.resolve(COLLECTIONS)));
        assertFalse(Files.exists(source.resolve(FRONTIERS + ".bak1")));
        assertFalse(Files.exists(source.resolve("migration_conflicts")));
        assertFalse(ClientPersonalStorageMigration.isPending(source));
    }

    @Test
    void aDestinationBackupIsEnoughToArchiveTheWholeSourceGroupOnce() throws IOException {
        ClientPersonalStorageMigration migration = migration();
        Path source = migration.source();
        Path destination = migration.destination();
        Files.writeString(source.resolve(FRONTIERS), "source frontiers");
        Files.writeString(source.resolve(COLLECTIONS), "source collections");
        Files.writeString(source.resolve(COLLECTIONS + "_old"), "source collections backup");
        Files.writeString(destination.resolve(COLLECTIONS + "_old"), "destination collections backup");

        migration.transfer();
        migration.transfer();

        try (var folders = Files.list(source.resolve("migration_conflicts"))) {
            var archives = folders.toList();
            assertEquals(1, archives.size());
            Path archive = archives.getFirst();
            assertEquals("source frontiers", Files.readString(archive.resolve(FRONTIERS)));
            assertEquals("source collections", Files.readString(archive.resolve(COLLECTIONS)));
            assertEquals("source collections backup", Files.readString(archive.resolve(COLLECTIONS + "_old")));
        }
        assertEquals("destination collections backup", Files.readString(destination.resolve(COLLECTIONS + "_old")));
        assertFalse(Files.exists(destination.resolve(FRONTIERS)));
        assertFalse(Files.exists(source.resolve(FRONTIERS)));
        assertFalse(Files.exists(source.resolve(COLLECTIONS)));
    }

    @Test
    void leavesAnUnrelatedSourceAndAChangedDestinationRecoverable() throws IOException {
        ClientPersonalStorageMigration migration = migration();
        Path source = migration.source();
        Path destination = migration.destination();
        Files.writeString(source.resolve(FRONTIERS), "source frontiers");
        Files.writeString(source.resolve(COLLECTIONS), "source collections");
        assertFalse(migration.resume());
        assertTrue(Files.exists(source.resolve(FRONTIERS)));

        migration.prepare();
        var otherServer = new ClientPersonalStorageMigration(source, destination, "other.invalid:25565");
        assertThrows(IOException.class, otherServer::resume);
        Files.writeString(destination.resolve(FRONTIERS), "unrelated destination copy");
        assertThrows(IOException.class, migration::resume);
        assertEquals("unrelated destination copy", Files.readString(destination.resolve(FRONTIERS)));
        assertEquals("source frontiers", Files.readString(source.resolve(FRONTIERS)));
        assertEquals("source collections", Files.readString(source.resolve(COLLECTIONS)));
        assertFalse(Files.exists(destination.resolve(COLLECTIONS)));
        assertTrue(ClientPersonalStorageMigration.isPending(source));
    }

    private ClientPersonalStorageMigration migration() throws IOException {
        Path source = Files.createDirectories(directory.resolve("Server/mapfrontiers"));
        Path destination = Files.createDirectories(directory.resolve("Server_world/mapfrontiers"));
        return new ClientPersonalStorageMigration(source, destination, "example.invalid:25565");
    }
}
