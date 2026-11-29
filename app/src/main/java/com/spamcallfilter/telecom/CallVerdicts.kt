package com.spamcallfilter.telecom

import com.spamcallfilter.data.PhoneNumbers

enum class Verdict { SILENCE }

/**
 * Ponte entre a triagem (CallScreeningService) e o InCallService: a triagem marca o número e,
 * milissegundos depois, o InCallService consome a marca quando a chamada é adicionada.
 */
object CallVerdicts {
    private const val TTL_MS = 30_000L
    private data class Mark(val verdict: Verdict, val at: Long)
    private val marks = HashMap<String, Mark>()

    @Synchronized
    fun mark(number: String?, verdict: Verdict) {
        val key = PhoneNumbers.key(number)
        if (key.isEmpty()) return
        marks[key] = Mark(verdict, System.currentTimeMillis())
    }

    @Synchronized
    fun consume(number: String?): Verdict? {
        val now = System.currentTimeMillis()
        marks.entries.removeAll { now - it.value.at > TTL_MS }
        val key = marks.keys.firstOrNull { PhoneNumbers.same(it, number) } ?: return null
        return marks.remove(key)?.verdict
    }
}
