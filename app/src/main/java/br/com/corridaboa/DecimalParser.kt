package br.com.corridaboa

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Utilitário centralizado para leitura, arredondamento exato e formatação numérica no padrão brasileiro/internacional.
 */
object DecimalParser {
    private val BR_LOCALE = Locale("pt", "BR")

    /**
     * Converte strings como `"21,37"`, `"1.250,50"`, `"21.37"` ou `"1,250.50"` em `Double` finito, ou `null` se inválido.
     */
    fun parse(raw: String): Double? {
        val clean = raw.replace("\u00A0", "").replace("\u200B", "").trim()
        if (clean.isEmpty()) return null
        val normalized = when {
            clean.contains(',') && clean.contains('.') -> {
                if (clean.lastIndexOf(',') > clean.lastIndexOf('.')) {
                    clean.replace(".", "").replace(',', '.')
                } else {
                    clean.replace(",", "")
                }
            }
            clean.contains(',') -> clean.replace(',', '.')
            else -> clean
        }
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * Converte texto numérico para `Double` ou `0.0` quando o campo estiver vazio ou malformado.
     */
    fun parseOrZero(raw: String): Double = parse(raw) ?: 0.0

    /**
     * Arredonda valores financeiros para duas casas decimais usando `RoundingMode.HALF_UP`.
     */
    fun roundCents(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    /**
     * Formata um número decimal no padrão brasileiro com a quantidade de casas decimais especificada.
     */
    fun formatBr(value: Double, decimals: Int = 2): String =
        String.format(BR_LOCALE, "%.${decimals}f", value)
}
