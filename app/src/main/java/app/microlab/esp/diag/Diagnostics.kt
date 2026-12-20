package app.microlab.esp.diag

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LogLevel(val letter: String) {
    DEBUG("D"),
    INFO("I"),
    WARN("W"),
    ERROR("E"),
}

enum class DiagnosticFilter(val label: String) {
    ALL("Tudo"),
    ERRORS("Somente erros"),
}

data class LogEntry(
    val id: Long,
    val timestamp: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val details: String? = null,
)

/**
 * Central de logs inteligentes do MicroLab ESP.
 *
 * - Mantém em memória os últimos eventos (USB, conexão, REPL, gravação,
 *   projetos, exceções com stack trace) em ordem cronológica.
 * - Captura crashes não tratados e os recupera na próxima abertura.
 * - Gera um relatório pronto para copiar/colar com ambiente, estado atual das
 *   placas, firmware, logs e stack traces.
 */
object Diagnostics {
    private const val MAX_ENTRIES = 600
    private const val MAX_MESSAGE_CHARS = 1200
    private const val MAX_DETAILS_CHARS = 8000
    private const val MAX_REPORT_CHARS = 100_000
    private const val CRASH_FILE = "crash_last.txt"

    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>()
    private val nextId = AtomicLong(0)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            initialized = true
        }
        val appContext = context.applicationContext

        // Recupera crash da execução anterior, se houver.
        val crashFile = File(appContext.filesDir, CRASH_FILE)
        if (crashFile.exists()) {
            val previousCrash = runCatching { crashFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!previousCrash.isNullOrBlank()) {
                error(
                    tag = "CRASH",
                    message = "O app foi encerrado inesperadamente na execução anterior.",
                    details = previousCrash,
                )
            }
            runCatching { crashFile.delete() }
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val details = buildString {
                    appendLine("Thread: ${thread.name}")
                    appendLine("Exceção: ${throwable.javaClass.name}: ${throwable.message ?: "(sem mensagem)"}")
                    appendLine(throwable.stackTraceToString())
                }.take(MAX_DETAILS_CHARS)
                log(
                    level = LogLevel.ERROR,
                    tag = "CRASH",
                    message = "Exceção não tratada: ${throwable.javaClass.simpleName}: ${throwable.message ?: "(sem mensagem)"}",
                    details = details,
                )
                runCatching {
                    File(appContext.filesDir, CRASH_FILE).writeText(details, Charsets.UTF_8)
                }
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        info(
            tag = "APP",
            message = "MicroLab ESP iniciado.",
            details = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.MANUFACTURER} ${Build.MODEL}",
        )
    }

    fun log(
        level: LogLevel,
        tag: String,
        message: String,
        throwable: Throwable? = null,
        details: String? = null,
    ): LogEntry {
        val cleanDetails = buildDetails(details, throwable)
        val entry = LogEntry(
            id = nextId.incrementAndGet(),
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag.take(16).uppercase(Locale.US),
            message = message.take(MAX_MESSAGE_CHARS),
            details = cleanDetails,
        )
        synchronized(lock) {
            buffer.addLast(entry)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
            _entries.value = buffer.toList()
        }
        return entry
    }

    fun debug(tag: String, message: String, details: String? = null): LogEntry =
        log(LogLevel.DEBUG, tag, message, null, details)

    fun info(tag: String, message: String, details: String? = null): LogEntry =
        log(LogLevel.INFO, tag, message, null, details)

    fun warn(tag: String, message: String, throwable: Throwable? = null, details: String? = null): LogEntry =
        log(LogLevel.WARN, tag, message, throwable, details)

    fun error(tag: String, message: String, throwable: Throwable? = null, details: String? = null): LogEntry =
        log(LogLevel.ERROR, tag, message, throwable, details)

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun snapshot(): List<LogEntry> = synchronized(lock) { buffer.toList() }

    fun entriesFor(filter: DiagnosticFilter): List<LogEntry> = when (filter) {
        DiagnosticFilter.ALL -> snapshot()
        DiagnosticFilter.ERRORS -> snapshot().filter { it.level == LogLevel.ERROR }
    }

    fun count(level: LogLevel): Int = synchronized(lock) { buffer.count { it.level == level } }

    private fun buildDetails(details: String?, throwable: Throwable?): String? {
        val parts = mutableListOf<String>()
        if (!details.isNullOrBlank()) parts += details.trimEnd()
        if (throwable != null) {
            parts += buildString {
                appendLine("Exceção: ${throwable.javaClass.name}: ${throwable.message ?: "(sem mensagem)"}")
                append(throwable.stackTraceToString().trimEnd())
            }
        }
        if (parts.isEmpty()) return null
        val joined = parts.joinToString("\n")
        return if (joined.length <= MAX_DETAILS_CHARS) joined else joined.take(MAX_DETAILS_CHARS) + "\n… (detalhes truncados)"
    }

    fun formatEntry(entry: LogEntry): String {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.timestamp))
        return buildString {
            append("[$time] ${entry.level.letter}/${entry.tag}  ${entry.message}")
            val extra = entry.details
            if (!extra.isNullOrBlank()) {
                for (line in extra.lines()) {
                    append("\n    ").append(line)
                }
            }
        }
    }

    fun environmentReport(context: Context): String = buildString {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = packageInfo?.versionName ?: "?"
        val versionCode = when {
            packageInfo == null -> 0L
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> packageInfo.longVersionCode
            else -> @Suppress("DEPRECATION") packageInfo.versionCode.toLong()
        }
        appendLine("App: MicroLab ESP $versionName (versionCode $versionCode) • pacote ${context.packageName}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Hardware: ${Build.DEVICE} / ${Build.BOARD} / ${Build.HARDWARE}")
        appendLine("Idioma: ${Locale.getDefault()}")
        appendLine("Data/hora: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
    }

    /**
     * Monta o texto completo para copiar e colar. Inclui cabeçalho do ambiente,
     * resumo do estado atual (portas, placas, firmware, execução), logs
     * filtrados e detalhes/stack traces.
     */
    fun buildReport(
        context: Context,
        filteredEntries: List<LogEntry>,
        totalEntries: Int,
        stateSummary: String,
        filter: DiagnosticFilter,
    ): String {
        val report = buildString {
            appendLine("=== MicroLab ESP — Relatório de diagnóstico ===")
            appendLine(environmentReport(context))
            appendLine()
            appendLine("--- Estado no momento da cópia ---")
            appendLine(stateSummary.trimEnd().ifBlank { "(sem estado disponível)" })
            appendLine()
            appendLine("--- Logs (${filteredEntries.size} de $totalEntries entradas; filtro: ${filter.label}) ---")
            if (filteredEntries.isEmpty()) {
                appendLine("(nenhum evento registrado para este filtro)")
            } else {
                for (entry in filteredEntries) {
                    appendLine(formatEntry(entry))
                }
            }
            appendLine()
            appendLine("=== Fim do relatório ===")
        }
        if (report.length <= MAX_REPORT_CHARS) return report
        val keepEnd = MAX_REPORT_CHARS - 5000 - 120
        return report.take(5000) +
            "\n… (parte central truncada para caber em $MAX_REPORT_CHARS caracteres) …\n" +
            report.takeLast(keepEnd)
    }
}
