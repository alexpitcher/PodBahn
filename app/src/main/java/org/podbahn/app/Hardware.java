package org.podbahn.app;

import java.io.IOException;
import java.util.List;

/** The transport boundary. The app uses AndroidHardware; tests script a device here. */
interface Hardware {
    final class Device {
        final String key;
        final int product;
        Device(String key,int product) { this.key=key; this.product=product; }
    }
    /** May be called on any thread. */
    interface Listener {
        void usbChanged();
        /** The permission question was answered. Ask permitted() for the outcome. */
        void permissionAnswered();
    }
    /** How the iPod's sound reaches the car, or why it cannot. */
    final class Audio {
        final PcmRoute.Factory streams;
        final String problem;
        private Audio(PcmRoute.Factory streams,String problem) { this.streams=streams; this.problem=problem; }
        static Audio through(PcmRoute.Factory streams) { return new Audio(streams,null); }
        static Audio unavailable(String problem) { return new Audio(null,problem); }
    }
    void watch(Listener listener);
    /** Apple devices only. */
    List<Device> devices();
    boolean permitted(Device device);
    void requestPermission(Device device);
    ConnectPlan.Inspection inspect(Device device) throws IOException;
    BootSequence.Port port(Device device,int config,int iface);
    boolean audioPermitted();
    Audio audio();
    /** How long to let the host finish mounting before trusting that storage is released. */
    default long settleMillis() { return 4000; }
    /** How long a disk may take to be listed as a volume. */
    default long appearMillis() { return 15000; }
    /** How long a listed volume may take to be checked and mounted. */
    default long checkMillis() { return 90000; }
    /** How long a USB audio input device may take to appear after the HID session starts. */
    default long audioAppearMillis() { return 20000; }
}
