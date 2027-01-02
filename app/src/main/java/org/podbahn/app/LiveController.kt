package org.podbahn.app

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.podbahn.app.ui.BrowseTab
import org.podbahn.app.ui.LibraryQuery
import org.podbahn.app.ui.LibraryRow
import org.podbahn.app.ui.Listing
import org.podbahn.app.ui.PlayerActions
import org.podbahn.app.ui.PlayerUiState
import org.podbahn.app.ui.Remedy
import org.podbahn.app.ui.Stage
import java.io.IOException

/**
 * The one owner of the live connection, for the whole process. State is changed on the main
 * thread only; USB work runs on a worker that belongs to a single connection attempt.
 */
internal class LiveController(context: Context, private val hardware: Hardware, val health: SessionHealth) : PlayerActions {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** Bundled at assets/accessory_cert.bin on branches that carry one; absent on main,
     * where this always returns null and the app behaves exactly as without it. */
    private val replayAuth: AccessoryAuth? by lazy {
        try {
            val cert = app.assets.open("accessory_cert.bin").use { it.readBytes() }
            CoprocessorAuth(ReplayAuthBus(cert, 0x200))
        } catch (e: IOException) {
            null
        }
    }

    var ui by mutableStateOf(IDLE)
        private set

    /** One connection attempt and, if it succeeds, its session. */
    private class Connection(val device: Hardware.Device) {
        val thread = HandlerThread("podbahn-source").apply { start() }
        val worker = Handler(thread.looper)
        @Volatile var source: CarSource? = null
        @Volatile var cancelled = false
        @Volatile var shown: LibraryQuery? = null
        val loading = HashSet<Pair<LibraryQuery, Int>>() // main thread
        val art = ArtworkCache(8 * 1024 * 1024)
        val artSession = art.newSession()
        var artFor: String? = null // worker
        var soundProblem: String? = null
        var silentSince = 0L
    }

    private var connection: Connection? = null
    private var watching = false
    private var requested: String? = null
    private var denied: String? = null
    private var blocked: String? = null
    private var chosen: String? = null
    private var choices = emptyList<Hardware.Device>()
    private var askedAudio = false
    private var switchedAt = 0L
    private var demo: DemoSession? = null

    /** Asked for by the screen that owns the permission dialog. */
    var onStorageSettings: () -> Unit = {}
    var onDebug: () -> Unit = {}
    var onLeaveDemo: () -> Unit = {}

    /** A device is in use, or being connected. */
    val active: Boolean get() = connection != null

    /** Runs the Debug screen's full endpoint sweep against the live session, if there is one.
     * Safe to call from any thread; onDone always runs on the main thread afterwards. */
    fun sweep(onDone: Runnable = Runnable {}) {
        val current = connection
        if (current == null) { main.post(onDone); return }
        current.worker.post {
            current.source?.let { if (!current.cancelled) it.sweep() }
            main.post(onDone)
        }
    }

    fun start() {
        if (!watching) {
            watching = true
            hardware.watch(object : Hardware.Listener {
                override fun usbChanged() { main.post { discover() } }
                override fun permissionAnswered() { main.post { answered() } }
            })
        }
        discover()
    }

    private fun answered() {
        val key = requested ?: return
        requested = null
        val device = hardware.devices().firstOrNull { it.key == key }
        if (device != null && !hardware.permitted(device)) {
            health.note("USB permission denied")
            denied = key
            ui = PlayerUiState(Stage.BLOCKED, "USB access was not allowed",
                "PodBahn needs it to talk to the iPod.", Remedy.RETRY)
        } else {
            health.note("USB permission granted")
            discover()
        }
    }

