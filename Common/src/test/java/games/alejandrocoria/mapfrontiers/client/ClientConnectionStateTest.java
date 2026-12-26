package games.alejandrocoria.mapfrontiers.client;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientConnectionStateTest {
    @Test
    void replacesTheConnectionAndIgnoresAnOldDisconnect() {
        ClientConnectionState state = new ClientConnectionState();
        Connection first = new Connection(PacketFlow.CLIENTBOUND);
        Connection second = new Connection(PacketFlow.CLIENTBOUND);

        state.beginConnection(first);
        state.resolveHandshake(false);
        assertTrue(state.endConnection(first));

        state.beginConnection(second);
        state.resolveHandshake(true);
        assertFalse(state.endConnection(first));
        assertSame(second, state.getConnection());
        assertTrue(state.isModOnServer());

        assertTrue(state.endConnection(second));
        assertFalse(state.endConnection(second));
        assertNull(state.getConnection());
        assertFalse(state.isHandshakeResolved());
    }

    @Test
    void returningToPlayRestartsTheHandshakeForTheSameConnection() {
        ClientConnectionState state = new ClientConnectionState();
        Connection connection = new Connection(PacketFlow.CLIENTBOUND);
        state.beginConnection(connection);
        state.resolveHandshake(true);

        state.beginConnection(connection);

        assertSame(connection, state.getConnection());
        assertFalse(state.isHandshakeResolved());
        assertTrue(state.endConnection(connection));
    }
}
