package app.microlab.esp.esp

import java.io.ByteArrayOutputStream

/**
 * Buffer de captura de bytes recebidos da placa durante um comando.
 * O leitor USB entrega os bytes em [offer]; o comando aguarda marcadores em
 * [readUntilAny] / [readSome]. Tudo é thread-safe e cancelável por [shouldStop].
 */
class Capture {
    private val lock = Object()
    private val buffer = ByteArrayOutputStream()

    @Volatile
    private var closed = false

    fun offer(data: ByteArray) {
        synchronized(lock) {
            if (closed) return
            buffer.write(data)
            lock.notifyAll()
        }
    }

    fun close() {
        synchronized(lock) {
            closed = true
            lock.notifyAll()
        }
    }

    /**
     * Consome bytes até encontrar um dos marcadores (inclusive).
     * Retorna o par (bytes consumidos, marcador encontrado) ou null em timeout,
     * cancelamento ou buffer fechado sem o marcador.
     */
    fun readUntilAny(
        markers: List<ByteArray>,
        timeoutMs: Long,
        shouldStop: (() -> Boolean)? = null,
    ): Pair<ByteArray, ByteArray>? {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        synchronized(lock) {
            while (true) {
                val current = buffer.toByteArray()
                for (marker in markers) {
                    val idx = indexOf(current, marker)
                    if (idx >= 0) {
                        val end = idx + marker.size
                        val consumed = current.copyOfRange(0, end)
                        buffer.reset()
                        buffer.write(current, end, current.size - end)
                        return consumed to marker
                    }
                }
                if (closed || shouldStop?.invoke() == true) return null
                val remainingNanos = deadline - System.nanoTime()
                if (remainingNanos <= 0L) return null
                val waitMs = (remainingNanos / 1_000_000L).coerceIn(1L, 40L)
                try {
                    lock.wait(waitMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
        }
    }

    fun readUntil(marker: ByteArray, timeoutMs: Long, shouldStop: (() -> Boolean)? = null): ByteArray? =
        readUntilAny(listOf(marker), timeoutMs, shouldStop)?.first

    /**
     * Aguarda até [timeoutMs] por qualquer byte e retorna tudo o que houver no
     * buffer. Retorna null se nada chegar (ou se fechado/cancelado sem dados).
     */
    fun readSome(timeoutMs: Long, shouldStop: (() -> Boolean)? = null): ByteArray? {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        synchronized(lock) {
            while (true) {
                if (buffer.size() > 0) return drainLocked()
                if (closed || shouldStop?.invoke() == true) return null
                val remainingNanos = deadline - System.nanoTime()
                if (remainingNanos <= 0L) return null
                val waitMs = (remainingNanos / 1_000_000L).coerceIn(1L, 40L)
                try {
                    lock.wait(waitMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
        }
    }

    /** Retorna e limpa imediatamente todo o conteúdo disponível. */
    fun drain(): ByteArray = synchronized(lock) { drainLocked() }

    private fun drainLocked(): ByteArray {
        if (buffer.size() == 0) return ByteArray(0)
        val out = buffer.toByteArray()
        buffer.reset()
        return out
    }

    companion object {
        fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
            if (needle.isEmpty()) return 0
            if (needle.size > haystack.size) return -1
            outer@ for (i in 0..haystack.size - needle.size) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return i
            }
            return -1
        }
    }
}
