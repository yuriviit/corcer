package br.com.corridaboa

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Diálogo modal para lançamento e edição de faturamento (Uber/99), abastecimento, despesas e meta diária.
 */
class DayEditDialog(
    private val ctx: Context,
    private val initialRecord: DailyRecord,
    private val onSaved: (DailyRecord) -> Unit
) {
    private val surfaceCard = Color.parseColor("#17152B")
    private val cardStroke = Color.parseColor("#2D2B4A")
    private val purplePrimary = Color.parseColor("#8B5CF6")
    private val purpleLight = Color.parseColor("#A78BFA")
    private val greenActive = Color.parseColor("#10B981")
    private val redExpense = Color.parseColor("#F43F5E")
    private val textMuted = Color.parseColor("#94A3B8")

    /** Converte `dp` para pixels considerando a densidade da tela. */
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    /** Formata valores numéricos em padrão brasileiro delegando para [DecimalParser.formatBr]. */
    private fun fmt(d: Double) = DecimalParser.formatBr(d)

    /**
     * Exibe o diálogo de edição preenchido com os valores de [initialRecord] e cálculo reativo de lucro líquido.
     */
    fun show() {
        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(surfaceCard)
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), purplePrimary)
            }
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        val dayName = DateUtils.dayOfWeekName(initialRecord.date)
        val dayDisplay = DateUtils.formatDisplayDate(initialRecord.date)
        root.addView(TextView(ctx).apply {
            text = "$dayName • $dayDisplay"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        root.addView(TextView(ctx).apply {
            text = "Lançamento de Faturamento & Custos"
            setTextColor(textMuted)
            textSize = 12f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(16))
        })

        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        val (uberBox, uberEt) = createNumericField("🚗 Ganhos Uber (R$)", initialRecord.uberAmount)
        val (app99Box, app99Et) = createNumericField("🚖 Ganhos 99 (R$)", initialRecord.app99Amount)
        val (litersBox, litersEt) = createNumericField("⛽ Combustível - Litros abastecidos", initialRecord.fuelLiters)
        val (priceBox, priceEt) = createNumericField("💵 Preço por Litro (R$)", initialRecord.fuelPricePerLiter)
        val (fuelTotalBox, fuelTotalEt) = createNumericField("⛽ Total Gasto em Combustível (R$)", initialRecord.fuelTotal)
        val (otherBox, otherEt) = createNumericField("🛠️ Outras Despesas (Alimentação, etc.) (R$)", initialRecord.otherExpenses)
        val (goalBox, goalEt) = createNumericField("🎯 Meta do Dia (R$)", initialRecord.dailyGoal)

        content.addView(uberBox)
        content.addView(app99Box)

        var selectedFuel = initialRecord.fuelType
        val fuelChipScroll = HorizontalScrollView(ctx).apply {
            isFillViewport = true
            setPadding(0, dp(6), 0, dp(6))
        }
        val chipContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val chipViews = ArrayList<TextView>()
        val fuelOptions = listOf(
            FuelType.GASOLINA.label,
            FuelType.ETANOL.label,
            FuelType.GASOLINA_ADITIVADA.label,
            FuelType.GNV.label,
            FuelType.DIESEL.label
        )

        /** Atualiza o visual dos chips selecionáveis de tipo de combustível. */
        fun updateChips() {
            for ((idx, cv) in chipViews.withIndex()) {
                val opt = fuelOptions[idx]
                val isSel = opt == selectedFuel
                cv.background = GradientDrawable().apply {
                    setColor(if (isSel) purplePrimary else Color.parseColor("#0F0D22"))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), if (isSel) purpleLight else cardStroke)
                }
                cv.setTextColor(if (isSel) Color.WHITE else textMuted)
            }
        }

        for (opt in fuelOptions) {
            val tv = TextView(ctx).apply {
                text = opt
                contentDescription = "Tipo de combustível: $opt"
                isClickable = true
                isFocusable = true
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
                setOnClickListener {
                    selectedFuel = opt
                    updateChips()
                }
            }
            chipViews.add(tv)
            chipContainer.addView(tv)
        }
        updateChips()
        fuelChipScroll.addView(chipContainer)

        content.addView(TextView(ctx).apply {
            text = "Tipo de Combustível:"
            setTextColor(purpleLight)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })
        content.addView(fuelChipScroll)
        content.addView(litersBox)
        content.addView(priceBox)
        content.addView(fuelTotalBox)
        content.addView(otherBox)
        content.addView(goalBox)

        val summaryCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0B091B"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), cardStroke)
            }
        }
        val grossTv = TextView(ctx).apply { setTextColor(Color.WHITE); textSize = 13f }
        val expTv = TextView(ctx).apply { setTextColor(redExpense); textSize = 13f }
        val netTv = TextView(ctx).apply { setTextColor(greenActive); textSize = 16f; setTypeface(typeface, Typeface.BOLD) }
        val goalStatusTv = TextView(ctx).apply { setTextColor(textMuted); textSize = 12f }
        summaryCard.addView(grossTv)
        summaryCard.addView(expTv)
        summaryCard.addView(netTv)
        summaryCard.addView(goalStatusTv)
        content.addView(summaryCard)

        var isUpdatingFuelTotal = false
        /** Recalcula faturamento bruto, custo total de combustível, lucro líquido e percentual da meta ao vivo. */
        fun recalc(fromLitersPrice: Boolean = false) {
            if (isUpdatingFuelTotal) return
            val u = DecimalParser.parseOrZero(uberEt.text.toString())
            val n = DecimalParser.parseOrZero(app99Et.text.toString())
            val l = DecimalParser.parseOrZero(litersEt.text.toString())
            val p = DecimalParser.parseOrZero(priceEt.text.toString())
            var ft = DecimalParser.parseOrZero(fuelTotalEt.text.toString())

            if (fromLitersPrice && l > 0 && p > 0) {
                ft = DecimalParser.roundCents(l * p)
                isUpdatingFuelTotal = true
                try {
                    fuelTotalEt.setText(fmt(ft))
                } finally {
                    isUpdatingFuelTotal = false
                }
            }

            val o = DecimalParser.parseOrZero(otherEt.text.toString())
            val g = DecimalParser.parse(goalEt.text.toString()) ?: initialRecord.dailyGoal

            val gross = u + n
            val expenses = ft + o
            val net = gross - expenses
            val pct = if (g > 0) ((gross / g) * 100).toInt() else 0

            grossTv.text = "Faturamento Bruto: R$ ${fmt(gross)} (Uber: R$ ${fmt(u)} | 99: R$ ${fmt(n)})"
            expTv.text = "Despesas Totais: -R$ ${fmt(expenses)} (Combustível: R$ ${fmt(ft)})"
            netTv.text = "💰 Lucro Líquido no Bolso: R$ ${fmt(net)}"
            netTv.setTextColor(if (net >= 0) greenActive else redExpense)
            goalStatusTv.text = "Meta: $pct% atingida (Meta R$ ${fmt(g)})"
        }

        // Listeners reativos dos campos de litros/preço (recalculam total gasto) e demais campos numéricos.
        val twLitersPrice = object : TextWatcher {
            /** Recalcula o total de combustível ao alterar litros ou preço por litro. */
            override fun afterTextChanged(s: Editable?) { recalc(fromLitersPrice = true) }
            /** Callback obrigatório sem ação antes da alteração de texto. */
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            /** Callback obrigatório sem ação durante a alteração de texto. */
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        val twGeneral = object : TextWatcher {
            /** Recalcula o resumo financeiro ao editar ganhos, despesas extras ou meta. */
            override fun afterTextChanged(s: Editable?) { recalc(fromLitersPrice = false) }
            /** Callback obrigatório sem ação antes da alteração de texto. */
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            /** Callback obrigatório sem ação durante a alteração de texto. */
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }

        litersEt.addTextChangedListener(twLitersPrice)
        priceEt.addTextChangedListener(twLitersPrice)
        uberEt.addTextChangedListener(twGeneral)
        app99Et.addTextChangedListener(twGeneral)
        fuelTotalEt.addTextChangedListener(twGeneral)
        otherEt.addTextChangedListener(twGeneral)
        goalEt.addTextChangedListener(twGeneral)
        recalc()

        val scrollView = ScrollView(ctx).apply {
            addView(content)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(420))
        }
        root.addView(scrollView)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        val btnCancel = TextView(ctx).apply {
            text = "Cancelar"
            contentDescription = "Cancelar edição do dia"
            isClickable = true
            isFocusable = true
            setTextColor(textMuted)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F0D22"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), cardStroke)
            }
            setOnClickListener { dialog.dismiss() }
        }
        val btnSave = TextView(ctx).apply {
            text = "💾 Salvar Dia"
            contentDescription = "Salvar lançamentos do dia"
            isClickable = true
            isFocusable = true
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                setColor(purplePrimary)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener {
                val goalVal = DecimalParser.parse(goalEt.text.toString()) ?: initialRecord.dailyGoal
                val updated = initialRecord.copy(
                    uberAmount = DecimalParser.roundCents(DecimalParser.parseOrZero(uberEt.text.toString())),
                    app99Amount = DecimalParser.roundCents(DecimalParser.parseOrZero(app99Et.text.toString())),
                    fuelLiters = DecimalParser.parseOrZero(litersEt.text.toString()),
                    fuelPricePerLiter = DecimalParser.parseOrZero(priceEt.text.toString()),
                    fuelTotal = DecimalParser.roundCents(DecimalParser.parseOrZero(fuelTotalEt.text.toString())),
                    fuelType = selectedFuel,
                    otherExpenses = DecimalParser.roundCents(DecimalParser.parseOrZero(otherEt.text.toString())),
                    dailyGoal = DecimalParser.roundCents(goalVal)
                )
                onSaved(updated)
                dialog.dismiss()
            }
        }
        btnRow.addView(btnCancel)
        btnRow.addView(btnSave)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.show()
    }

    /**
     * Cria um par (container + campo numérico decimal com suporte a vírgula e ponto) para o formulário do diálogo.
     */
    private fun createNumericField(label: String, initVal: Double): Pair<LinearLayout, EditText> {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        box.addView(TextView(ctx).apply {
            text = label
            setTextColor(purpleLight)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        })
        val et = EditText(ctx).apply {
            setText(if (initVal > 0) fmt(initVal) else "")
            hint = label
            setHintTextColor(textMuted)
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789,.")
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F0D22"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), cardStroke)
            }
        }
        box.addView(et)
        return Pair(box, et)
    }
}
