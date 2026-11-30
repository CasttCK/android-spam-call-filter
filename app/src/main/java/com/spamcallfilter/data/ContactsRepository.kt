package com.spamcallfilter.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import java.text.Normalizer

data class PhoneEntry(val number: String, val label: String)

data class PhoneContact(
    val id: Long,
    val name: String,
    val photoUri: String?,
    val numbers: List<PhoneEntry>,
) {
    /** Nome sem acentos e em minúsculas, para busca. */
    val searchName: String = normalize(name)

    /** Nome convertido para teclas do teclado (ex.: "Ana" -> "262"), para busca estilo T9. */
    val t9Name: String = searchName.map { T9[it] ?: if (it.isDigit()) it else ' ' }.joinToString("")

    /** Busca da aba Contatos: parte do nome (sem acento) ou parte do número. */
    fun matches(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (searchName.contains(normalize(q))) return true
        val qd = PhoneNumbers.digits(q)
        return qd.length >= 2 && q.all { it.isDigit() || it in " +()-" } &&
            numbers.any { PhoneNumbers.digits(it.number).contains(qd) }
    }

    /** Busca a partir do teclado: dígitos do número ou início de uma palavra do nome em T9. */
    fun matchesDialpad(digits: String): Boolean {
        if (digits.length < 2) return false
        if (numbers.any { PhoneNumbers.digits(it.number).contains(digits) }) return true
        return t9Name.split(' ').any { it.startsWith(digits) }
    }

    companion object {
        private val T9: Map<Char, Char> = buildMap {
            listOf(
                '2' to "abc", '3' to "def", '4' to "ghi", '5' to "jkl",
                '6' to "mno", '7' to "pqrs", '8' to "tuv", '9' to "wxyz",
            ).forEach { (d, letters) -> letters.forEach { put(it, d) } }
        }

        private val MARKS = Regex("\\p{Mn}+")

        fun normalize(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
    }
}

/** Lê a agenda inteira (só contatos com telefone), agrupando os números de cada contato. */
object ContactsRepository {

    fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun loadAll(context: Context): List<PhoneContact> {
        if (!hasPermission(context)) return emptyList()
        val proj = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.PHOTO_URI, Phone.NUMBER, Phone.TYPE, Phone.LABEL)
        val names = LinkedHashMap<Long, Pair<String, String?>>()
        val numbers = HashMap<Long, MutableList<PhoneEntry>>()
        runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI, proj, null, null, "${Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(3) ?: continue
                    names.getOrPut(id) { (c.getString(1) ?: number) to c.getString(2) }
                    val label = Phone.getTypeLabel(context.resources, c.getInt(4), c.getString(5)).toString()
                    numbers.getOrPut(id) { mutableListOf() }.add(PhoneEntry(number, label))
                }
            }
        }
        return names.map { (id, meta) ->
            val list = numbers.getValue(id).distinctBy { PhoneNumbers.key(it.number) }
            PhoneContact(id, meta.first, meta.second, list)
        }
    }
}
