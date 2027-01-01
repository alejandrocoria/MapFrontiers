package games.alejandrocoria.mapfrontiers.common.settings;

import games.alejandrocoria.mapfrontiers.common.identity.PlayerId;
import games.alejandrocoria.mapfrontiers.common.territory.collection.CollectionData;
import games.alejandrocoria.mapfrontiers.common.territory.frontier.FrontierData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsProfileTest {
    private static final PlayerId OWNER = new PlayerId(new UUID(0L, 1L));
    private static final PlayerId OTHER_PLAYER = new PlayerId(new UUID(0L, 2L));

    @Test
    void vanillaServerAvailableActionsRequirePersonalOwnership() {
        FrontierData personalFrontier = new FrontierData(OWNER);
        personalFrontier.setPersonal(true);

        SettingsProfile.AvailableActions ownerActions = SettingsProfile.getAvailableActions(null, personalFrontier, OWNER, false);
        assertTrue(ownerActions.canUpdate);
        assertTrue(ownerActions.canDelete);
        assertFalse(ownerActions.canShare);

        SettingsProfile.AvailableActions otherActions = SettingsProfile.getAvailableActions(null, personalFrontier, OTHER_PLAYER, false);
        assertFalse(otherActions.canUpdate);
        assertFalse(otherActions.canDelete);
        assertFalse(otherActions.canShare);

        FrontierData globalFrontier = new FrontierData(OWNER);
        globalFrontier.setPersonal(false);
        SettingsProfile.AvailableActions globalActions = SettingsProfile.getAvailableActions(null, globalFrontier, OWNER, false);
        assertFalse(globalActions.canUpdate);
        assertFalse(globalActions.canDelete);
        assertFalse(globalActions.canShare);
    }

    @Test
    void moddedServerWithoutProfileDisablesActions() {
        FrontierData personalFrontier = new FrontierData(OWNER);
        personalFrontier.setPersonal(true);

        SettingsProfile.AvailableActions actions = SettingsProfile.getAvailableActions(null, personalFrontier, OWNER, true);
        assertFalse(actions.canUpdate);
        assertFalse(actions.canDelete);
        assertFalse(actions.canShare);
    }

    @Test
    void personalCollectionUpdateRequiresOwnership() {
        CollectionData collection = new CollectionData(OWNER);
        collection.setPersonal(true);

        assertTrue(SettingsProfile.canUpdateCollection(null, collection, OWNER));
        assertFalse(SettingsProfile.canUpdateCollection(null, collection, OTHER_PLAYER));
    }
}
