package app.microlab.esp.esp

import app.microlab.esp.usb.ByteLink
import app.microlab.esp.usb.CdcAcmSerial
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

class FlasherException(message: String) : Exception(message)

/** Framing SLIP e checksum do protocolo serial do ROM bootloader Espressif. */
object Slip {
    private const val END = 0xC0
    private const val ESC = 0xDB
    private const val ESC_END = 0xDC
    private const val ESC_ESC = 0xDD

    fun encode(payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 8)
        out.write(END)
        for (raw in payload) {
            val b = raw.toInt() and 0xFF
            when (b) {
                END -> {
                    out.write(ESC); out.write(ESC_END)
                }
                ESC -> {
                    out.write(ESC); out.write(ESC_ESC)
                }
                else -> out.write(b)
            }
        }
        out.write(END)
        return out.toByteArray()
    }

    fun checksum(data: ByteArray, initial: Int = 0xEF): Long {
        var state = initial
        for (raw in data) state = state xor (raw.toInt() and 0xFF)
        return (state and 0xFF).toLong()
    }

    fun le16(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
    )

    fun le32(value: Long): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
    )

    fun le32(value: Int): ByteArray = le32(value.toLong() and 0xFFFFFFFFL)
}

/**
 * Implementação do protocolo do ROM bootloader Espressif (esptool) via SLIP.
 * Testada com a ESP32-C3 (chip ID 5), gravando a imagem completa do MicroPython
 * no offset 0x0. Não requer stub nem dependências nativas.
 */
