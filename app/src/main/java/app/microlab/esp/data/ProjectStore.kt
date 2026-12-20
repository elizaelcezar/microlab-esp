package app.microlab.esp.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persistência local dos projetos em JSON (sem rede, sem banco externo). */
class ProjectStore(context: Context) {
    private val file = File(context.filesDir, "projects.json")

    fun load(): List<Project>? {
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("projects") ?: JSONArray()
            val out = mutableListOf<Project>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                out += parseProject(obj)
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    fun save(projects: List<Project>) {
        val root = JSONObject()
        root.put("version", 1)
        val array = JSONArray()
        for (project in projects) array.put(serializeProject(project))
        root.put("projects", array)
        val tmp = File(file.parentFile, "projects.json.tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(root.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun serializeProject(project: Project): JSONObject {
        val obj = JSONObject()
        obj.put("id", project.id)
        obj.put("name", project.name)
        obj.put("description", project.description)
        obj.put("createdAt", project.createdAt)
        obj.put("updatedAt", project.updatedAt)
        val files = JSONArray()
        for (f in project.files) {
            files.put(JSONObject().put("name", f.name).put("content", f.content))
        }
        obj.put("files", files)
        val devices = JSONArray()
        for (d in project.devices) {
            devices.put(
                JSONObject()
                    .put("deviceKey", d.deviceKey)
                    .put("alias", d.alias)
                    .put("role", d.role)
            )
        }
        obj.put("devices", devices)
        return obj
    }

    private fun parseProject(obj: JSONObject): Project {
        val files = mutableListOf<ProjectFile>()
        val filesArray = obj.optJSONArray("files") ?: JSONArray()
        for (i in 0 until filesArray.length()) {
            val f = filesArray.optJSONObject(i) ?: continue
            files += ProjectFile(
                name = f.optString("name", "main.py"),
                content = f.optString("content", ""),
            )
        }
        val devices = mutableListOf<ProjectDevice>()
        val devicesArray = obj.optJSONArray("devices") ?: JSONArray()
        for (i in 0 until devicesArray.length()) {
            val d = devicesArray.optJSONObject(i) ?: continue
            val key = d.optString("deviceKey", "")
            if (key.isBlank()) continue
            devices += ProjectDevice(
                deviceKey = key,
                alias = d.optString("alias", "placa"),
                role = d.optString("role", "principal"),
            )
        }
        return Project(
            id = obj.optString("id", java.util.UUID.randomUUID().toString()),
            name = obj.optString("name", "Projeto"),
            description = obj.optString("description", ""),
            files = files.ifEmpty { listOf(ProjectFile("main.py", "")) },
            devices = devices,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
        )
    }
}
