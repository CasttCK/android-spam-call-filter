package com.spamcallfilter.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog.Calls

enum class CallKind { INCOMING, OUTGOING, MISSED, REJECTED, OTHER }

/** Uma ligação do histórico do sistema (o mesmo que o app de Telefone da Samsung mostra). */
data class SystemCall(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val kind: CallKind,
    val date: Long,
    val durationSec: Long,
)

object SystemCallLog {
    private const val LIMIT = 500

    /** Diferença máxima entre o registro do sistema e o nosso para considerar a mesma ligação. */
    private const val MATCH_WINDOW_MS = 60_000L

    fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    /**
     * Ligações "comuns": tudo do histórico do sistema, exceto as que o próprio filtro barrou ou
     * silenciou (essas ficam na aba Bloqueadas) e as bloqueadas pelo sistema.
     */
    fun loadNormal(context: Context, blocked: List<CallEntry>): List<SystemCall> {
        if (!hasPermission(context)) return emptyList()
        val blockedByKey = blocked.filter { it.status.blocked }.groupBy { PhoneNumbers.key(it.number) }
        val out = ArrayList<SystemCall>()
        val proj = arrayOf(Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.DURATION)
        runCatching {
            context.contentResolver.query(Calls.CONTENT_URI, proj, null, null, "${Calls.DATE} DESC")?.use { c ->
                while (c.moveToNext() && out.size < LIMIT) {
                    val type = c.getInt(3)
                    if (type == Calls.BLOCKED_TYPE) continue
                    val number = c.getString(1).orEmpty()
                    val date = c.getLong(4)
                    val wasFiltered = blockedByKey[PhoneNumbers.key(number)]
                        ?.any { kotlin.math.abs(it.timestamp - date) < MATCH_WINDOW_MS } == true
                    if (wasFiltered) continue
                    out += SystemCall(
                        id = c.getLong(0),
                        number = number,
                        cachedName = c.getString(2)?.takeIf { it.isNotBlank() },
                        kind = when (type) {
                            Calls.INCOMING_TYPE, Calls.ANSWERED_EXTERNALLY_TYPE -> CallKind.INCOMING
                            Calls.OUTGOING_TYPE -> CallKind.OUTGOING
                            Calls.MISSED_TYPE -> CallKind.MISSED
                            Calls.REJECTED_TYPE -> CallKind.REJECTED
                            else -> CallKind.OTHER
                        },
                        date = date,
                        durationSec = c.getLong(5),
                    )
                }
            }
        }
        return out
    }
}
