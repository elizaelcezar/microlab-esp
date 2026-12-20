package app.microlab.esp.ui

import app.microlab.esp.esp.BoardInfo
import app.microlab.esp.esp.RemoteFile

enum class BoardStage { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class BoardUi(
    val key: String,
    val title: String,
    val serial: String?,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
    val isNativeEsp: Boolean,
    val stage: BoardStage = BoardStage.DISCONNECTED,
    val info: BoardInfo? = null,
    val message: String? = null,
    val files: List<RemoteFile> = emptyList(),
    val filesLoading: Boolean = false,
    val filesError: String? = null,
) {
    val isConnected: Boolean get() = stage == BoardStage.CONNECTED
    val hasMicroPython: Boolean get() = isConnected && info != null

    val shortSerial: String
        get() {
            val s = serial ?: return "serial indisponível"
            return if (s.length <= 12) s else s.take(6) + "…" + s.takeLast(4)
        }
}

enum class FlashPhase {
    IDLE,
    PREPARING,
    WAITING_PERMISSION,
    WAITING_BOOTLOADER,
    SYNCING,
    WRITING,
    REBOOTING,
    VERIFYING,
    DONE,
    FAILED,
}

data class FlashState(
    val active: Boolean = false,
    val targetKey: String? = null,
    val targetLabel: String? = null,
    val phase: FlashPhase = FlashPhase.IDLE,
    val progress: Float = 0f,
    val indeterminate: Boolean = true,
    val message: String = "",
    val log: List<String> = emptyList(),
    val error: String? = null,
    val firmwareName: String = "",
    val firmwareVersion: String = "",
    val boardInfo: BoardInfo? = null,
)

data class BoardOutput(
    val label: String,
    val status: String = "Aguardando…",
    val stdout: String = "",
    val stderr: String = "",
    val running: Boolean = false,
    val ok: Boolean? = null,
)

data class ProjectRunState(
    val running: Boolean = false,
    val mode: String = "",
    val logs: List<String> = emptyList(),
    val outputs: Map<String, BoardOutput> = emptyMap(),
)

data class FirmwareInfo(
    val assetName: String = "firmware/micropython_esp32c3.bin",
    val fileName: String = "ESP32_GENERIC_C3-20260824-v1.29.0.bin",
    val version: String = "MicroPython v1.29.0",
    val board: String = "ESP32_GENERIC_C3",
    val date: String = "24/08/2026",
    val sizeBytes: Long = 1_754_736L,
    val sha256: String = "bf72ed9eb88ad3a8f49d02c3d371f9ea34c90a8a303aeb9e324d8efd4a2a655a",
)
