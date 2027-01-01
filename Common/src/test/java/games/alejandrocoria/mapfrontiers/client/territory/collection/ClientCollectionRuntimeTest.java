package games.alejandrocoria.mapfrontiers.client.territory.collection;

import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClientCollectionRuntimeTest {
    @Test
    void copiedPersonalCollectionLookupMatchesOnlyOwnedCollections() {
        PlayerId firstPlayer = new PlayerId(new UUID(0L, 1L));
        PlayerId secondPlayer = new PlayerId(new UUID(0L, 2L));
        UUID sourceCollectionId = UUID.randomUUID();

        CollectionData firstCopied = new CollectionData(firstPlayer);
        firstCopied.setId(UUID.randomUUID());
        firstCopied.setPersonal(true);
        firstCopied.setCopiedFrom(sourceCollectionId, new PlayerId(new UUID(0L, 3L)));

        ClientCollectionRuntime runtime = new ClientCollectionRuntime();
        runtime.onCollectionUpserted(firstCopied);

        assertNull(runtime.getPersonalCollectionCopiedFrom(sourceCollectionId, secondPlayer));
        CollectionData ownedMatch = runtime.getPersonalCollectionCopiedFrom(sourceCollectionId, firstPlayer);
        assertEquals(firstCopied.getId(), ownedMatch.getId());
    }
}