    /** Safe to call at any time: a repeated intent or event never starts a second session. */
    fun discover() {
        val devices = hardware.devices()
        var lost = false
        connection?.let { current ->
            if (devices.any { it.key == current.device.key }) return
            end(current, detached = true)
            lost = true
        }
        if (devices.isEmpty()) {
            requested = null; denied = null; blocked = null; chosen = null
            if (lost) unplugged()
            else if (ui.stage != Stage.DEMO && ui.stage != Stage.UNPLUGGED) ui = IDLE
            return
        }
        if (lost) unplugged()
        val device = devices.firstOrNull { it.key == chosen } ?: devices.singleOrNull()
        if (device == null) {
            choices = devices
            leaveDemoSession()
            ui = PlayerUiState(Stage.CHOOSE, "Which iPod?", "More than one Apple device is connected.",
                choices = devices.mapIndexed { i, d -> "Device ${i + 1} · ${"%04X".format(d.product)}" })
            return
        }
        if (device.key == blocked || device.key == denied) return
        leaveDemoSession()
        if (!hardware.permitted(device)) {
            if (requested == device.key) return
            requested = device.key
            health.note("device found: product=%04x, requesting USB permission".format(device.product))
            ui = PlayerUiState(Stage.PERMISSION, "Allow USB access", "Accept the system prompt to read the iPod.")
            hardware.requestPermission(device)
            return
        }
        requested = null
        health.note("device found: product=%04x, permission already granted".format(device.product))
        connect(device)
    }

    private fun unplugged() {
        ui = PlayerUiState(Stage.UNPLUGGED, "iPod disconnected", "Plug it back in to carry on.")
    }

    override fun retry() {
        blocked = null; denied = null; requested = null; switchedAt = 0
        connection?.let { end(it, detached = false) }
        discover()
    }

    override fun choose(index: Int) {
        chosen = choices.getOrNull(index)?.key ?: return
        discover()
    }

    fun audioPermissionAnswered() {
        askedAudio = true
        ui = IDLE
        discover()
    }

    private fun end(current: Connection, detached: Boolean) {
        current.cancelled = true
        connection = null
        val source = current.source
        if (detached) {
            health.end(SessionHealth.Terminal.DETACHED, null)
            source?.detached()
        } else source?.close()
        current.thread.quitSafely()
    }

    private fun publish(current: Connection, change: (PlayerUiState) -> PlayerUiState) {
        main.post { if (connection === current) ui = change(ui) }
    }

    private fun connect(device: Hardware.Device) {
        val current = Connection(device)
        connection = current
        health.begin()
        ui = PlayerUiState(Stage.CONNECTING, "Connecting", "Reading the iPod…")
        current.worker.post { attempt(current) }
    }

    private fun progress(current: Connection, detail: String) {
        publish(current) { it.copy(stage = Stage.CONNECTING, headline = "Connecting", detail = detail) }
    }

    private fun stop(current: Connection, headline: String, detail: String, remedy: Remedy = Remedy.RETRY) {
        main.post {
            if (connection !== current) return@post
            end(current, detached = false)
            // Gone rather than refused: the next attach starts again by itself.
            if (hardware.devices().none { it.key == current.device.key }) {
                unplugged()
                discover()
                return@post
            }
            blocked = current.device.key
            ui = PlayerUiState(Stage.BLOCKED, headline, detail, remedy)
        }
    }

    private fun block(current: Connection, why: ConnectPlan.Block) {
        health.end(SessionHealth.Terminal.FAILED, IOException("blocked: $why"))
        when (why) {
            ConnectPlan.Block.MODE_UNKNOWN -> stop(current, "USB mode unknown",
                "Android would not say which mode the iPod is in. Unplug it, plug it in again and retry.")
            ConnectPlan.Block.NO_CONTROL -> stop(current, "No control interface",
                "This device is not offering accessory control. See Debug for what it did offer.")
            ConnectPlan.Block.AMBIGUOUS -> stop(current, "Unexpected USB layout",
                "There is more than one possible control interface, so PodBahn will not guess.")
            ConnectPlan.Block.STORAGE_UNSUPPORTED -> stop(current, "iPod is in disk mode",
                "Only the iPod Classic can be switched out of disk mode by PodBahn.")
            ConnectPlan.Block.STORAGE_PASSTHROUGH -> stop(current, "iPod is in disk mode",
                "An emulator cannot tell whether the computer has released the disk. Eject it, quit the emulator and use the Mac harness.")
            ConnectPlan.Block.STORAGE_MOUNTED -> stop(current, "Eject the iPod storage",
                "Eject removable storage in Android settings, then retry. PodBahn never switches a mounted disk.",
                Remedy.STORAGE_SETTINGS)
        }
    }

