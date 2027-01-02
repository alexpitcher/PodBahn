package org.podbahn.app;

import java.io.IOException;

/** No mode change until the caller has verified ejection and the selected target. */
final class BootSequence {
    enum Stage { NEW, SWITCHING, WARMING, REOPENING, READY, FAILED }
    interface Port {
        void switchAfterEject() throws IOException;
        CarLink open() throws IOException;
        void settle(long millis) throws IOException;
    }
    Stage stage=Stage.NEW;

    synchronized CarLink connect(Port port, boolean disk, boolean ejected, boolean audio) throws IOException {
        if (stage!=Stage.NEW) throw new IOException("fresh discovery required");
        try {
            if (disk) {
                if (!ejected) throw new IOException("eject storage first");
                stage=Stage.SWITCHING;
                port.switchAfterEject();
                if (audio) {
                    stage=Stage.WARMING;
                    // Keep a control-only session while the Classic leaves disk mode.
                    try (CarLink warm=port.open()) {
                        warm.identifyBasic();
                        port.settle(25000);
                    } catch (IOException quiet) {
                        // It can stay silent for a while after the switch. Wait, then ask properly.
                        port.settle(25000);
                    }
                }
            }
            stage=Stage.REOPENING;
            CarLink ready=port.open();
            stage=Stage.READY;
            return ready;
        } catch (IOException | RuntimeException ex) {
            stage=Stage.FAILED;
            throw ex;
        }
    }
}
