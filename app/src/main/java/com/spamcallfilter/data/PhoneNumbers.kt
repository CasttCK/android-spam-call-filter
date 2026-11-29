package com.spamcallfilter.data

/**
 * Normalização de números brasileiros/internacionais.
 * Ex.: "+55 (11) 98765-4321", "011987654321" e "11987654321" devem casar entre si.
 */
object PhoneNumbers {

    /** Mantém apenas dígitos. */
    fun digits(raw: String?): String = raw?.filter { it.isDigit() }.orEmpty()

    /** Chave de comparação: últimos 11 dígitos (DDD + celular com 9), ou o número inteiro se for menor. */
    fun key(raw: String?): String {
        val d = digits(raw)
        return if (d.length > 11) d.takeLast(11) else d
    }

    /** Dois números são "o mesmo" se os últimos dígitos significativos (mín. 8) coincidirem. */
    fun same(a: String?, b: String?): Boolean {
        val ka = key(a)
        val kb = key(b)
        if (ka.isEmpty() || kb.isEmpty()) return false
        if (ka == kb) return true
        val n = minOf(ka.length, kb.length)
        if (n < 8) return false
        return ka.takeLast(n) == kb.takeLast(n)
    }

    /**
     * DDD de um número brasileiro, ou null se não der para identificar.
     * Aceita "+55 11 9...", "0 15 11 9..." (código de operadora), "011 ...", "11 ...".
     * Celular = 9 dígitos começando com 9; fixo = 8 dígitos.
     */
    fun ddd(raw: String?): String? {
        val d = digits(raw)
        if (d.length < 10) return null
        val local = if (d.length >= 11 && d[d.length - 9] == '9') d.takeLast(11) else d.takeLast(10)
        val ddd = local.take(2)
        return ddd.takeIf { it[0] != '0' && it[1] != '0' }
    }

    /** Formatação amigável para exibição. */
    fun pretty(raw: String?): String {
        if (raw.isNullOrBlank()) return "Número oculto"
        var d = digits(raw)
        if (d.length in 12..13 && d.startsWith("55")) d = d.drop(2)
        return when (d.length) {
            11 -> "(${d.take(2)}) ${d.substring(2, 7)}-${d.takeLast(4)}"
            10 -> "(${d.take(2)}) ${d.substring(2, 6)}-${d.takeLast(4)}"
            9 -> "${d.take(5)}-${d.takeLast(4)}"
            8 -> "${d.take(4)}-${d.takeLast(4)}"
            else -> raw
        }
    }
}