    private fun attempt(current: Connection) {
        try {
            var seen = hardware.inspect(current.device)
            health.reached("USB inspected")
            // Wait for Android to finish picking the disk up before judging whether it is released.
            val started = SystemClock.elapsedRealtime()
            while (!current.cancelled && ConnectPlan.settling(seen)) {
                val limit = if (seen.removableVolumes.isEmpty()) hardware.appearMillis() else hardware.checkMillis()
                if (SystemClock.elapsedRealtime() - started >= limit) break
                progress(current, "Waiting for Android to finish reading the iPod's storage…")
                SystemClock.sleep(250)
                seen = hardware.inspect(current.device)
            }
            if (current.cancelled) return
            health.note("product=%04x active_config=%d configs_seen=%d volumes=%s".format(
                seen.product, seen.active, seen.configs.size, seen.removableVolumes))
            for (c in seen.configs) health.note(
                "  config %d: %d interface(s), classes=%s".format(
                    c.id, c.interfaces.size, c.interfaces.joinToString(",") { it.cls.toString() }))
            var plan = ConnectPlan.decide(seen)
            health.note("plan: block=${plan.block} config=${plan.config} iface=${plan.iface} switching=${plan.switching} capture=${plan.capture}")
            if (plan.block != null) return block(current, plan.block)
            if (plan.capture && !hardware.audioPermitted() && !askedAudio) {
                main.post {
                    if (connection !== current) return@post
                    end(current, detached = false)
                    ui = PlayerUiState(Stage.AUDIO_PERMISSION, "Allow audio",
                        "Android calls it recording: it is how the iPod's USB sound reaches the speakers. Nothing is saved.")
                }
                return
            }
            if (plan.switching) {
                if (switchedAt != 0L && SystemClock.elapsedRealtime() - switchedAt < 60_000) {
                    health.end(SessionHealth.Terminal.FAILED, IOException("returned to disk mode"))
                    return stop(current, "Still in disk mode",
                        "The iPod came back as a disk after switching. Unplug it before trying again.")
                }
                progress(current, "Checking the storage is released…")
                SystemClock.sleep(hardware.settleMillis())
                seen = hardware.inspect(current.device)
                health.note("re-inspect before switch: active_config=${seen.active} volumes=${seen.removableVolumes}")
                plan = ConnectPlan.decide(seen)
                health.note("plan after re-inspect: block=${plan.block} config=${plan.config} iface=${plan.iface}")
                if (plan.block != null) return block(current, plan.block)
            }
            val audio = plan.capture && hardware.audioPermitted()
            progress(current, when {
                plan.switching && audio -> "Leaving disk mode. This takes about half a minute…"
                plan.switching -> "Leaving disk mode…"
                else -> "Starting the accessory session…"
            })
            if (plan.switching) switchedAt = SystemClock.elapsedRealtime()
            health.note("opening port: config=${plan.config} iface=${plan.iface} switching=${plan.switching} storage_released=${ConnectPlan.released(seen.removableVolumes)}")
            val port = hardware.port(current.device, plan.config, plan.iface)
            var link = BootSequence().connect(port, plan.switching,
                ConnectPlan.released(seen.removableVolumes), audio)
            health.reached("HID interface open")
            // What to ask for, most capable first. Later entries are only for a refused identification.
            val offers = buildList {
                if (audio) { add(44100 to true); add(44100 to false) }
                add(0 to true); add(0 to false)
            }
            var offer = 0
            while (true) {
                if (current.cancelled) { link.close(); return }
                val (rate, seeking) = offers[offer]
                link.configure(replayAuth, rate != 0)
                if (seeking) link.offerSeeking()
                val source = CarSource(app, current.worker, link, health)
                source.listen(listener(current, source))
                current.source = source
                try {
                    source.select(rate)
                    current.soundProblem = when {
                        !plan.capture -> "the iPod offers no USB audio"
                        !hardware.audioPermitted() -> "audio permission was not granted"
                        rate == 0 -> "the iPod refused USB audio"
                        else -> null
                    }
                    break
                } catch (e: IOException) {
                    val auth = link.state() == CarLink.State.AUTH_REQUIRED
                    val noAudio = e.message.orEmpty().contains("unsupported audio event")
                    val refused = auth || noAudio || e.message.orEmpty().contains("general command refused")
                    current.source = null
                    // An authentication demand will not go away by asking for less audio or seeking.
                    health.note("offer rate=$rate seeking=$seeking failed: ${e.message}")
                    offer = if (auth || noAudio && rate != 0) offers.indexOfFirst { it.first == 0 }.let { if (it > offer) it else offers.size }
                            else offer + 1
                    if (!refused || current.cancelled || offer >= offers.size) {
                        if (auth) return stop(current, "This iPod requires authentication",
                            "It asked PodBahn to prove it is a licensed accessory, which PodBahn cannot do.")
                        return stop(current, "The iPod did not connect",
                            "It stopped at: ${health.report().lineSequence().firstOrNull { it.startsWith("Last stage") }?.substringAfter(": ")}. Debug has the report.")
                    }
                    health.retry("trying again with less")
                    link = port.open()
                }
            }
            val source = current.source ?: return
            if (current.cancelled) { source.close(); return }
            if (current.soundProblem != null) health.route("control only: ${current.soundProblem}")
            publish(current) { it.copy(stage = Stage.LIVE, headline = "", detail = "") }
            source.probeSeeking()
            routeAudio(current, source, SystemClock.elapsedRealtime())
        } catch (e: Exception) {
            if (current.cancelled) return
            health.end(SessionHealth.Terminal.FAILED, e)
            val detail = when {
                e.message.orEmpty().contains("eject") -> "Android still has the iPod's storage. Eject it, then retry."
                else -> "Unplug the iPod, plug it in again and retry. Debug has the report."
            }
            stop(current, "The iPod did not connect", detail)
        }
    }

