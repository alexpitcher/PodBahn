package org.podbahn.app;

import java.io.Closeable;
import java.io.IOException;

/**
 * Session-scoped boundary for a licensed accessory provider. The provider owns
 * protocol version, certificate paging and signing. Never persist or log messages.
 * Operations must honour the supplied remaining transaction deadline.
 */
interface AccessoryAuth extends Closeable {
    int deviceId();
    byte[] respond(byte[] generalPayload, int timeoutMs) throws IOException;
}
