package org.podbahn.app;

import java.util.Locale;

/** Pure formatting and classification; USB descriptors never prove iAP compatibility. */
final class UsbReport {
    static final int APPLE_VID = 0x05ac;
    static boolean isApple(int vendorId) { return vendorId == APPLE_VID; }
    static String hex16(int value) { return String.format(Locale.ROOT, "%04X", value & 0xffff); }
    static String endpointType(int value) {
        switch (value) {
            case 0: return "control";
            case 1: return "isochronous";
            case 2: return "bulk";
            case 3: return "interrupt";
            default: return "unknown";
        }
    }
    static String interfaceKind(int code) {
        switch (code) {
            case 1: return "audio";
            case 3: return "HID";
            case 8: return "mass storage";
            case 255: return "vendor-specific";
            default: return "class " + code;
        }
    }
    /** Descriptor types and lengths are not logged raw: no arbitrary vendor payloads or strings. */
    static String descriptorSummary(byte[] bytes) {
        if (bytes == null) return "unavailable";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < bytes.length;) {
            if (bytes.length - i < 2) return result + "truncated";
            int length = bytes[i] & 255;
            if (length < 2 || length > bytes.length - i) return result + "malformed";
            result.append(String.format(Locale.ROOT, "type=%02X length=%d; ", bytes[i+1] & 255, length));
            i += length;
        }
        return result.toString();
    }
    private UsbReport() {}
}