    /** The USB audio device can appear a good while after the HID session, or never. */
    private fun routeAudio(current: Connection, source: CarSource, started: Long) {
        if (current.cancelled || !source.open() || current.soundProblem != null) return sound(current, source)
        val audio = hardware.audio()
        if (audio.streams == null) {
            health.note("audio wait: ${audio.problem}")
            if (SystemClock.elapsedRealtime() - started < hardware.audioAppearMillis())
                current.worker.postDelayed({ routeAudio(current, source, started) }, 1000)
            else {
                current.soundProblem = audio.problem
                health.route("control only: ${audio.problem}")
            }
        } else try {
            source.route(audio.streams, 1f)
        } catch (e: IOException) {
            current.soundProblem = e.message
            health.route("failed: ${e.message}")
        }
        sound(current, source)
    }

    private fun sound(current: Connection, source: CarSource) {
        val problem = current.soundProblem ?: source.audioFailure()?.let { "audio stopped: ${it.message}" }
        publish(current) {
            val silent = it.playing && problem == null && source.frames() == 0L && current.silentSince != 0L &&
                SystemClock.elapsedRealtime() - current.silentSince > 4000
            it.copy(sound = if (problem == null) "USB AUDIO" else "CONTROL ONLY",
                detail = when {
                    problem != null -> "No sound through this device: $problem."
                    silent -> "No sound is arriving from the iPod."
                    else -> ""
                })
        }
    }