class EsptoolFlasher(
    private val link: ByteLink,
    private val log: (String) -> Unit = {},
) {
    data class Response(val value: Long, val data: ByteArray)

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /** Lê um pacote SLIP completo dentro de [timeoutMs]. */
    fun readPacket(timeoutMs: Long): ByteArray? {
        val deadline = nowMs() + timeoutMs
        var started = false
        val out = ByteArrayOutputStream()
        while (true) {
            val remaining = deadline - nowMs()
            if (remaining <= 0) return null
            val value = link.readByte(remaining.coerceAtMost(200).toInt())
            if (value < 0) {
                if (nowMs() >= deadline) return null
                continue
            }
            val b = value and 0xFF
            if (!started) {
                if (b == 0xC0) started = true
                continue
            }
            when (b) {
                0xC0 -> {
                    if (out.size() > 0) return out.toByteArray()
                    // C0 duplicado: continua dentro do pacote.
                }
                0xDB -> {
                    val nextTimeout = (deadline - nowMs()).coerceAtLeast(1L).coerceAtMost(200L)
                    val next = link.readByte(nextTimeout.toInt())
                    if (next < 0) return null
                    when (next and 0xFF) {
                        0xDC -> out.write(0xC0)
                        0xDD -> out.write(0xDB)
                        else -> return null
                    }
                }
                else -> out.write(b)
            }
        }
    }

    /** Envia um comando e aguarda a resposta de mesma operação. */
    fun command(
        op: Int,
        data: ByteArray = ByteArray(0),
        checksum: Long = 0,
        timeoutMs: Long = 3000,
        waitResponse: Boolean = true,
    ): Response? {
        val packet = ByteArrayOutputStream(8 + data.size)
        packet.write(0x00)
        packet.write(op)
        packet.write(Slip.le16(data.size), 0, 2)
        packet.write(Slip.le32(checksum), 0, 4)
        packet.write(data)
        if (!link.writeBytes(Slip.encode(packet.toByteArray()), 3000)) return null
        if (!waitResponse) return null

        val deadline = nowMs() + timeoutMs
        while (true) {
            val remaining = deadline - nowMs()
            if (remaining <= 0) return null
            val response = readPacket(remaining) ?: return null
            if (response.size < 8) continue
            val direction = response[0].toInt() and 0xFF
            val opRet = response[1].toInt() and 0xFF
            if (direction != 0x01 || opRet != op) continue
            val value = (response[4].toLong() and 0xFF) or
                ((response[5].toLong() and 0xFF) shl 8) or
                ((response[6].toLong() and 0xFF) shl 16) or
                ((response[7].toLong() and 0xFF) shl 24)
            return Response(value, response.copyOfRange(8, response.size))
        }
    }

    private fun checkStatus(response: Response?, description: String) {
        if (response == null) {
            throw FlasherException("Sem resposta da placa ao comando: $description.")
        }
        val data = response.data
        if (data.size < 2) {
            throw FlasherException("Resposta inválida da placa ao comando: $description.")
        }
        val status = data[0].toInt() and 0xFF
        if (status != 0) {
            val reason = data[1].toInt() and 0xFF
            throw FlasherException(
                "A placa recusou o comando '$description' (status 0x%02X, motivo 0x%02X).".format(status, reason)
            )
        }
    }

    private fun checkCommand(
        op: Int,
        data: ByteArray,
        checksum: Long,
        respDataLen: Int,
        timeoutMs: Long,
        description: String,
    ): ByteArray {
        val response = command(op, data, checksum, timeoutMs)
        if (response == null) {
            throw FlasherException("Sem resposta da placa ao comando: $description.")
        }
        val payload = response.data
        if (payload.size < respDataLen + 2) {
            throw FlasherException("Resposta curta da placa ao comando: $description.")
        }
        val status = payload[respDataLen].toInt() and 0xFF
        if (status != 0) {
            val reason = payload[respDataLen + 1].toInt() and 0xFF
            throw FlasherException(
                "A placa recusou o comando '$description' (status 0x%02X, motivo 0x%02X).".format(status, reason)
            )
        }
        return payload.copyOfRange(0, respDataLen)
    }

    private fun drainInputFor(ms: Long) {
        val deadline = nowMs() + ms
        while (nowMs() < deadline) {
            val remaining = (deadline - nowMs()).coerceAtLeast(1L)
            readPacket(remaining) ?: return
        }
    }

    /** Tenta sincronizar com o ROM bootloader. */
    fun sync(attempts: Int = 10, perAttemptTimeoutMs: Long = 350): Boolean {
        val syncData = byteArrayOf(0x07, 0x07, 0x12, 0x20) + ByteArray(32) { 0x55 }
        repeat(attempts) {
            link.drainInput()
            val response = command(OP_SYNC, syncData, 0, perAttemptTimeoutMs)
            if (response != null) {
                // O ROM responde ao SYNC várias vezes; consome o restante.
                drainInputFor(90)
                return true
            }
            Thread.sleep(60)
        }
        return false
    }

    fun syncOrThrow() {
        if (!sync()) {
            throw FlasherException(
                "Não foi possível sincronizar com o bootloader. " +
                    "Coloque a placa manualmente em modo download (segure BOOT, toque em RESET, solte BOOT) e tente novamente."
            )
        }
    }

    /**
     * Confirma que o chip é um ESP32-C3 (chip ID 5) quando o bootloader suporta
     * GET_SECURITY_INFO. Bootloaders antigos que não suportam são ignorados.
     */
    fun verifyEsp32C3() {
        val response = try {
            command(OP_GET_SECURITY_INFO, ByteArray(0), 0, 1500)
        } catch (_: Exception) {
            null
        } ?: return
        val payload = response.data
        if (payload.size < 22) return
        if ((payload[20].toInt() and 0xFF) != 0) return
        val chipId = (payload[12].toLong() and 0xFF) or
            ((payload[13].toLong() and 0xFF) shl 8) or
            ((payload[14].toLong() and 0xFF) shl 16) or
            ((payload[15].toLong() and 0xFF) shl 24)
        if (chipId != 0L) {
            if (chipId != ESP32C3_CHIP_ID) {
                throw FlasherException(
                    "O chip conectado não é um ESP32-C3 (chip ID $chipId). Gravação cancelada por segurança."
                )
            }
            log("Chip confirmado: ESP32-C3 (ID 5).")
        }
    }

    /**
     * Grava a imagem completa no offset informado (0x0 para o MicroPython oficial).
     * [onProgress] recebe valores de 0.0 a 1.0.
     */
    fun flash(
        firmware: ByteArray,
        offset: Int = 0,
        onProgress: (Float) -> Unit = {},
    ) {
        if (firmware.isEmpty()) throw FlasherException("Firmware vazio.")
        if ((firmware[0].toInt() and 0xFF) != 0xE9) {
            throw FlasherException("O arquivo não parece ser uma imagem de firmware ESP (esperado byte inicial 0xE9).")
        }

        // esptool alinha a imagem em 4 bytes antes de calcular tamanho/blocos.
        val pad4 = (4 - (firmware.size % 4)) % 4
        val image = firmware + ByteArray(pad4) { 0xFF.toByte() }
        val size = image.size
        val numBlocks = ceil(size / BLOCK_SIZE.toDouble()).toInt()
        val eraseTimeout = 40_000L + (size / (1024.0 * 1024.0) * 40_000L).toLong()

        log("Apagando a flash e preparando a gravação de ${"%.2f".format(java.util.Locale.US, size / 1048576.0)} MB...")
        val beginData = Slip.le32(size) + Slip.le32(numBlocks) + Slip.le32(BLOCK_SIZE) +
            Slip.le32(offset) + Slip.le32(0)
        checkCommand(OP_FLASH_BEGIN, beginData, 0, 0, eraseTimeout, "iniciar gravação (apagar flash)")

        for (seq in 0 until numBlocks) {
            val start = seq * BLOCK_SIZE
            val end = minOf(start + BLOCK_SIZE, size)
            var block = image.copyOfRange(start, end)
            if (block.size < BLOCK_SIZE) {
                block += ByteArray(BLOCK_SIZE - block.size) { 0xFF.toByte() }
            }
            val data = Slip.le32(block.size) + Slip.le32(seq) + Slip.le32(0) + Slip.le32(0) + block
            var lastError: Exception? = null
            var sent = false
            for (attempt in 1..3) {
                try {
                    checkCommand(OP_FLASH_DATA, data, Slip.checksum(block), 0, 3500, "gravar bloco $seq")
                    sent = true
                    break
                } catch (e: FlasherException) {
                    lastError = e
                    Thread.sleep(60)
                }
            }
            if (!sent) throw lastError ?: FlasherException("Falha ao gravar o bloco $seq.")
            onProgress((seq + 1).toFloat() / numBlocks.toFloat())
        }

        onProgress(1f)
        log("Finalizando e reiniciando a placa...")
        // Para o ROM bootloader, FLASH_END com 1 sai do modo download e executa
        // o firmware gravado (mesmo caminho usado pelo soft_reset do esptool).
        val endResponse = command(OP_FLASH_END, Slip.le32(1), 0, 3500)
        if (endResponse != null) {
            checkStatus(endResponse, "finalizar gravação")
        } else {
            log("A placa não confirmou o reboot, mas deve reiniciar em instantes.")
        }
    }

    data class ControlLine(val dtr: Boolean, val rts: Boolean, val delayAfterMs: Long = 0)

    companion object {
        const val OP_FLASH_BEGIN = 0x02
        const val OP_FLASH_DATA = 0x03
        const val OP_FLASH_END = 0x04
        const val OP_SYNC = 0x08
        const val OP_GET_SECURITY_INFO = 0x14
        const val BLOCK_SIZE = 1024
        const val ESP32C3_CHIP_ID = 5L

        /**
         * Sequência de reset para entrar no bootloader pela USB Serial/JTAG
         * nativa, idêntica ao USBJTAGSerialReset do esptool/esp-pylib.
         *
         * Em [CdcAcmSerial.setControlLines], true = linha asserted (bit 1 no
         * SET_CONTROL_LINE_STATE), como em pyserial. A sequência passa por
         * (DTR=1, RTS=1) para o driver usbser.sys do Windows propagar a
         * mudança de DTR.
         */
        val BOOTLOADER_RESET_SEQUENCE: List<ControlLine> = listOf(
            ControlLine(dtr = false, rts = false, delayAfterMs = 100), // Idle
            ControlLine(dtr = true, rts = false),                       // DTR asserted: IO0 baixo
            ControlLine(dtr = true, rts = false, delayAfterMs = 100),
            ControlLine(dtr = true, rts = true),                        // RTS asserted: reset
            ControlLine(dtr = false, rts = true),                       // Solta IO0 durante o reset
            ControlLine(dtr = false, rts = true, delayAfterMs = 100),   // Reforça RTS (usbser.sys)
            ControlLine(dtr = false, rts = false, delayAfterMs = 60),   // Solta o reset: modo download
        )

        /**
         * Pulso de reset normal (EN) via RTS, com DTR solto para não entrar em
         * modo bootloader. Equivale ao hard_reset(uses_usb=True) do esptool.
         */
        val HARD_RESET_SEQUENCE: List<ControlLine> = listOf(
            ControlLine(dtr = false, rts = true, delayAfterMs = 200),
            ControlLine(dtr = false, rts = false, delayAfterMs = 200),
        )

        fun sendBootloaderReset(serial: CdcAcmSerial) {
            applyControlSequence(serial, BOOTLOADER_RESET_SEQUENCE)
        }

        fun sendHardReset(serial: CdcAcmSerial) {
            applyControlSequence(serial, HARD_RESET_SEQUENCE)
        }

        private fun applyControlSequence(serial: CdcAcmSerial, sequence: List<ControlLine>) {
            for (step in sequence) {
                serial.setControlLines(step.dtr, step.rts)
                if (step.delayAfterMs > 0) Thread.sleep(step.delayAfterMs)
            }
        }
    }
}
