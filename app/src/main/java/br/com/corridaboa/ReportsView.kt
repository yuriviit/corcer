package br.com.corridaboa

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Tela de relatórios consolidados (semanal e mensal) com progresso de metas, lucro líquido e médias diárias.
 */
class ReportsView(
    private val ctx: Context,
    private val dbHelper: FinanceDbHelper
) {
    private val bgDark = Color.parseColor("#0F0D22")
    private val surfaceCard = Color.parseColor("#17152B")
    private val cardStroke = Color.parseColor("#2D2B4A")
    private val purplePrimary = Color.parseColor("#8B5CF6")
    private val purpleLight = Color.parseColor("#A78BFA")
    private val greenActive = Color.parseColor("#10B981")
    private val yellowWarning = Color.parseColor("#FBBF24")
    private val redExpense = Color.parseColor("#F43F5E")
    private val textMuted = Color.parseColor("#94A3B8")

    private var isMonthly = true
    private lateinit var container: LinearLayout

    /** Converte `dp` para pixels conforme a densidade de tela atual. */
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    /** Formata valores financeiros no padrão brasileiro delegando para [DecimalParser.formatBr]. */
    private fun fmt(d: Double) = DecimalParser.formatBr(d)

    /**
     * Cria o container rolável da aba Relatórios e renderiza os indicadores iniciais.
     */
    fun createView(): View {
        val root = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            isFillViewport = true
        }

        container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(80))
        }

        render()
        root.addView(container)
        return root
    }

    /**
     * Atualiza os cartões de relatório após novos lançamentos ou importações CSV.
     */
    fun refresh() {
        if (::container.isInitialized) render()
    }

    /**
     * Recarrega dados do período selecionado (Semanal ou Mensal) e reconstrói métricas e barra de meta.
     */
    private fun render() {
        container.removeAllViews()

        container.addView(TextView(ctx).apply {
            text = "Relatórios Financeiros"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(12))
        })

        val tabRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(16))
        }

        val tabWeek = TextView(ctx).apply {
            text = "Semanal"
            contentDescription = "Relatório semanal"
            isClickable = true
            isFocusable = true
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
            background = GradientDrawable().apply {
                setColor(if (!isMonthly) purplePrimary else surfaceCard)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (!isMonthly) purpleLight else cardStroke)
            }
            setTextColor(if (!isMonthly) Color.WHITE else textMuted)
            setOnClickListener {
                isMonthly = false
                render()
            }
        }

        val tabMonth = TextView(ctx).apply {
            text = "Mensal"
            contentDescription = "Relatório mensal"
            isClickable = true
            isFocusable = true
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                setColor(if (isMonthly) purplePrimary else surfaceCard)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (isMonthly) purpleLight else cardStroke)
            }
            setTextColor(if (isMonthly) Color.WHITE else textMuted)
            setOnClickListener {
                isMonthly = true
                render()
            }
        }

        tabRow.addView(tabWeek)
        tabRow.addView(tabMonth)
        container.addView(tabRow)

        val records = if (isMonthly) {
            dbHelper.getMonthSummary(DateUtils.currentYearMonthIso())
        } else {
            dbHelper.getRecordsForDates(DateUtils.getWeekDates(0))
        }

        val totalGross = records.sumOf { it.grossTotal }
        val totalExpenses = records.sumOf { it.totalExpenses }
        val totalNet = totalGross - totalExpenses
        val totalUber = records.sumOf { it.uberAmount }
        val total99 = records.sumOf { it.app99Amount }
        val totalFuel = records.sumOf { it.fuelTotal }

        // Para meta mensal, soma metas dos dias gravados mais os dias ainda sem registro usando meta padrão de R$ 200/dia.
        val totalGoal = if (isMonthly) {
            val daysInMonth = DateUtils.daysInMonth()
            val missingDays = (daysInMonth - records.size).coerceAtLeast(0)
            val computed = records.sumOf { it.dailyGoal } + missingDays * 200.0
            if (computed > 0) computed else daysInMonth * 200.0
        } else {
            records.sumOf { it.dailyGoal }.let { if (it > 0) it else 1400.0 }
        }
        val goalPct = if (totalGoal > 0) ((totalGross / totalGoal) * 100).toInt() else 0
        val diffGoal = totalGoal - totalGross

        val mainCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(surfaceCard)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), cardStroke)
            }
        }

        val periodLabel = if (isMonthly) DateUtils.formatMonthYear() else "Essa semana"

        mainCard.addView(TextView(ctx).apply {
            text = if (isMonthly) "Esse mês ($periodLabel)" else periodLabel
            setTextColor(textMuted)
            textSize = 13f
            gravity = Gravity.CENTER_HORIZONTAL
        })

        mainCard.addView(TextView(ctx).apply {
            text = "R$ ${fmt(totalGross)}"
            setTextColor(Color.WHITE)
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, dp(12))
        })

        val goalCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#131126"))
                cornerRadius = dp(14).toFloat()
            }
        }
        val goalPctBox = TextView(ctx).apply {
            text = "$goalPct%"
            setTextColor(if (goalPct >= 100) greenActive else yellowWarning)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, dp(14), 0)
        }
        val goalDescBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        goalDescBox.addView(TextView(ctx).apply {
            text = "Sua meta: R$ ${fmt(totalGoal)}"
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        })
        goalDescBox.addView(TextView(ctx).apply {
            text = if (diffGoal > 0) "Faltam R$ ${fmt(diffGoal)} para atingir a meta" else "🎉 Parabéns! Meta superada em R$ ${fmt(-diffGoal)}"
            setTextColor(if (diffGoal > 0) textMuted else greenActive)
            textSize = 11f
        })
        goalCard.addView(goalPctBox)
        goalCard.addView(goalDescBox)
        mainCard.addView(goalCard)

        val progressContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).apply {
                setMargins(0, dp(12), 0, dp(6))
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F0D22"))
                cornerRadius = dp(4).toFloat()
            }
        }
        val progressBar = View(ctx).apply {
            background = GradientDrawable().apply {
                setColor(if (goalPct >= 100) greenActive else purplePrimary)
                cornerRadius = dp(4).toFloat()
            }
        }
        progressContainer.addView(progressBar)
        progressContainer.post {
            val pctCapped = (goalPct.coerceIn(0, 100) / 100f)
            val w = (progressContainer.width * pctCapped).toInt()
            progressBar.layoutParams = FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        mainCard.addView(progressContainer)
        container.addView(mainCard)

        container.addView(createStatCard("💰 Lucro Líquido Real", "R$ ${fmt(totalNet)}", if (totalNet >= 0) greenActive else redExpense, "Total bruto menos custos de combustível e despesas"))
        container.addView(createStatCard("🚗 Ganhos Uber", "R$ ${fmt(totalUber)}", Color.WHITE, "Faturamento direto na Uber"))
        container.addView(createStatCard("🚖 Ganhos 99", "R$ ${fmt(total99)}", Color.WHITE, "Faturamento direto na 99"))
        container.addView(createStatCard("⛽ Despesas com Combustível", "-R$ ${fmt(totalFuel)}", redExpense, "Gasto total abastecido no período"))

        val daysWorked = records.count { it.grossTotal > 0 }
        if (daysWorked > 0) {
            val avgPerDay = totalGross / daysWorked
            val avgNetPerDay = totalNet / daysWorked
            container.addView(createStatCard("📊 Média por Dia Trabalhado ($daysWorked dias)", "R$ ${fmt(avgPerDay)}/dia", purpleLight, "Lucro líquido médio: R$ ${fmt(avgNetPerDay)}/dia"))
        }
    }

    /**
     * Constrói um cartão estilizado individual de estatística financeira com título, valor destacado e subtítulo.
     */
    private fun createStatCard(title: String, value: String, colorVal: Int, subtitle: String): View {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(10), 0, 0)
            }
            background = GradientDrawable().apply {
                setColor(surfaceCard)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), cardStroke)
            }
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
            }
            row.addView(TextView(ctx).apply {
                text = title
                setTextColor(textMuted)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(ctx).apply {
                text = value
                setTextColor(colorVal)
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(row)
            if (subtitle.isNotEmpty()) {
                addView(TextView(ctx).apply {
                    text = subtitle
                    setTextColor(textMuted)
                    textSize = 11f
                    setPadding(0, dp(2), 0, 0)
                })
            }
        }
    }
}
