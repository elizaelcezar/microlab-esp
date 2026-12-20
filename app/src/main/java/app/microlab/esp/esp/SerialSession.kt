package app.microlab.esp.esp

import app.microlab.esp.usb.CdcAcmSerial
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Uma sessão serial aberta com uma placa. Os bytes recebidos vão para o
 * terminal (quando não estão sendo capturados por um comando) e para a captura
 * ativa, se houver.
 */
class SerialSession(
    val key: String,
    val serial: CdcAcmSerial,
) {
    private val _terminal = MutableSharedFlow<ByteArray>(
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val terminal: SharedFlow<ByteArray> = _terminal

    private val captureLock = Any()

    @Volatile
    private var activeCapture: Capture? = null

    @Volatile
    private var mirrorTerminal: Boolean = true

    /** Garante um comando por vez na mesma placa. */
    val commandMutex = Mutex()

    init {
        serial.onData = { data -> deliver(data) }
    }

    private fun deliver(data: ByteArray) {
        val capture = activeCapture
        if (capture != null) capture.offer(data)
        if (mirrorTerminal) _terminal.tryEmit(data)
    }

    /**
     * Ativa uma captura para um comando. Enquanto ela existir, os bytes também
     * são entregues ao [Capture]. [mirrorToTerminal] controla se continuam
     * aparecendo no console.
     */
    fun <T> withCapture(mirrorToTerminal: Boolean = false, block: (Capture) -> T): T {
        val capture = Capture()
        synchronized(captureLock) {
            mirrorTerminal = mirrorToTerminal
            activeCapture = capture
        }
        try {
            return block(capture)
        } finally {
            synchronized(captureLock) {
                if (activeCapture === capture) {
                    activeCapture = null
                    mirrorTerminal = true
                }
            }
            capture.close()
        }
    }

    fun write(data: ByteArray): Boolean = serial.writeBytes(data)

    fun writeByte(value: Int): Boolean = serial.writeBytes(byteArrayOf(value.toByte()))

    fun isOpen(): Boolean = serial.isOpen

    fun close() {
        activeCapture?.close()
        serial.onData = null
        serial.close()
    }
}
