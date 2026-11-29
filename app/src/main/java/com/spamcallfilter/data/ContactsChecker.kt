package com.spamcallfilter.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import java.util.concurrent.ConcurrentHashMap

/** Contato encontrado na agenda. */
data class ContactInfo(val name: String, val photoUri: String?)

object ContactsChecker {

    /** Cache curto para a UI (lista do registro), evitando consultar a agenda a cada recomposição. */
    private const val CACHE_TTL_MS = 60_000L
    private data class Cached(val info: ContactInfo?, val at: Long)
    private val cache = ConcurrentHashMap<String, Cached>()

    /**
     * true = está na agenda, false = não está, null = não foi possível verificar (sem permissão/erro).
     * Tipicamente poucas dezenas de ms (RNF01: < 300 ms). Não usa cache: a triagem sempre lê a agenda atual.
     */
    fun isInContacts(context: Context, number: String?): Boolean? {
        if (number.isNullOrBlank()) return false
        if (!hasPermission(context)) return null
        return try {
            find(context, number) != null
        } catch (e: Exception) {
            null
        }
    }

    /** Nome e foto do contato, ou null se não estiver na agenda / sem permissão. Com cache (para a UI). */
    fun findContact(context: Context, number: String?): ContactInfo? {
        if (number.isNullOrBlank() || !hasPermission(context)) return null
        val key = PhoneNumbers.key(number)
        val now = System.currentTimeMillis()
        cache[key]?.let { if (now - it.at < CACHE_TTL_MS) return it.info }
        val info = runCatching { find(context, number) }.getOrNull()
        cache[key] = Cached(info, now)
        return info
    }

    private fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun find(context: Context, number: String): ContactInfo? {
        val d = PhoneNumbers.digits(number)
        val candidates = buildList {
            add(number)
            if (d.startsWith("55") && d.length >= 12) add(d.drop(2))
            if (d.startsWith("0") && d.length >= 11) add(d.trimStart('0'))
            if (d.length in 10..11) add("+55$d")
            if (d.length == 11 && d[2] == '9') add(d.take(2) + d.drop(3)) // contato salvo sem o 9
        }.distinct()
        for (c in candidates) lookup(context, c)?.let { return it }
        return scanAllNumbers(context, number)
    }

    /**
     * Plano B: percorre todos os telefones da agenda comparando os últimos dígitos.
     * Cobre formatos que o PhoneLookup não reconhece (código de operadora "0 15 21…",
     * contato salvo sem DDD ou sem o 9, números de SIM/conta Samsung etc.).
     */
    private fun scanAllNumbers(context: Context, number: String): ContactInfo? {
        val incoming = PhoneNumbers.digits(number)
        if (incoming.length < 8) return null
        val proj = arrayOf(Phone.NUMBER, Phone.NORMALIZED_NUMBER, Phone.DISPLAY_NAME, Phone.PHOTO_URI)
        context.contentResolver.query(Phone.CONTENT_URI, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                for (i in 0..1) {
                    val saved = PhoneNumbers.digits(c.getString(i))
                    if (saved.length >= 8 && sameSubscriber(incoming, saved)) {
                        return ContactInfo(c.getString(2).orEmpty().ifBlank { PhoneNumbers.pretty(number) }, c.getString(3))
                    }
                }
            }
        }
        return null
    }

    /** Mesmo assinante: últimos 8 dígitos iguais e, se ambos tiverem DDD, o DDD também. */
    private fun sameSubscriber(a: String, b: String): Boolean {
        if (a.takeLast(8) != b.takeLast(8)) return false
        val ddA = ddd(a)
        val ddB = ddd(b)
        return ddA == null || ddB == null || ddA == ddB
    }

    /** DDD de um número com 10/11 dígitos significativos (ignora +55 / zeros / operadora). */
    private fun ddd(d: String): String? {
        val core = when {
            d.length >= 11 && d.takeLast(9).first() == '9' -> d.takeLast(11)
            d.length >= 10 -> d.takeLast(10)
            else -> return null
        }
        return core.take(2)
    }

    private fun lookup(context: Context, number: String): ContactInfo? {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val proj = arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI)
        context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                return ContactInfo(c.getString(0).orEmpty().ifBlank { PhoneNumbers.pretty(number) }, c.getString(1))
            }
        }
        return null
    }
}