    private fun listener(current: Connection, source: CarSource) = object : CarSource.Listener {
        override fun onSnapshot(snapshot: PlayerSession.Snapshot) {
            if (current.cancelled) return
            val index = if (snapshot.index == PlayerSession.NO_TRACK) -1 else snapshot.index.toInt()
            val track = "${snapshot.index}\u0000${snapshot.album}\u0000${snapshot.title}"
            val changed = track != current.artFor
            current.artFor = track
            if (snapshot.playing && current.silentSince == 0L) current.silentSince = SystemClock.elapsedRealtime()
            if (!snapshot.playing) current.silentSince = 0L
            val cached = current.art.get(snapshot.artist, snapshot.album)?.bitmap()
            val seekable = source.seekable()
            publish(current) {
                it.copy(title = snapshot.title, artist = snapshot.artist, album = snapshot.album, queueIndex = index,
                    durationMs = snapshot.durationMs, elapsedMs = snapshot.elapsedMs, playing = snapshot.playing,
                    seekable = seekable, art = if (changed) cached else it.art, notice = if (changed) null else it.notice)
            }
            if (changed && index >= 0) current.worker.post {
                val size = source.queueSize()
                publish(current) { it.copy(queueSize = size) }
                artwork(current, source, track, snapshot)
            }
            sound(current, source)
        }
        override fun onNotice(message: String) {
            // A refused seek also ends seeking: take the knob away with the message, not a poll later.
            val seekable = source.seekable()
            publish(current) { it.copy(notice = message, seekable = seekable) }
        }
        override fun onClosed(reason: SessionHealth.Terminal) {
            if (current.cancelled) return
            main.post {
                if (connection !== current || reason == SessionHealth.Terminal.DETACHED) return@post
                // A failure before the session was up is reported by the attempt itself.
                if (ui.stage != Stage.LIVE) return@post
                when (reason) {
                    SessionHealth.Terminal.FOCUS_LOST -> stop(current, "Another app took over the sound",
                        "Retry to reconnect the iPod.")
                    SessionHealth.Terminal.STOPPED -> stop(current, "Playback stopped", "Retry to reconnect the iPod.")
                    else -> stop(current, "Connection lost", "The iPod stopped answering. Debug has the report.")
                }
            }
        }
    }

    private fun artwork(current: Connection, source: CarSource, track: String, snapshot: PlayerSession.Snapshot) {
        if (current.cancelled || current.artFor != track) return
        var image = current.art.get(snapshot.artist, snapshot.album)
        if (image == null) {
            image = source.artwork() ?: return
            current.art.put(current.artSession, snapshot.artist, snapshot.album, image)
        }
        val bitmap = image.bitmap()
        publish(current) {
            it.copy(art = if (current.artFor == track) bitmap else it.art,
                covers = if (snapshot.album.isEmpty() || !current.art.unambiguous(snapshot.album)) it.covers - snapshot.album
                         else it.covers + (snapshot.album to bitmap))
        }
    }

