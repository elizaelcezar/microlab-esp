package app.microlab.esp.esp

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.sync.withLock

data class BoardInfo(
    val version: String,
    val implementation: String,
    val board: String,
    val freqHz: Long?,
    val uniqueId: String,
    val freeMem: Long?,
) {
    val microPythonVersion: String
        get() = Regex("MicroPython\\s+(v[^\\s]+)").find(version)?.groupValues?.get(1) ?: "MicroPython"

    val macLabel: String
        get() {
            val clean = uniqueId.filter { it.isLetterOrDigit() }
            return if (clean.length >= 2 && clean.length % 2 == 0) {
                clean.chunked(2).joinToString(":") { it.uppercase() }
            } else {
                uniqueId.ifBlank { "—" }
            }
        }
}

data class ExecResult(
    val stdout: String,
    val stderr: String,
    val ok: Boolean,
    val timedOut: Boolean = false,
    val interrupted: Boolean = false,
    val durationMs: Long = 0,
    val error: String? = null,
) {
    val hasErrorOutput: Boolean get() = error != null || stderr.isNotBlank() || timedOut || interrupted
}

data class RemoteFile(
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
)

/**
 * Cliente do Raw REPL do MicroPython sobre uma [SerialSession].
 *
 * Fluxo de um comando:
 *   Ctrl-C Ctrl-C -> Ctrl-A (entra no Raw REPL) -> código + Ctrl-D
 *   -> "OK" -> stdout + 0x04 -> stderr + 0x04 -> ">" (prompt raw)
 *   -> Ctrl-B (volta ao REPL amigável) -> consome até ">>> "
 */
object MicroPythonClient {
    private val RAW_BANNER = "raw REPL; CTRL-B to exit\r\n>".toByteArray(Charsets.US_ASCII)
    private val FRIENDLY_PROMPT = ">>> ".toByteArray(Charsets.US_ASCII)
    private val OK_BYTES = "OK".toByteArray(Charsets.US_ASCII)
    private val EOF = byteArrayOf(0x04)
    private val PROMPT_GT = ">".toByteArray(Charsets.US_ASCII)
    private const val CTRL_A = 0x01
    private const val CTRL_B = 0x02
    private const val CTRL_C = 0x03
    private const val CTRL_D = 0x04
    private const val FILE_CHUNK = 768
    private const val READ_CHUNK = 1536
    private const val MAX_READ_BYTES = 256 * 1024

    private const val INFO_CODE = """
import sys, os, machine, gc
def _p(k, v):
    print(k + "=" + str(v))
try:
    _p("VER", sys.version.replace("\n", " "))
except Exception:
    _p("VER", "?")
try:
    _p("IMPL", sys.implementation.name + " " + ".".join(str(x) for x in sys.implementation.version))
except Exception:
    _p("IMPL", "?")
try:
    _p("BOARD", os.uname().machine)
except Exception:
    _p("BOARD", "?")
try:
    _p("FREQ", machine.freq())
except Exception:
    _p("FREQ", "?")
try:
    _p("UID", "".join("{:02x}".format(b) for b in machine.unique_id()))
except Exception:
    _p("UID", "?")
try:
    _p("MEM", gc.mem_free())
except Exception:
    _p("MEM", "?")
"""

    fun cleanOutput(bytes: ByteArray): String {
        val raw = String(bytes, Charsets.UTF_8)
        val noCtrl = raw.replace("\u0004", "").replace("\u0000", "")
        return noCtrl.replace("\r\n", "\n").replace('\r', '\n').trimEnd()
    }

