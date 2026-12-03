package com.spamcallfilter.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class CallStatus(val label: String, val blocked: Boolean) {
    ALLOWED_CONTACT("Liberada (contato)", false),
    ALLOWED_WHITELIST("Liberada (lista de permitidos)", false),
    ALLOWED_DDD("Liberada (DDD liberado)", false),
    ALLOWED_FILTER_OFF("Liberada (filtro desligado)", false),
    ALLOWED_REPEAT("Liberada (ligou de novo)", false),
    ALLOWED_UNVERIFIED("Liberada (agenda inacessível)", false),
    SILENCED("Silenciada", true),
    BLOCKED_SCREENING("Bloqueada na triagem", true),
    BLOCKED_BLACKLIST("Bloqueada (lista de bloqueio)", true),
    BLOCKED_PRIVATE("Bloqueada (número oculto)", true),
    BLOCKED_DDD("Bloqueada (DDD bloqueado)", true),
}

data class CallEntry(
    val id: Long,
    val number: String,
    val timestamp: Long,
    val status: CallStatus,
    val detail: String = "",
)

/**
 * Registro local em arquivo JSON privado do app. Nada sai do aparelho (RNF02).
 * Os serviços de chamada rodam no mesmo processo da UI, então a tela atualiza ao vivo.
 */
object CallLogStore {
    private const val MAX_ENTRIES = 500
    private lateinit var file: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val idGen = AtomicLong(System.currentTimeMillis())
    private val _entries = MutableStateFlow<List<CallEntry>>(emptyList())
    val entries: StateFlow<List<CallEntry>> = _entries.asStateFlow()

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.applicationContext.filesDir, "call_log.json")
        _entries.value = load()
    }

    @Synchronized
    fun add(number: String?, status: CallStatus, detail: String = "") {
        val entry = CallEntry(idGen.incrementAndGet(), number.orEmpty(), System.currentTimeMillis(), status, detail)
        _entries.value = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        persist()
    }

    @Synchronized
    fun remove(id: Long) {
        _entries.value = _entries.value.filterNot { it.id == id }
        persist()
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        persist()
    }

    /** Usado pela regra "liberar quem insistir": houve bloqueio deste número dentro da janela? */
    fun recentlyRejected(number: String?, windowMs: Long): Boolean {
        if (number.isNullOrBlank()) return false
        val limit = System.currentTimeMillis() - windowMs
        return _entries.value.any {
            it.timestamp >= limit && it.status.blocked && PhoneNumbers.same(it.number, number)
        }
    }

    private fun persist() {
        scope.launch {
            writeMutex.withLock {
                val snapshot = _entries.value // sempre grava o estado mais recente
                val arr = JSONArray()
                snapshot.forEach {
                    arr.put(JSONObject().apply {
                        put("id", it.id); put("n", it.number); put("t", it.timestamp)
                        put("s", it.status.name); put("d", it.detail)
                    })
                }
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(arr.toString())
                    tmp.delete()
                }
            }
        }
    }

    private fun load(): List<CallEntry> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val status = runCatching { CallStatus.valueOf(o.getString("s")) }.getOrNull()
                ?: return@mapNotNull null
            CallEntry(o.getLong("id"), o.optString("n"), o.getLong("t"), status, o.optString("d"))
        }
    }.getOrDefault(emptyList()).also { list ->
        list.maxOfOrNull { it.id }?.let { max -> if (max >= idGen.get()) idGen.set(max + 1) }
    }
}
