package org.podbahn.app;

/** Boundary for an upstream iAP engine once licensing and Android transport are resolved. */
interface AccessorySession extends AutoCloseable {
    enum State { DISCONNECTED, USB_DETECTED, PERMISSION_REQUIRED, NEGOTIATING, AUTH_REQUIRED, ACTIVE, FAILED }
    State state();
    @Override void close();
}
