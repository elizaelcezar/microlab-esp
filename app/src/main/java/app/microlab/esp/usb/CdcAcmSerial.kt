package app.microlab.esp.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Contrato mínimo de um link serial byte a byte.
 * Usado pelo gravador esptool e pelos testes unitários (link em memória).
 */
interface ByteLink {
    fun writeBytes(data: ByteArray, timeoutMs: Int = 2000): Boolean

    /** Retorna o próximo byte (0..255) ou -1 em timeout/porta fechada. */
    fun readByte(timeoutMs: Int): Int

    fun drainInput()
}

/**
 * Driver CDC-ACM mínimo usando USB Host do Android.
 *
 * A USB Serial/JTAG nativa do ESP32-C3 (VID 303A, PID 1001) se apresenta como
 * CDC-ACM: uma interface de comunicação (classe 2) e uma interface de dados
 * (classe 10) com endpoints bulk IN/OUT. Não são necessárias bibliotecas
 * externas nem permissões de rede.
 */
class CdcAcmSerial(
    private val usbManager: UsbManager,
    val device: UsbDevice,
) : ByteLink {

    private var connection: UsbDeviceConnection? = null
    private val claimedInterfaces = mutableListOf<UsbInterface>()
    private var inEndpoint: UsbEndpoint? = null
    private var outEndpoint: UsbEndpoint? = null
    private var commInterfaceId = 0
    private var readerThread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var directMode = false

    private val writeLock = Any()
    private val directLock = Object()
    private val ring = ByteArray(256 * 1024)
    private var ringHead = 0
    private var ringTail = 0
    private var ringSize = 0

    /** Recebe os bytes que chegam da placa (modo normal, usado pelo REPL). */
    @Volatile
    var onData: ((ByteArray) -> Unit)? = null

    val isOpen: Boolean
        get() = running && connection != null

    fun open(baudRate: Int = 115200): Boolean {
        if (isOpen) return true
        close()

        var bulkIn: UsbEndpoint? = null
        var bulkOut: UsbEndpoint? = null
        val dataInterfaces = mutableSetOf<Int>()
        var firstCommInterface = -1

        for (index in 0 until device.interfaceCount) {
            val intf = device.getInterface(index)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_COMM && firstCommInterface < 0) {
                firstCommInterface = intf.id
            }
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) {
                        bulkIn = ep
                        dataInterfaces += index
                    } else if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) {
                        bulkOut = ep
                        dataInterfaces += index
                    }
                }
            }
        }
        if (bulkIn == null || bulkOut == null) return false

        val conn = try {
            usbManager.openDevice(device)
        } catch (_: SecurityException) {
            null
        } ?: return false

        val claimed = mutableListOf<UsbInterface>()
        var dataClaimed = false
        try {
            // Reivindica primeiro as interfaces de dados (onde ficam os endpoints bulk).
            for (index in 0 until device.interfaceCount) {
                val intf = device.getInterface(index)
                val isData = index in dataInterfaces
                val isComm = intf.interfaceClass == UsbConstants.USB_CLASS_COMM
                if (!isData && !isComm) continue
                val ok = try {
                    conn.claimInterface(intf, true)
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    claimed += intf
                    if (isData) dataClaimed = true
                } else if (isData) {
                    // Tenta seguir se a outra interface de dados foi reivindicada.
                }
            }
            if (!dataClaimed) {
                claimed.forEach { runCatching { conn.releaseInterface(it) } }
                conn.close()
                return false
            }
        } catch (_: Exception) {
            claimed.forEach { runCatching { conn.releaseInterface(it) } }
            conn.close()
            return false
        }

        connection = conn
        claimedInterfaces.clear()
        claimedInterfaces.addAll(claimed)
        inEndpoint = bulkIn
        outEndpoint = bulkOut
        commInterfaceId = if (firstCommInterface >= 0) firstCommInterface else 0
        running = true

        configureLine(baudRate)
        // Idle: DTR/RTS deasserted (igual ao estado final do reset do esptool).
        setControlLines(dtr = false, rts = false)

        readerThread = Thread({ readLoop() }, "microlab-usb-reader").apply {
            isDaemon = true
            start()
        }
        return true
    }

    private fun configureLine(baudRate: Int) {
        val conn = connection ?: return
        val coding = byteArrayOf(
            (baudRate and 0xFF).toByte(),
            ((baudRate shr 8) and 0xFF).toByte(),
            ((baudRate shr 16) and 0xFF).toByte(),
            ((baudRate shr 24) and 0xFF).toByte(),
            0, // 1 stop bit
            0, // sem paridade
            8, // 8 bits de dados
        )
        runCatching {
            conn.controlTransfer(
                REQUEST_TYPE_CLASS_INTERFACE,
                CDC_SET_LINE_CODING,
                0,
                commInterfaceId,
                coding,
                coding.size,
                250,
            )
        }
    }

    /**
     * SET_CONTROL_LINE_STATE. bit 0 = DTR, bit 1 = RTS.
     * A USB Serial/JTAG do ESP32-C3 usa DTR/RTS para entrar no bootloader.
     */
    fun setControlLines(dtr: Boolean, rts: Boolean) {
        val conn = connection ?: return
        val value = (if (dtr) 0x01 else 0) or (if (rts) 0x02 else 0)
        runCatching {
            conn.controlTransfer(
                REQUEST_TYPE_CLASS_INTERFACE,
                CDC_SET_CONTROL_LINE_STATE,
                value,
                commInterfaceId,
                null,
                0,
                250,
            )
        }
    }

    /** Ativa a leitura direta por readByte (usada pelo protocolo SLIP do esptool). */
    fun setDirectMode(enabled: Boolean) {
        synchronized(directLock) {
            directMode = enabled
            ringHead = 0
            ringTail = 0
            ringSize = 0
            directLock.notifyAll()
        }
    }

    private fun readLoop() {
        val buffer = ByteArray(16 * 1024)
        while (running) {
            val conn = connection ?: break
            val ep = inEndpoint ?: break
            val read = try {
                conn.bulkTransfer(ep, buffer, buffer.size, 80)
            } catch (_: Exception) {
                -1
            }
            if (read > 0) {
                val data = buffer.copyOf(read)
                if (directMode) {
                    synchronized(directLock) {
                        for (b in data) {
                            if (ringSize == ring.size) {
                                // Buffer cheio: descarta o byte mais antigo.
                                ringHead = (ringHead + 1) % ring.size
                                ringSize--
                            }
                            ring[ringTail] = b
                            ringTail = (ringTail + 1) % ring.size
                            ringSize++
                        }
                        directLock.notifyAll()
                    }
                } else {
                    onData?.invoke(data)
                }
            }
        }
    }

    override fun writeBytes(data: ByteArray, timeoutMs: Int): Boolean {
        val conn = connection ?: return false
        val ep = outEndpoint ?: return false
        if (!running) return false
        synchronized(writeLock) {
            var offset = 0
            while (offset < data.size) {
                val len = minOf(WRITE_CHUNK, data.size - offset)
                val chunk = if (offset == 0 && len == data.size) data else data.copyOfRange(offset, offset + len)
                val written = try {
                    conn.bulkTransfer(ep, chunk, len, timeoutMs)
                } catch (_: Exception) {
                    -1
                }
                if (written < 0) return false
                offset += written
                if (written == 0) return false
            }
        }
        return true
    }

    override fun readByte(timeoutMs: Int): Int {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        synchronized(directLock) {
            while (ringSize == 0) {
                if (!running) return -1
                val leftNanos = deadline - System.nanoTime()
                if (leftNanos <= 0) return -1
                val waitMs = minOf(leftNanos / 1_000_000L, 50L).coerceAtLeast(1L)
                try {
                    directLock.wait(waitMs, (leftNanos % 1_000_000L).toInt())
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return -1
                }
            }
            val b = ring[ringHead].toInt() and 0xFF
            ringHead = (ringHead + 1) % ring.size
            ringSize--
            return b
        }
    }

    override fun drainInput() {
        synchronized(directLock) {
            ringHead = 0
            ringTail = 0
            ringSize = 0
        }
    }

    fun close() {
        val wasRunning = running
        running = false
        synchronized(directLock) { directLock.notifyAll() }
        val conn = connection
        connection = null
        val claimed = claimedInterfaces.toList()
        claimedInterfaces.clear()
        if (conn != null) {
            claimed.forEach { runCatching { conn.releaseInterface(it) } }
            runCatching { conn.close() }
        }
        inEndpoint = null
        outEndpoint = null
        val thread = readerThread
        readerThread = null
        if (wasRunning && thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(400) }
        }
    }

    companion object {
        private const val WRITE_CHUNK = 4096

        // USB_DIR_OUT (0x00) | USB_TYPE_CLASS (0x20) | USB_RECIP_INTERFACE (0x01)
        private const val REQUEST_TYPE_CLASS_INTERFACE = 0x21
        private const val CDC_SET_LINE_CODING = 0x20
        private const val CDC_SET_CONTROL_LINE_STATE = 0x22
    }
}
