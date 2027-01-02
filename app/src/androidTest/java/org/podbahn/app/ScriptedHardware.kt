package org.podbahn.app

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A phone's USB, storage and audio services, scripted. The iPod behind it speaks real frames. */
internal class ScriptedHardware(val ipod: ScriptedIpod = ScriptedIpod()) : Hardware {
    @Volatile var plugged = false
    @Volatile var permission = false
    @Volatile var grantOnRequest = true
    @Volatile var product = 0x1261
    /** 2 is accessory mode, 1 is disk mode. */
    @Volatile var active = 2
    @Volatile var volumes: List<String> = emptyList()
    @Volatile var audioProblem: String? = null
    /** While set, inspection waits, so "connecting" can be seen. */
    @Volatile var hold: CountDownLatch? = null
    @Volatile var requests = 0
    @Volatile var switches = 0
    @Volatile var opens = 0
    /** Sample frames that reached the sink, and the loudest one. */
    @Volatile var framesOut = 0L
    @Volatile var loudest = 0
    @Volatile var streams = 0
    @Volatile var released = 0
    private var listener: Hardware.Listener? = null

    fun plug() { plugged = true; listener?.usbChanged() }
    fun unplug() { plugged = false; permission = false; listener?.usbChanged() }
    /** A repeated system event with nothing changed. */
    fun poke() { listener?.usbChanged() }

    override fun watch(listener: Hardware.Listener) { this.listener = listener }
    override fun devices(): List<Hardware.Device> =
        if (plugged) listOf(Hardware.Device("scripted", product)) else emptyList()
    override fun permitted(device: Hardware.Device) = permission
    override fun requestPermission(device: Hardware.Device) {
        requests++
        permission = grantOnRequest
        listener?.permissionAnswered()
    }

    private fun endpoint(type: Int, attributes: Int) = ClassicSwitch.Endpoint(128, type, attributes, 64)
    override fun inspect(device: Hardware.Device): ConnectPlan.Inspection {
        hold?.await(20, TimeUnit.SECONDS)
        if (!plugged) throw IOException("USB changed; rediscover")
        val disk = ClassicSwitch.Config(1).apply {
            interfaces.add(ClassicSwitch.Interface(0, 8, 6).apply { endpoints.add(endpoint(2, 2)) })
        }
        val car = ClassicSwitch.Config(2).apply {
            interfaces.add(ClassicSwitch.Interface(1, 1, 2).apply { endpoints.add(endpoint(1, 5)) })
            interfaces.add(ClassicSwitch.Interface(2, 3, 0).apply { endpoints.add(endpoint(3, 3)) })
        }
        return ConnectPlan.Inspection(product, active, listOf(disk, car), volumes, false)
    }

    override fun port(device: Hardware.Device, config: Int, iface: Int) = object : BootSequence.Port {
        override fun switchAfterEject() { switches++; active = config }
        override fun open(): CarLink {
            if (!plugged) throw IOException("USB changed; rediscover")
            opens++
            val reports = object : CarLink.Reports {
                override fun write(report: ByteArray, timeout: Int) {
                    if (!plugged) throw IOException("detached")
                    ipod.write(report, timeout)
                }
                override fun read(timeout: Int): ByteArray {
                    if (!plugged) throw IOException("detached")
                    return ipod.read(timeout)
                }
                override fun close() = ipod.close()
            }
            return CarLink(reports, ipod.hid, ipod.hid)
        }
        override fun settle(millis: Long) { if (!plugged) throw IOException("USB changed; rediscover") }
    }

    override fun audioPermitted() = true
    override fun settleMillis() = 50L
    override fun appearMillis() = 100L
    override fun checkMillis() = 100L
    override fun audio(): Hardware.Audio {
        audioProblem?.let { return Hardware.Audio.unavailable(it) }
        return Hardware.Audio.through { rate ->
            streams++
            PcmPump(object : PcmPump.Capture {
                override fun start() {}
                override fun routed() = plugged
                override fun read(into: ShortArray): Int {
                    if (!ipod.isPlaying) return 0
                    Thread.sleep(10)
                    into.fill(1000, 0, 882)
                    return 882
                }
                override fun release() { released++ }
            }, object : PcmPump.Sink {
                override fun start() {}
                override fun routed() = true
                override fun write(from: ShortArray, offset: Int, count: Int): Int {
                    for (i in offset until offset + count) loudest = maxOf(loudest, from[i].toInt())
                    framesOut += count / 2
                    return count
                }
                override fun release() {}
            }) { Thread.sleep(it) }
        }
    }
}
