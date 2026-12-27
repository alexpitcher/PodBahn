package org.podbahn.app

import android.app.Application
import android.content.Context
import android.os.SystemClock

/** Holds the one live session, so rotation and repeated launches reuse it. */
class PodBahnApp : Application() {
    @get:JvmName("health")
    internal val health = SessionHealth(SystemClock::elapsedRealtime)
    private var live: LiveController? = null

    override fun onCreate() {
        super.onCreate()
        health.mirror { android.util.Log.i("PodBahn", it) }
    }

    @get:JvmName("controller")
    internal val controller: LiveController
        get() = live ?: LiveController(this, hardware(this), health).also { live = it }

    /** Tests replace the hardware before the first screen asks for the controller. */
    internal fun replaceController(replacement: LiveController?) { live = replacement }

    internal companion object {
        var hardware: (Context) -> Hardware = { AndroidHardware(it) }
    }
}
