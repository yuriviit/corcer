package br.com.corridaboa

import android.content.Context

/**
 * Persiste metas de ganho, posição do cartão flutuante, estado do copiloto e métricas de diagnóstico em SharedPreferences.
 */
class Settings(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("corrida_boa", Context.MODE_PRIVATE)

    /** Meta mínima de ganho em R$/km para classificar a corrida como BOA (verde). */
    var goodMin: Double
        get() = p.getString("good", null)?.toDoubleOrNull() ?: 1.50
        set(v) = p.edit().putString("good", v.toString()).apply()

    /** Meta mínima de ganho em R$/km para classificar a corrida como MÉDIA (amarela); abaixo disto é RUIM. */
    var mediumMin: Double
        get() = p.getString("medium", null)?.toDoubleOrNull() ?: 1.00
        set(v) = p.edit().putString("medium", v.toString()).apply()

    /** Distância vertical em `dp` entre o topo da tela e o cartão flutuante. */
    var topOffsetDp: Int
        get() = p.getInt("top", 120)
        set(v) = p.edit().putInt("top", v).apply()

    /** Chave mestra que define se a leitura de ofertas e exibição do cartão estão ativas. */
    var appEnabled: Boolean
        get() = p.getBoolean("app_enabled", true)
        set(v) = p.edit().putBoolean("app_enabled", v).apply()

    /** Habilita ou desabilita a gravação de leituras OCR no arquivo privado `debug.txt`. Padrão seguro: `false`. */
    var debug: Boolean
        get() = p.getBoolean("debug", false)
        set(v) = p.edit().putBoolean("debug", v).apply()

    /** Resumo textual da última leitura do serviço OCR para exibição no cartão de diagnóstico. */
    var stats: String
        get() = p.getString("stats", null) ?: "Aguardando início da captura OCR."
        set(v) = p.edit().putString("stats", v).apply()

    /** Amostra resumida do último texto montado pelo OCR na tela (sem dados sensíveis persistidos em excesso). */
    var lastOcrPreview: String
        get() = p.getString("last_ocr_preview", null) ?: "(nenhuma leitura ainda)"
        set(v) = p.edit().putString("last_ocr_preview", v).apply()

    /** Versão dos Termos de Uso e Política de Privacidade aceita pelo usuário (`0` = ainda não aceita). */
    var termsAcceptedVersion: Int
        get() = p.getInt("terms_accepted_version", 0)
        set(v) = p.edit().putInt("terms_accepted_version", v).apply()

    /**
     * Apaga de forma síncrona todas as preferências locais salvas em `SharedPreferences`.
     */
    fun clearAll() {
        p.edit().clear().commit()
    }

    /**
     * Agrupa as metas atuais em um objeto imutável [Thresholds] para avaliação de ofertas.
     */
    fun thresholds() = Thresholds(goodMin, mediumMin)
}
