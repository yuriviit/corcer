package br.com.corridaboa

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Estrutura imutável com os dados extraídos de uma oferta de corrida na tela da Uber ou 99.
 */
data class Offer(
    val price: Double,
    val totalKm: Double,
    val totalMin: Int,
    val legs: Int,
    val rating: Double?,
    val category: String?
)

/** Classificação final da rentabilidade da corrida com base em R$/km. */
enum class Verdict { GOOD, MEDIUM, BAD }

/**
 * Resultado calculado da avaliação de uma [Offer], pronto para exibição no cartão flutuante.
 */
data class Evaluation(
    val offer: Offer,
    val perKm: Double,
    val perHour: Double?,
    val verdict: Verdict
)

/**
 * Metas configuradas pelo motorista para decidir a cor do semáforo (verde, amarelo ou vermelho).
 */
data class Thresholds(val good: Double = 1.50, val medium: Double = 1.00)

/**
 * Motor de cálculo financeiro instantâneo de ofertas por quilômetro e por hora.
 */
object RideEvaluator {
    /**
     * Calcula R$/km (arredondado via `BigDecimal.HALF_UP` para evitar erros binários IEEE-754) e ganho estimado/hora.
     *
     * @param offer Oferta extraída da tela.
     * @param t Limiares configurados pelo motorista.
     * @return [Evaluation] com o veredito calculado ou `null` caso preço ou distância sejam inválidos.
     */
    fun evaluate(offer: Offer, t: Thresholds): Evaluation? {
        if (!offer.totalKm.isFinite() || !offer.price.isFinite() || offer.totalKm <= 0.0 || offer.price <= 0.0) {
            return null
        }
        val perKm = BigDecimal.valueOf(offer.price)
            .divide(BigDecimal.valueOf(offer.totalKm), 2, RoundingMode.HALF_UP)
            .toDouble()
        val perHour = if (offer.totalMin > 0) offer.price / (offer.totalMin / 60.0) else null
        val verdict = when {
            perKm >= t.good -> Verdict.GOOD
            perKm >= t.medium -> Verdict.MEDIUM
            else -> Verdict.BAD
        }
        return Evaluation(offer, perKm, perHour, verdict)
    }
}
