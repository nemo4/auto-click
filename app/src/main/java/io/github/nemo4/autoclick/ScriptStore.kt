package io.github.nemo4.autoclick

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** 스크립트 하나를 JSON 파일 하나로 저장한다. 메인 스레드에서만 호출한다. */
class ScriptStore(private val dir: File) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val _scripts = MutableStateFlow<List<Script>>(emptyList())
    val scripts: StateFlow<List<Script>> = _scripts.asStateFlow()

    /** 읽지 못한 파일. 지우지 않고 그대로 두며 화면에 개수만 알린다. */
    var unreadableFiles: List<String> = emptyList()
        private set

    init {
        dir.mkdirs()
        val bad = mutableListOf<String>()
        val loaded = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { file ->
            read(file) ?: run { bad += file.name; null }
        }
        unreadableFiles = bad
        _scripts.value = loaded.sorted()
    }

    fun get(id: String): Script? = _scripts.value.find { it.id == id }

    fun create(orientation: Orientation): Script {
        val names = _scripts.value.mapTo(HashSet()) { it.name }
        val name = generateSequence(1) { it + 1 }.map { "스크립트 $it" }.first { it !in names }
        return Script(UUID.randomUUID().toString(), name, orientation = orientation).also(::save)
    }

    fun duplicate(id: String): Script? = get(id)
        ?.let { it.copy(id = UUID.randomUUID().toString(), name = "${it.name} 복사본") }
        ?.also(::save)

    @Throws(IOException::class)
    fun save(script: Script) {
        // 쓰는 도중 앱이 죽어도 기존 파일이 깨지지 않게 임시 파일을 거친다.
        val tmp = File(dir, "${script.id}.tmp")
        tmp.writeText(json.encodeToString(Script.serializer(), script))
        Files.move(tmp.toPath(), fileOf(script.id).toPath(), StandardCopyOption.REPLACE_EXISTING)
        _scripts.value = (_scripts.value.filter { it.id != script.id } + script).sorted()
    }

    fun delete(id: String) {
        fileOf(id).delete()
        _scripts.value = _scripts.value.filter { it.id != id }
    }

    private fun fileOf(id: String) = File(dir, "$id.json")

    private fun read(file: File): Script? = try {
        json.decodeFromString(Script.serializer(), file.readText())
            .takeIf { it.schemaVersion <= SCHEMA_VERSION && it.id == file.nameWithoutExtension }
            ?.sanitized()
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IOException) {
        null
    }

    private fun List<Script>.sorted() = sortedWith(compareBy({ it.name }, { it.id }))
}
