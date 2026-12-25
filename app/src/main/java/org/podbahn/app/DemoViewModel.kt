package org.podbahn.app

import android.os.SystemClock
import androidx.lifecycle.ViewModel

/** Holds the simulated device so a configuration change does not restart playback. */
class DemoViewModel : ViewModel() {
    private val device = DemoTransport(SystemClock::elapsedRealtime)
    private val hid = HidFraming(HidFraming.Definition(1, 6), HidFraming.Definition(2, 10))
    val session = PlayerSession { frame -> hid.decode(hid.encode(device.exchange(hid.decode(hid.encode(frame))))) }
}
