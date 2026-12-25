package org.podbahn.app;

/** Evidence from one USB configuration. No inferred authentication or playback. */
final class CarUsbProfile {
    private boolean storage, hidIn, audioIn;
    private final StringBuilder routes = new StringBuilder();

    /** Call for every interface, including one without endpoints. */
    void seeInterface(int cls) {
        if (cls == 8) storage = true;
    }

    void inspect(int number, int alt, int cls, int sub, int address, int attributes, int packet) {
        seeInterface(cls);
        if ((address & 128) == 0 || (address & 15) == 0 || (packet & 2047) == 0) return;
        int transfer = attributes & 3;
        if (cls == 3 && transfer == 3) {
            hidIn = true;
            routes.append(" HID-IN");
        } else if (cls == 1 && sub == 2 && transfer == 1 && (attributes & 48) != 16) {
            // Exclude explicit feedback endpoints on playback-only interfaces.
            audioIn = true;
            routes.append(" AudioStreaming-IN");
        } else return;
        routes.append("(if=").append(number).append(",alt=").append(alt)
              .append(",ep=0x").append(Integer.toHexString(address)).append(")");
    }

    String describe(int value, int active) {
        String state = active < 0 ? "active unknown" : active == value ? "active" : "inactive";
        return "USB config " + value + " (" + state + ")" + (storage ? " storage" : "")
            + routes + (hidIn && audioIn ? " [control + capture candidate only]" : "") + "\n";
    }
}
