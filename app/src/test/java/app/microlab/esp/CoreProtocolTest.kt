package app.microlab.esp

import app.microlab.esp.diag.DiagnosticFilter
import app.microlab.esp.diag.Diagnostics
import app.microlab.esp.diag.LogLevel
import app.microlab.esp.esp.Capture
import app.microlab.esp.esp.EsptoolFlasher
import app.microlab.esp.esp.FlasherException
import app.microlab.esp.esp.MicroPythonClient
import app.microlab.esp.esp.Slip
import app.microlab.esp.usb.ByteLink
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoreProtocolTest {

    @Test
    fun slipEncodingEscapesSpecialBytesAndChecksumIsXor() {
        val payload = byteArrayOf(0x00, 0xC0.toByte(), 0xDB.toByte(), 0x01, 0xC0.toByte(), 0xDB.toByte())
        val encoded = Slip.encode(payload)

        // C0 inicial/final + cada C0/DB original vira 2 bytes.
        assertEquals(1 + (payload.size + 4) + 1, encoded.size)
        assertEquals(0xC0.toByte(), encoded.first())
        assertEquals(0xC0.toByte(), encoded.last())
        assertTrue(encoded.containsSequence(byteArrayOf(0xDB.toByte(), 0xDC.toByte())))
        assertTrue(encoded.containsSequence(byteArrayOf(0xDB.toByte(), 0xDD.toByte())))

        // 0xEF ^ 0x00 ^ 0xC0 ^ 0xDB ^ 0x01 ^ 0xC0 ^ 0xDB = 0xEF ^ (0xC0^0xC0) ^ (0xDB^0xDB) ^ 0x01 = 0xEE
        assertEquals(0xEEL, Slip.checksum(payload))
        assertEquals(0xEFL, Slip.checksum(ByteArray(0)))
        assertEquals(0xEFL, Slip.checksum(byteArrayOf(0x42, 0x42)))
    }

    @Test
    fun captureFindsMarkersAndKeepsRemainder() {
        val capture = Capture()
        capture.offer("lixoOKsaida".toByteArray())
        val untilOk = capture.readUntil("OK".toByteArray(), 200)
        assertArrayEquals("lixoOK".toByteArray(), untilOk)
        assertArrayEquals("saida".toByteArray(), capture.drain())
    }

    @Test
    fun captureTimesOutAndStopsWhenCancelled() {
        val capture = Capture()
        val started = System.nanoTime()
        assertNull(capture.readUntil("x".toByteArray(), 80))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(elapsedMs >= 60)

        var cancel = false
        val waiting = Thread {
            Thread.sleep(60)
            cancel = true
        }
        waiting.start()
        assertNull(capture.readUntil("x".toByteArray(), 3000) { cancel })
        waiting.join()
    }

    @Test
    fun pythonStringEscapingAndFileValidation() {
        assertEquals("\"main.py\"", MicroPythonClient.pyString("main.py"))
        assertEquals("\"a\\\"b\\\\c\\n\"", MicroPythonClient.pyString("a\"b\\c\n"))
        assertTrue(MicroPythonClient.isValidFileName("main.py"))
        assertTrue(MicroPythonClient.isValidFileName("sensor_1.json"))
        assertFalse(MicroPythonClient.isValidFileName("../x.py"))
        assertFalse(MicroPythonClient.isValidFileName("com espaço.py"))
        assertFalse(MicroPythonClient.isValidFileName(""))
        assertFalse(MicroPythonClient.isValidFileName(".."))
    }

    @Test
    fun parseBoardInfoFromRawReplOutput() {
        val output = """
            VER=3.4.0; MicroPython v1.29.0 on 2026-08-24
            IMPL=micropython 1.29.0
            BOARD=ESP32C3 module with ESP32-C3
            FREQ=160000000
            UID=60a1b2c3d4e5
            MEM=184320
        """.trimIndent()
        val info = MicroPythonClient.parseInfo(output)
        assertNotNull(info)
        assertEquals("v1.29.0", info!!.microPythonVersion)
        assertEquals("ESP32C3 module with ESP32-C3", info.board)
        assertEquals(160_000_000L, info.freqHz)
        assertEquals("60:A1:B2:C3:D4:E5", info.macLabel)
        assertEquals(184_320L, info.freeMem)
        assertNull(MicroPythonClient.parseInfo("nada aqui"))
    }

    @Test
    fun diagnosticsCapturesEventsFiltersErrorsAndFormatsStackTrace() {
        Diagnostics.clear()
        Diagnostics.info("USB", "Porta aberta")
        Diagnostics.error("FLASH", "Falha simulada", IllegalStateException("sem resposta"), details = "fase=WRITING")

        val all = Diagnostics.snapshot()
        assertEquals(2, all.size)
        assertEquals(1, Diagnostics.count(LogLevel.ERROR))

        val errors = Diagnostics.entriesFor(DiagnosticFilter.ERRORS)
        assertEquals(1, errors.size)
        assertEquals(2, Diagnostics.entriesFor(DiagnosticFilter.ALL).size)

        val text = Diagnostics.formatEntry(errors.first())
        assertTrue(text.contains("E/FLASH"))
        assertTrue(text.contains("Falha simulada"))
        assertTrue(text.contains("fase=WRITING"))
        assertTrue(text.contains("IllegalStateException: sem resposta"))
        assertTrue(text.contains("CoreProtocolTest"))

        Diagnostics.clear()
        assertTrue(Diagnostics.snapshot().isEmpty())
        assertEquals(0, Diagnostics.count(LogLevel.ERROR))
    }

    @Test
    fun bootloaderResetSequenceMatchesEsptoolUsbJtagSerialReset() {
        // Sequência (DTR, RTS) idêntica ao USBJTAGSerialReset do esptool:
        // idle -> DTR asserted -> reset com RTS -> solta DTR -> solta reset.
        val sequence = EsptoolFlasher.BOOTLOADER_RESET_SEQUENCE.map { it.dtr to it.rts }
        assertEquals(
            listOf(
                false to false,
                true to false,
                true to false,
                true to true,
                false to true,
                false to true,
                false to false,
            ),
            sequence,
        )
        assertEquals(listOf(false to true, false to false), EsptoolFlasher.HARD_RESET_SEQUENCE.map { it.dtr to it.rts })
    }

    @Test
    fun flasherSyncsValidatesChipAndWritesFirmware() {
        val link = FakeRomLink(chipId = 5)
        val flasher = EsptoolFlasher(link)
        assertTrue(flasher.sync())
        flasher.verifyEsp32C3()

        val firmware = ByteArray(3000) { index -> if (index == 0) 0xE9.toByte() else (index % 251).toByte() }
        val progress = mutableListOf<Float>()
        flasher.flash(firmware) { progress += it }

        assertEquals(1f, progress.last(), 0.0001f)
        assertTrue(progress.size >= 3)
        assertEquals(0, link.lastBeginOffset)
        assertEquals(2, link.lastDataSeq) // 3000 bytes arredondados para 4 = 3000? 3000 % 4 == 0 -> 3 blocos (0,1,2)
        assertArrayEquals(firmware, link.flash.copyOfRange(0, firmware.size))
        // Padding após a imagem deve ser 0xFF.
        assertEquals(0xFF.toByte(), link.flash[firmware.size])
        assertTrue(link.flashEndSent)
    }

    @Test
    fun flasherRejectsWrongChip() {
        val flasher = EsptoolFlasher(FakeRomLink(chipId = 9))
        assertTrue(flasher.sync())
        try {
            flasher.verifyEsp32C3()
            fail("Deveria recusar chip diferente de ESP32-C3")
        } catch (e: FlasherException) {
            assertTrue(e.message!!.contains("não é um ESP32-C3"))
        }
    }

    @Test
    fun flasherRejectsNonEspImage() {
        val flasher = EsptoolFlasher(FakeRomLink())
        try {
            flasher.flash(byteArrayOf(0x00, 0x01, 0x02))
            fail("Deveria recusar imagem sem magic 0xE9")
        } catch (e: FlasherException) {
            assertTrue(e.message!!.contains("0xE9"))
        }
    }

    @Test
    fun flasherReportsTimeoutWhenBootloaderSilent() {
        val silent = object : ByteLink {
            override fun writeBytes(data: ByteArray, timeoutMs: Int): Boolean = true
            override fun readByte(timeoutMs: Int): Int = -1
            override fun drainInput() = Unit
        }
        val flasher = EsptoolFlasher(silent)
        assertFalse(flasher.sync(attempts = 2, perAttemptTimeoutMs = 40))
        try {
            flasher.syncOrThrow()
            fail("Deveria lançar FlasherException")
        } catch (e: FlasherException) {
            assertTrue(e.message!!.contains("bootloader"))
        }
    }

    /** Simulador em memória do ROM bootloader Espressif via SLIP. */
    private class FakeRomLink(private val chipId: Long = 5) : ByteLink {
        private val incoming = ArrayDeque<Byte>()
        private val rx = ByteArrayOutputStream()
        private var inPacket = false
        private var escaped = false
        val flash = ByteArray(64 * 1024)
        var lastBeginOffset = -1
        var lastDataSeq = -1
        var flashEndSent = false
        private var flashBytes = 0

        override fun writeBytes(data: ByteArray, timeoutMs: Int): Boolean {
            for (raw in data) {
                val b = raw.toInt() and 0xFF
                if (!inPacket) {
                    if (b == 0xC0) {
                        inPacket = true
                        rx.reset()
                        escaped = false
                    }
                    continue
                }
                if (b == 0xDB) {
                    escaped = true
                    continue
                }
                if (b == 0xC0) {
                    if (rx.size() > 0) handlePacket(rx.toByteArray())
                    rx.reset()
                    inPacket = false
                    escaped = false
                    continue
                }
                rx.write(if (escaped && b == 0xDC) 0xC0 else if (escaped && b == 0xDD) 0xDB else b)
                escaped = false
            }
            return true
        }

        private fun enqueue(packet: ByteArray) {
            for (b in Slip.encode(packet)) incoming.addLast(b)
        }

        private fun respond(op: Int, data: ByteArray = ByteArray(0), value: Int = 0) {
            val out = ByteArrayOutputStream()
            out.write(0x01)
            out.write(op)
            out.write(Slip.le16(data.size), 0, 2)
            out.write(Slip.le32(value), 0, 4)
            out.write(data)
            enqueue(out.toByteArray())
        }

        private fun respondStatus(op: Int, ok: Boolean = true) {
            respond(op, byteArrayOf(if (ok) 0 else 1, 0))
        }

        private fun u32(data: ByteArray, offset: Int): Long =
            (data[offset].toLong() and 0xFF) or
                ((data[offset + 1].toLong() and 0xFF) shl 8) or
                ((data[offset + 2].toLong() and 0xFF) shl 16) or
                ((data[offset + 3].toLong() and 0xFF) shl 24)

        private fun handlePacket(payload: ByteArray) {
            val direction = payload[0].toInt() and 0xFF
            val op = payload[1].toInt() and 0xFF
            val data = payload.copyOfRange(8, payload.size)
            if (direction != 0) return
            when (op) {
                EsptoolFlasher.OP_SYNC -> {
                    repeat(8) { respond(op) }
                }
                EsptoolFlasher.OP_GET_SECURITY_INFO -> {
                    val info = ByteArray(20)
                    info[0] = 0
                    // chip_id no offset 12 (little endian)
                    info[12] = (chipId and 0xFF).toByte()
                    info[13] = ((chipId shr 8) and 0xFF).toByte()
                    respond(op, info + byteArrayOf(0, 0))
                }
                EsptoolFlasher.OP_FLASH_BEGIN -> {
                    flashBytes = u32(data, 0).toInt()
                    lastBeginOffset = u32(data, 12).toInt()
                    val blockSize = u32(data, 8).toInt()
                    if (blockSize != EsptoolFlasher.BLOCK_SIZE) respondStatus(op, ok = false) else respondStatus(op)
                }
                EsptoolFlasher.OP_FLASH_DATA -> {
                    val len = u32(data, 0).toInt()
                    val seq = u32(data, 4).toInt()
                    lastDataSeq = seq
                    val block = data.copyOfRange(16, 16 + len)
                    val checksum = Slip.checksum(block)
                    val ok = checksum == u32(payload, 4) && seq * EsptoolFlasher.BLOCK_SIZE + len <= flash.size
                    if (ok) {
                        System.arraycopy(block, 0, flash, seq * EsptoolFlasher.BLOCK_SIZE, len)
                    }
                    respondStatus(op, ok)
                }
                EsptoolFlasher.OP_FLASH_END -> {
                    flashEndSent = true
                    // 1 = sair do modo download e executar o firmware (soft reset do ROM).
                    assertEquals(1L, u32(data, 0))
                    respondStatus(op)
                }
                else -> respondStatus(op, ok = false)
            }
        }

        override fun readByte(timeoutMs: Int): Int = if (incoming.isEmpty()) -1 else incoming.removeFirst().toInt() and 0xFF
        override fun drainInput() = Unit
    }

    private fun ByteArray.containsSequence(sequence: ByteArray): Boolean {
        if (sequence.isEmpty()) return true
        for (i in 0..size - sequence.size) {
            var match = true
            for (j in sequence.indices) {
                if (this[i + j] != sequence[j]) {
                    match = false
                    break
                }
            }
            if (match) return true
        }
        return false
    }
}
