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
 * Tela de gestão financeira semanal (aba Finanças) exibindo resumo consolidado e cartões clicáveis para cada dia.
 */
class FinanceView(
    private val ctx: Context,
    private val dbHelper: FinanceDbHelper,
    private val onDataChanged: () -> Unit,
    private val onImportCsvClick: (() -> Unit)? = null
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

    private var currentWeekOffset = 0
    private lateinit var container: LinearLayout

    /** Converte `dp` em pixels considerando a densidade da tela atual. */
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    /** Formata valores monetários no padrão brasileiro delegando para [DecimalParser.formatBr]. */
    private fun fmt(d: Double) = DecimalParser.formatBr(d)

    /**
     * Cria e preenche a hierarquia rolável inicial da aba Finanças.
     */
    fun createView(): View {
        val root = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            isFillViewport = true
        }

        container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(80)) // Espaço extra para a barra inferior
        }

        render()
        root.addView(container)
        return root
    }

    /**
     * Recarrega os registros do banco SQLite e redesenha os cartões da semana atual selecionada.
     */
    fun refresh() {
        if (::container.isInitialized) render()
    }

    /**
     * Consulta os 7 dias da semana selecionada e reconstrói cabeçalho, botão CSV e lista de dias.
     */
    private fun render() {
        container.removeAllViews()

        val weekDates = DateUtils.getWeekDates(currentWeekOffset)
        val records = dbHelper.getRecordsForDates(weekDates)
        val weeklyGoal = records.sumOf { it.dailyGoal }
        val weekSummary = WeekSummary(
            startDate = weekDates.first(),
            endDate = weekDates.last(),
            days = records,
            weeklyGoal = if (weeklyGoal > 0) weeklyGoal else 1400.0
        )

        val headerCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(surfaceCard)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), cardStroke)
            }
        }

        val navRow = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }

        val btnPrev = TextView(ctx).apply {
            text = "⟨"
            contentDescription = "Semana anterior"
            isClickable = true
            isFocusable = true
            setTextColor(purpleLight)
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(16), dp(4))
            setOnClickListener {
                currentWeekOffset--
                render()
            }
        }

        val centerInfo = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val weekTitle = TextView(ctx).apply {
            text = when (currentWeekOffset) {
                0 -> "Essa semana"
                -1 -> "Semana passada"
                else -> "Semana (${if (currentWeekOffset > 0) "+" else ""}$currentWeekOffset)"
            }
            setTextColor(textMuted)
            textSize = 13f
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val totalRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val totalVal = TextView(ctx).apply {
            text = "R$ ${fmt(weekSummary.totalGross)}"
            setTextColor(Color.WHITE)
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
        }
        val pctBadge = TextView(ctx).apply {
            text = "  ${weekSummary.goalPercent}%"
            setTextColor(if (weekSummary.goalPercent >= 100) greenActive else purpleLight)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        }
        totalRow.addView(totalVal)
        totalRow.addView(pctBadge)

        val dateInterval = TextView(ctx).apply {
            text = "${DateUtils.formatDisplayDate(weekDates.first())} - ${DateUtils.formatDisplayDate(weekDates.last())}"
            setTextColor(textMuted)
            textSize = 11f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
        }

        centerInfo.addView(weekTitle)
        centerInfo.addView(totalRow)
        centerInfo.addView(dateInterval)

        val btnNext = TextView(ctx).apply {
            text = "⟩"
            contentDescription = "Próxima semana"
            isClickable = true
            isFocusable = true
            setTextColor(purpleLight)
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(16), dp(4), dp(10), dp(4))
            setOnClickListener {
                currentWeekOffset++
                render()
            }
        }

        navRow.addView(btnPrev)
        navRow.addView(centerInfo)
        navRow.addView(btnNext)
        headerCard.addView(navRow)

        val subStatsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        subStatsRow.addView(TextView(ctx).apply {
            text = "🚗 Uber: R$ ${fmt(weekSummary.totalUber)}  •  🚖 99: R$ ${fmt(weekSummary.total99)}"
            setTextColor(textMuted)
            textSize = 11f
        })
        headerCard.addView(subStatsRow)

        val netStatsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        }
        netStatsRow.addView(TextView(ctx).apply {
            text = "⛽ Gastos: -R$ ${fmt(weekSummary.totalExpenses)}  |  💰 Lucro Líquido: R$ ${fmt(weekSummary.totalNet)}"
            setTextColor(if (weekSummary.totalNet >= 0) greenActive else redExpense)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        })
        headerCard.addView(netStatsRow)

        container.addView(headerCard)

        val tipPill = TextView(ctx).apply {
            text = "💡 Clique em um dia abaixo para lançar ganhos e combustível."
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1B4B"))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(12), 0, dp(12))
            }
        }
        container.addView(tipPill)

        if (onImportCsvClick != null) {
            val importBtn = TextView(ctx).apply {
                text = "📥 Importar Resumo Uber (.csv)"
                contentDescription = "Importar resumo de ganhos da Uber em formato CSV"
                isClickable = true
                isFocusable = true
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1B1736"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), purplePrimary)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
                setOnClickListener { onImportCsvClick.invoke() }
            }
            container.addView(importBtn)
        }

        val todayIso = DateUtils.todayIso()
        for (record in records) {
            val isToday = record.date == todayIso
            container.addView(createDayCard(record, isToday))
        }
    }

    /**
     * Constrói o cartão individual de um dia da semana com barra de progresso e clique para editar via [DayEditDialog].
     */
    private fun createDayCard(record: DailyRecord, isToday: Boolean): View {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
            background = GradientDrawable().apply {
                setColor(if (isToday) Color.parseColor("#1C1938") else surfaceCard)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), if (isToday) purplePrimary else cardStroke)
            }
            contentDescription = "Editar lançamentos de ${DateUtils.dayOfWeekName(record.date)}, ${DateUtils.formatDisplayDate(record.date)}"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                DayEditDialog(ctx, record) { updated ->
                    dbHelper.upsertRecord(updated)
                    render()
                    onDataChanged()
                }.show()
            }
        }

        val topRow = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }

        val dayCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val dayNameRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dayNameRow.addView(TextView(ctx).apply {
            text = DateUtils.dayOfWeekName(record.date)
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
        })

        if (isToday) {
            dayNameRow.addView(TextView(ctx).apply {
                text = " Hoje "
                setTextColor(Color.WHITE)
                textSize = 10f
                setTypeface(typeface, Typeface.BOLD)
                background = GradientDrawable().apply {
                    setColor(purplePrimary)
                    cornerRadius = dp(6).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(dp(8), 0, 0, 0)
                }
            })
        }
        dayCol.addView(dayNameRow)
        dayCol.addView(TextView(ctx).apply {
            text = DateUtils.formatDisplayDate(record.date)
            setTextColor(textMuted)
            textSize = 11f
        })
        topRow.addView(dayCol)

        val valCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        valCol.addView(TextView(ctx).apply {
            text = if (record.grossTotal > 0) "R$ ${fmt(record.grossTotal)}" else "R$ 0,00"
            setTextColor(if (record.grossTotal > 0) Color.WHITE else textMuted)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
        })
        valCol.addView(TextView(ctx).apply {
            text = "${record.goalPercent}% da meta"
            setTextColor(if (record.isGoalReached) greenActive else textMuted)
            textSize = 11f
        })
        topRow.addView(valCol)
        card.addView(topRow)

        val progressContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply {
                setMargins(0, dp(10), 0, dp(8))
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F0D22"))
                cornerRadius = dp(3).toFloat()
            }
        }

        val pctCapped = (record.goalPercent.coerceIn(0, 100) / 100f)
        val progressBar = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable().apply {
                setColor(if (record.isGoalReached) greenActive else yellowWarning)
                cornerRadius = dp(3).toFloat()
            }
        }
        progressContainer.addView(progressBar)
        progressContainer.post {
            val w = (progressContainer.width * pctCapped).toInt()
            progressBar.layoutParams = FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        card.addView(progressContainer)

        if (record.grossTotal > 0 || record.totalExpenses > 0) {
            val detailsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, 0)
            }
            detailsRow.addView(TextView(ctx).apply {
                text = "Uber: R$ ${fmt(record.uberAmount)}  •  99: R$ ${fmt(record.app99Amount)}  •  Combustível: -R$ ${fmt(record.fuelTotal)}  •  Líquido: R$ ${fmt(record.netProfit)}"
                setTextColor(Color.parseColor("#A5B4FC"))
                textSize = 10f
            })
            card.addView(detailsRow)
        }

        return card
    }
}