    private fun stripMarker(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty()) return bytes
        return bytes.copyOfRange(0, bytes.size - 1)
    }

    private fun leaveRaw(session: SerialSession, capture: Capture) {
        capture.drain()
        session.writeByte(CTRL_B)
        capture.readUntil(FRIENDLY_PROMPT, 800, null)
        capture.drain()
    }

    suspend fun execRaw(
        session: SerialSession,
        code: String,
        timeoutMs: Long = 15_000,
        shouldStop: (() -> Boolean)? = null,
        leaveFriendly: Boolean = true,
    ): ExecResult {
        val started = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - started) / 1_000_000L
        if (!session.isOpen()) {
            return ExecResult("", "", false, error = "Porta USB fechada.", durationMs = 0)
        }

        return session.commandMutex.withLock {
            session.withCapture(mirrorToTerminal = false) { cap ->
                fun stopped(): Boolean = shouldStop?.invoke() == true

                fun fail(
                    message: String,
                    timedOut: Boolean = false,
                    interrupted: Boolean = false,
                    stdout: String = "",
                    stderr: String = "",
                ): ExecResult {
                    if (leaveFriendly) {
                        runCatching { leaveRaw(session, cap) }
                    }
                    return ExecResult(
                        stdout = stdout,
                        stderr = stderr,
                        ok = false,
                        timedOut = timedOut,
                        interrupted = interrupted,
                        durationMs = elapsedMs(),
                        error = message,
                    )
                }

                try {
                    cap.drain()
                    session.writeByte(CTRL_C)
                    Thread.sleep(30)
                    session.writeByte(CTRL_C)
                    Thread.sleep(50)
                    cap.drain()
                    if (stopped()) {
                        return@withCapture fail("Interrompido pelo usuário.", interrupted = true)
                    }

                    session.writeByte(CTRL_A)
                    val banner = cap.readUntil(RAW_BANNER, 1500, shouldStop)
                    if (banner == null) {
                        if (stopped()) {
                            return@withCapture fail("Interrompido pelo usuário.", interrupted = true)
                        }
                        // Pode estar em modo raw antigo ou não ser MicroPython.
                        session.writeByte(CTRL_B)
                        return@withCapture fail(
                            "A placa não respondeu ao Raw REPL. Confirme se o MicroPython está instalado e rodando."
                        )
                    }
                    cap.drain()

                    val payload = code.toByteArray(Charsets.UTF_8) + byteArrayOf(CTRL_D.toByte())
                    if (!session.write(payload)) {
                        return@withCapture fail("Falha ao enviar dados pela USB. A placa foi desconectada?")
                    }

                    val okBytes = cap.readUntil(OK_BYTES, 4000, shouldStop)
                    if (okBytes == null) {
                        if (stopped()) {
                            return@withCapture fail("Interrompido pelo usuário.", interrupted = true)
                        }
                        session.writeByte(CTRL_C)
                        session.writeByte(CTRL_C)
                        return@withCapture fail("Tempo esgotado ao compilar o código na placa.", timedOut = true)
                    }

                    val outputBytes = cap.readUntil(EOF, timeoutMs, shouldStop)
                    if (outputBytes == null) {
                        if (stopped()) {
                            runCatching { session.writeByte(CTRL_C) }
                            val tail = cap.readSome(120, null) ?: ByteArray(0)
                            return@withCapture fail(
                                "Interrompido pelo usuário.",
                                interrupted = true,
                                stdout = cleanOutput(tail),
                            )
                        }
                        runCatching {
                            session.writeByte(CTRL_C)
                            Thread.sleep(30)
                            session.writeByte(CTRL_C)
                        }
                        val tail = cap.readSome(350, null) ?: ByteArray(0)
                        return@withCapture fail(
                            "Tempo esgotado (${timeoutMs / 1000}s). O script foi interrompido.",
                            timedOut = true,
                            stdout = cleanOutput(tail),
                        )
                    }
                    val stdout = cleanOutput(stripMarker(outputBytes))

                    val errBytes = cap.readUntil(EOF, 1500, null)
                    if (errBytes == null) {
                        return@withCapture fail(
                            "Resposta incompleta da placa (sem o terminador de erro).",
                            timedOut = true,
                            stdout = stdout,
                        )
                    }
                    val stderr = cleanOutput(stripMarker(errBytes))

                    // Consome o prompt ">" do Raw REPL antes de sair.
                    cap.readUntil(PROMPT_GT, 200, null)
                    if (leaveFriendly) {
                        leaveRaw(session, cap)
                    }
                    ExecResult(stdout, stderr, true, false, false, elapsedMs(), null)
                } catch (e: Exception) {
                    fail(e.message ?: "Falha de comunicação com a placa.")
                }
            }
        }
    }

    fun parseInfo(output: String): BoardInfo? {
        val values = mutableMapOf<String, String>()
        for (line in output.replace("\r", "").split("\n")) {
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            if (key in setOf("VER", "IMPL", "BOARD", "FREQ", "UID", "MEM")) {
                values[key] = line.substring(idx + 1).trim()
            }
        }
        if (values["VER"] == null && values["BOARD"] == null) return null
        return BoardInfo(
            version = values["VER"].orEmpty().ifBlank { "?" },
            implementation = values["IMPL"].orEmpty().ifBlank { "?" },
            board = values["BOARD"].orEmpty().ifBlank { "ESP32-C3" },
            freqHz = values["FREQ"]?.toLongOrNull(),
            uniqueId = values["UID"].orEmpty().ifBlank { "?" },
            freeMem = values["MEM"]?.toLongOrNull(),
        )
    }

    /**
     * Detecta MicroPython e coleta informações da placa.
     * Devolve (null, resultado) quando a placa não respondeu como MicroPython,
     * preservando o erro para os logs de diagnóstico.
     */
    suspend fun probeWithError(session: SerialSession): Pair<BoardInfo?, ExecResult> {
        val result = execRaw(session, INFO_CODE, timeoutMs = 2500, leaveFriendly = true)
        if (result.error != null || result.timedOut || result.interrupted) return null to result
        return parseInfo(result.stdout) to result
    }

    /** Detecta MicroPython e coleta informações da placa. Devolve null se não responder. */
    suspend fun probe(session: SerialSession): BoardInfo? = probeWithError(session).first

    /** Interrompe um script em execução (pode ser chamado de outra thread). */
    fun interrupt(session: SerialSession) {
        runCatching {
            session.writeByte(CTRL_C)
            Thread.sleep(25)
            session.writeByte(CTRL_C)
        }
    }

    /** Sai do Raw REPL e dá um soft reboot (Ctrl-B, Ctrl-D). */
    suspend fun softReboot(session: SerialSession) {
        if (!session.isOpen()) return
        session.commandMutex.withLock {
            session.withCapture(mirrorToTerminal = false) { cap ->
                cap.drain()
                session.writeByte(CTRL_B)
                Thread.sleep(120)
                cap.drain()
                session.writeByte(CTRL_D)
                Thread.sleep(40)
            }
        }
    }

    suspend fun listFiles(session: SerialSession): List<RemoteFile> {
        val code = """
import os, binascii
for _n in os.listdir():
    try:
        _st = os.stat(_n)
        _s = _st[6]
        _d = 1 if (_st[0] & 0x4000) else 0
    except Exception:
        _s = 0
        _d = 0
    print("F:" + binascii.b2a_base64(_n.encode()).decode().strip() + ":" + str(_s) + ":" + str(_d))
"""
        val result = execRaw(session, code, timeoutMs = 4000)
        if (result.error != null) throw IOException(result.error)
        if (result.stderr.isNotBlank()) throw IOException(result.stderr)
        val files = mutableListOf<RemoteFile>()
        val decoder = Base64.getDecoder()
        for (line in result.stdout.split("\n")) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("F:")) continue
            val parts = trimmed.split(":")
            if (parts.size < 4) continue
            val name = try {
                String(decoder.decode(parts[1]), Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }
            files += RemoteFile(
                name = name,
                size = parts[2].toLongOrNull() ?: 0L,
                isDirectory = parts[3].trim() == "1",
            )
        }
        return files.sortedWith(compareBy<RemoteFile> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun writeFile(session: SerialSession, name: String, data: ByteArray) {
        val quoted = pyString(name)
        val encoder = Base64.getEncoder()
        var offset = 0
        var first = true
        do {
            val end = minOf(offset + FILE_CHUNK, data.size)
            val chunk = data.copyOfRange(offset, end)
            val b64 = encoder.encodeToString(chunk)
            val mode = if (first) "wb" else "ab"
            val code = "import binascii\n_f = open($quoted, \"$mode\")\ntry:\n    _f.write(binascii.a2b_base64(\"$b64\"))\nfinally:\n    _f.close()\n"
            val result = execRaw(session, code, timeoutMs = 6000, leaveFriendly = false)
            if (result.error != null) throw IOException(result.error)
            if (result.stderr.isNotBlank()) throw IOException("Falha ao gravar $name: ${result.stderr}")
            first = false
            offset = end
        } while (offset < data.size)
        // Volta ao REPL amigável ao final da sequência de blocos.
        session.commandMutex.withLock {
            session.withCapture(mirrorToTerminal = false) { cap -> leaveRaw(session, cap) }
        }
    }

    suspend fun readFile(session: SerialSession, name: String, maxBytes: Int = MAX_READ_BYTES): ByteArray {
        val quoted = pyString(name)
        val out = ByteArrayOutputStream()
        var offset = 0
        while (true) {
            if (offset > maxBytes) throw IOException("Arquivo grande demais para visualizar (limite de ${maxBytes / 1024} KB).")
            val code = """
import binascii
_f = open($quoted, "rb")
try:
    _f.seek($offset)
    _d = _f.read($READ_CHUNK)
finally:
    _f.close()
print("F:" + binascii.b2a_base64(_d).decode().strip())
"""
            val result = execRaw(session, code, timeoutMs = 4000)
            if (result.error != null) throw IOException(result.error)
            if (result.stderr.isNotBlank()) throw IOException(result.stderr)
            val line = result.stdout.split("\n").firstOrNull { it.trim().startsWith("F:") }
                ?: throw IOException("Resposta inesperada ao ler $name.")
            val payload = line.trim().removePrefix("F:")
            val chunk = if (payload.isEmpty()) ByteArray(0) else Base64.getDecoder().decode(payload)
            out.write(chunk)
            offset += chunk.size
            if (chunk.size < READ_CHUNK) break
            if (out.size() > maxBytes) throw IOException("Arquivo grande demais para visualizar (limite de ${maxBytes / 1024} KB).")
        }
        return out.toByteArray()
    }

    suspend fun deleteFile(session: SerialSession, name: String) {
        val result = execRaw(session, "import os\nos.remove(${pyString(name)})\n", timeoutMs = 4000)
        if (result.error != null) throw IOException(result.error)
        if (result.stderr.isNotBlank()) throw IOException(result.stderr)
    }

    suspend fun runFile(session: SerialSession, name: String, timeoutMs: Long = 30_000): ExecResult {
        val code = "exec(open(${pyString(name)}, \"rb\").read())\n"
        return execRaw(session, code, timeoutMs = timeoutMs)
    }

    /** Escapa uma string Kotlin como literal Python entre aspas duplas. */
    fun pyString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20 || c.code == 0x7F) {
                    append("\\x%02x".format(c.code))
                } else {
                    append(c)
                }
            }
        }
        append('"')
    }

    fun isValidFileName(name: String): Boolean {
        if (name.isBlank() || name == "." || name == "..") return false
        if (name.length > 64) return false
        return Regex("^[A-Za-z0-9_][A-Za-z0-9_.-]*$").matches(name)
    }
}
