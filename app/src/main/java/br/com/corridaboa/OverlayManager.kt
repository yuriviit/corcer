package br.com.corridaboa

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Gerencia a criação e exibição do cartão flutuante do Corcer sobre os aplicativos de corrida.
 *
 * Usa `TYPE_APPLICATION_OVERLAY` (permissão "Sobrepor a outros apps") sem depender de `AccessibilityService`.
 */
class OverlayManager(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private var lastTopOffsetDp: Int = 120

    /** Último erro ocorrido ao tentar adicionar a janela flutuante, útil para diagnóstico. */
    var lastError: String? = null
        private set

    /** Indica se o cartão flutuante está atualmente anexado ao [WindowManager]. */
    val isShowing: Boolean get() = view != null

    /**
     * Exibe ou substitui o cartão flutuante no topo da tela usando `TYPE_APPLICATION_OVERLAY`.
     *
     * @param ev Resultado da avaliação da corrida ([Evaluation]) com lucro por km, por hora e veredito.
     * @param topOffsetDp Deslocamento vertical em `dp` a partir do topo da tela.
     * @return `true` se o cartão foi exibido com sucesso; `false` se faltou permissão ou ocorreu exceção.
     */
    fun show(ev: Evaluation, topOffsetDp: Int): Boolean {
        hide()
        if (!AndroidSettings.canDrawOverlays(ctx)) {
            lastError = "Permissão de sobreposição (Sobrepor a outros apps) não concedida"
            view = null
            return false
        }
        lastTopOffsetDp = topOffsetDp
        val candidate = build(ev)
        return try {
            wm.addView(candidate, buildParams(topOffsetDp))
            view = candidate
            lastError = null
            true
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            android.util.Log.e("OverlayManager", "Erro ao exibir overlay: ${e.message}", e)
            view = null
            false
        }
    }

    /**
     * Retorna os limites atuais do cartão na tela física em pixels `[left, top, right, bottom]`.
     *
     * Usado pelo serviço OCR para mascarar a área do próprio cartão antes de reconhecer textos,
     * evitando que o Corcer leia os próprios valores exibidos.
     *
     * @return Array de 4 inteiros `[left, top, right, bottom]` em coordenadas de tela ou `null` se oculto.
     */
    fun getScreenBounds(): IntArray? {
        val current = view ?: return null
        if (current.width > 0 && current.height > 0) {
            val loc = IntArray(2)
            current.getLocationOnScreen(loc)
            if (loc[0] >= 0 && loc[1] >= 0) {
                return intArrayOf(loc[0], loc[1], loc[0] + current.width, loc[1] + current.height)
            }
        }
        // Estimativa segura caso a view ainda esteja no primeiro frame antes de concluir o layout.
        val screenWidth = ctx.resources.displayMetrics.widthPixels.coerceAtLeast(dp(300))
        val topPx = dp(lastTopOffsetDp)
        return intArrayOf(0, topPx, screenWidth, topPx + dp(170))
    }

    /**
     * Cria uma instância visual do cartão para pré-visualização segura dentro de diálogos do aplicativo.
     *
     * @param ev Avaliação simulada da corrida.
     * @return [View] pronta para ser incorporada em um container local.
     */
    fun buildPreviewCard(ev: Evaluation): View = build(ev)

    /**
     * Monta os parâmetros de janela do [WindowManager] para overlay não-focável e pass-through ao toque.
     */
    private fun buildParams(topOffsetDp: Int): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = dp(topOffsetDp)
        }
    }

    /**
     * Remove o cartão flutuante da tela caso esteja visível, ignorando erros caso já tenha sido desanexado.
     */
    fun hide() {
        view?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        view = null
    }

    /**
     * Mapeia o [Verdict] para a cor semântica correspondente (verde esmeralda, âmbar ou vermelho carmim).
     */
    private fun color(v: Verdict) = when (v) {
        Verdict.GOOD -> Color.parseColor("#10B981")
        Verdict.MEDIUM -> Color.parseColor("#FBBF24")
        Verdict.BAD -> Color.parseColor("#F43F5E")
    }

    /**
     * Converte o [Verdict] para o rótulo exibido no selo superior do cartão.
     */
    private fun label(v: Verdict) = when (v) {
        Verdict.GOOD -> "BOA"
        Verdict.MEDIUM -> "MÉDIA"
        Verdict.BAD -> "RUIM"
    }

    /**
     * Formata valores numéricos no padrão brasileiro delegando para [DecimalParser.formatBr].
     */
    private fun fmt(d: Double, decimals: Int) = DecimalParser.formatBr(d, decimals)

    /**
     * Constrói a hierarquia de views do cartão flutuante no estilo Dark Roxo Neumórfico.
     */
    private fun build(ev: Evaluation): View {
        val c = color(ev.verdict)
        val o = ev.offer

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#17152B"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(2), Color.parseColor("#37306B"))
            }
        }

        val header = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }

        header.addView(TextView(ctx).apply {
            text = "● ${label(ev.verdict)}"
            setTextColor(c)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 13f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#232042"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), c)
            }
        })

        header.addView(TextView(ctx).apply {
            text = "  ${o.category ?: "Corrida"}  ·  ${o.totalMin} min  ·  ${fmt(o.totalKm, 1)} km"
            setTextColor(Color.parseColor("#E0E7FF"))
            setTypeface(typeface, Typeface.BOLD)
            textSize = 14f
        })
        card.addView(header)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row.addView(metricBox("R$/KM", fmt(ev.perKm, 2), c, true))
        row.addView(metricBox("R$/HORA", ev.perHour?.let { fmt(it, 0) } ?: "--", Color.parseColor("#A78BFA"), false))
        row.addView(metricBox("NOTA", o.rating?.let { fmt(it, 2) } ?: "--", Color.parseColor("#FDE68A"), false))
        row.addView(metricBox("VALOR", "R$ " + fmt(o.price, 2), Color.WHITE, false))
        card.addView(row)

        return FrameLayout(ctx).apply {
            contentDescription = "Corrida ${label(ev.verdict)}, ${o.category ?: "Corrida"}, " +
                "R$ ${fmt(ev.perKm, 2)} por km, valor total R$ ${fmt(o.price, 2)}"
            setPadding(dp(12), 0, dp(12), 0)
            addView(card)
        }
    }

    /**
     * Cria um bloco métrico individual (título pequeno em cinza + valor grande destacado).
     */
    private fun metricBox(title: String, value: String, valueColor: Int, highlight: Boolean): View =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = GradientDrawable().apply {
                setColor(if (highlight) Color.parseColor("#262248") else Color.parseColor("#1E1B38"))
                cornerRadius = dp(12).toFloat()
                if (highlight) setStroke(dp(1), Color.parseColor("#8B5CF6"))
            }

            addView(TextView(ctx).apply {
                text = title
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 11f
                gravity = Gravity.CENTER
            })
            addView(TextView(ctx).apply {
                text = value
                setTextColor(valueColor)
                setTypeface(typeface, Typeface.BOLD)
                textSize = 21f
                gravity = Gravity.CENTER
            })
        }

    /** Converte unidade lógica `dp` para pixels reais da tela atual. */
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
}
