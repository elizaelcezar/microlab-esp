package app.microlab.esp.data

data class ProjectFile(
    val name: String,
    val content: String,
)

data class ProjectDevice(
    val deviceKey: String,
    val alias: String,
    val role: String,
)

data class Project(
    val id: String,
    val name: String,
    val description: String,
    val files: List<ProjectFile>,
    val devices: List<ProjectDevice> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun device(deviceKey: String): ProjectDevice? = devices.firstOrNull { it.deviceKey == deviceKey }
}

data class ActivityItem(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
)