    private fun ArtworkImage.bitmap(): ImageBitmap =
        android.graphics.Bitmap.createBitmap(argb, width, height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()

    private inline fun command(crossinline action: (CarSource) -> Unit) {
        val current = connection ?: return
        current.worker.post { current.source?.let { if (!current.cancelled) action(it) } }
    }

    override fun toggle() {
        demo?.let { return it.toggle() }
        val playing = ui.playing
        command { if (playing) it.pause() else it.play() }
    }
    override fun previous() { demo?.let { return it.previous() }; command { it.previous() } }
    override fun next() { demo?.let { return it.next() }; command { it.next() } }
    override fun seek(millis: Long) { demo?.let { return it.seek(millis) }; command { it.seek(millis) } }

    override fun show(query: LibraryQuery) {
        demo?.let { return it.load(query) }
        connection?.shown = query
        load(query, 0)
    }

    override fun load(query: LibraryQuery, position: Int) {
        demo?.let { return it.load(query) }
        val current = connection ?: return
        val start = position / PAGE * PAGE
        val listing = ui.listings[query]
        if (listing != null && listing.error == null && (listing.rows.containsKey(position) || listing.count == 0)) return
        if (!current.loading.add(query to start)) return
        current.worker.post {
            val source = current.source
            // The screen moved on while this waited behind other requests.
            val shown = current.shown
            val wanted = shown != null && (query == shown || query == LibraryQuery(shown.tab))
            val result = if (source == null || current.cancelled || !wanted) null else try {
                source.browse { library -> page(library, query, start) }
            } catch (e: CarLink.Refused) {
                Listing(0, error = "This iPod did not allow that list.")
            } catch (e: IOException) {
                null
            }
            main.post {
                current.loading.remove(query to start)
                if (connection !== current || result == null) return@post
                val old = ui.listings[query]
                var rows = old?.rows.orEmpty() + result.rows
                if (query.tab == BrowseTab.ALBUMS && query.group < 0) rows = numberDuplicates(rows)
                val merged = Listing(result.count, rows, result.error)
                ui = ui.copy(listings = ui.listings + (query to merged))
            }
        }
    }

    private fun category(tab: BrowseTab) = when (tab) {
        BrowseTab.TRACKS -> CarLibrary.Category.TRACK
        BrowseTab.ALBUMS -> CarLibrary.Category.ALBUM
        BrowseTab.ARTISTS -> CarLibrary.Category.ARTIST
    }

    /** One bounded page. The database selection is rebuilt each time, so pages cannot drift. */
    private fun page(library: CarLibrary, query: LibraryQuery, start: Int): Listing {
        library.reset()
        var list = category(query.tab)
        if (query.group >= 0) {
            library.select(list, query.group)
            list = CarLibrary.Category.TRACK
        }
        val count = library.count(list).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (start >= count) return Listing(count)
        val names = library.page(list, start, PAGE)
        val album = if (query.tab == BrowseTab.ALBUMS) query.groupName else ""
        val artist = if (query.tab == BrowseTab.ARTISTS) query.groupName else ""
        return Listing(count, names.mapIndexed { i, name ->
            val isAlbum = list == CarLibrary.Category.ALBUM
            (start + i) to LibraryRow(start + i, name, album = if (isAlbum) name else album, artist = artist)
        }.toMap())
    }

    /** The device gives albums only a name, so equal names are told apart by position, not guessed at. */
    private fun numberDuplicates(rows: Map<Int, LibraryRow>): Map<Int, LibraryRow> {
        val repeated = rows.values.groupBy { it.title }.filterValues { it.size > 1 }
        val labelled = rows.toMutableMap()
        for (same in repeated.values) same.sortedBy { it.index }.forEachIndexed { n, row ->
            labelled[row.index] = row.copy(subtitle = "Same title · ${n + 1} of ${same.size}")
        }
        return labelled
    }

    override fun play(query: LibraryQuery, row: LibraryRow) {
        demo?.let { return it.play(query, row) }
        val group = if (query.group >= 0) category(query.tab) else null
        command { it.playSelection(group, query.group, query.groupName, row.index, row.title) }
    }

    override fun demo() {
        if (connection != null) return
        leaveDemoSession()
        val session = DemoSession(main) { change -> if (demo != null) ui = change(ui) }
        demo = session
        ui = PlayerUiState(Stage.DEMO)
        session.begin()
    }

    override fun leaveDemo() {
        leaveDemoSession()
        ui = IDLE
        discover()
    }

    private fun leaveDemoSession() {
        demo?.end()
        demo = null
    }

    override fun storageSettings() = onStorageSettings()
    override fun debug() = onDebug()

    private companion object {
        const val PAGE = 32
        val IDLE = PlayerUiState(Stage.IDLE, "Connect your iPod", "Plug it into the USB port with its data cable.")
    }
}
