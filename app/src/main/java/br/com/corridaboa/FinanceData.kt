package br.com.corridaboa

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

/**
 * Categorias de combustível disponíveis para registro de abastecimento diário.
 */
enum class FuelType(val label: String) {
    GASOLINA("Gasolina"),
    ETANOL("Etanol"),
    GASOLINA_ADITIVADA("Gas. Aditivada"),
    GNV("GNV"),
    DIESEL("Diesel")
}

/**
 * Registro financeiro consolidado de um único dia de trabalho do motorista.
 */
data class DailyRecord(
    val date: String, // Formato ISO "YYYY-MM-DD"
    val uberAmount: Double = 0.0,
    val app99Amount: Double = 0.0,
    val fuelLiters: Double = 0.0,
    val fuelPricePerLiter: Double = 0.0,
    val fuelTotal: Double = 0.0,
    val fuelType: String = FuelType.GASOLINA.label,
    val otherExpenses: Double = 0.0,
    val dailyGoal: Double = 200.0,
    val notes: String = ""
) {
    /** Soma dos ganhos brutos na Uber e na 99 no dia. */
    val grossTotal: Double get() = uberAmount + app99Amount

    /** Soma dos custos com combustível e outras despesas do dia. */
    val totalExpenses: Double get() = fuelTotal + otherExpenses

    /** Lucro líquido real do dia após descontar todas as despesas. */
    val netProfit: Double get() = grossTotal - totalExpenses

    /** Percentual inteiro atingido da meta diária configurada. */
    val goalPercent: Int get() = if (dailyGoal > 0) ((grossTotal / dailyGoal) * 100).toInt() else 0

    /** Indica se o faturamento bruto igualou ou superou a meta diária positiva. */
    val isGoalReached: Boolean get() = grossTotal >= dailyGoal && dailyGoal > 0
}

/**
 * Consolidação semanal (segunda a domingo) dos registros diários de ganhos e gastos.
 */
data class WeekSummary(
    val startDate: String, // YYYY-MM-DD (Segunda)
    val endDate: String,   // YYYY-MM-DD (Domingo)
    val days: List<DailyRecord>,
    val weeklyGoal: Double
) {
    /** Total bruto acumulado na semana. */
    val totalGross: Double get() = days.sumOf { it.grossTotal }

    /** Total de despesas (combustível + extras) na semana. */
    val totalExpenses: Double get() = days.sumOf { it.totalExpenses }

    /** Lucro líquido total da semana. */
    val totalNet: Double get() = totalGross - totalExpenses

    /** Soma dos ganhos vindos da Uber na semana. */
    val totalUber: Double get() = days.sumOf { it.uberAmount }

    /** Soma dos ganhos vindos da 99 na semana. */
    val total99: Double get() = days.sumOf { it.app99Amount }

    /** Total gasto com combustível na semana. */
    val totalFuel: Double get() = days.sumOf { it.fuelTotal }

    /** Percentual inteiro atingido da meta semanal. */
    val goalPercent: Int get() = if (weeklyGoal > 0) ((totalGross / weeklyGoal) * 100).toInt() else 0
}

/**
 * Utilitário thread-safe baseado em `java.time` para manipulação de datas ISO, semanas, meses e formatação em português.
 */
object DateUtils {
    private val BR_LOCALE = Locale("pt", "BR")
    private val ISO_FMT = DateTimeFormatter.ISO_LOCAL_DATE
    private val YEAR_MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val MONTH_YEAR_DISPLAY_FMT = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", BR_LOCALE)
    private val DISPLAY_FMT = DateTimeFormatter.ofPattern("d 'de' MMMM", BR_LOCALE)

    /** Retorna a data atual no formato ISO `"YYYY-MM-DD"`. */
    fun todayIso(): String = LocalDate.now().format(ISO_FMT)

    /** Retorna o ano e mês informados no formato `"YYYY-MM"` para consulta SQLite. */
    @JvmOverloads
    fun currentYearMonthIso(referenceDate: LocalDate = LocalDate.now()): String =
        YearMonth.from(referenceDate).format(YEAR_MONTH_FMT)

    /** Formata um [YearMonth] para exibição legível em português com inicial maiúscula (ex.: `"Dezembro de 2026"`). */
    @JvmOverloads
    fun formatMonthYear(yearMonth: YearMonth = YearMonth.now()): String =
        yearMonth.format(MONTH_YEAR_DISPLAY_FMT)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(BR_LOCALE) else it.toString() }

    /** Retorna a quantidade exata de dias do mês considerando anos bissextos. */
    @JvmOverloads
    fun daysInMonth(yearMonth: YearMonth = YearMonth.now()): Int = yearMonth.lengthOfMonth()

    /** Formata uma data ISO `"YYYY-MM-DD"` para exibição amigável como `"8 de dezembro"`. */
    fun formatDisplayDate(iso: String): String = try {
        LocalDate.parse(iso, ISO_FMT).format(DISPLAY_FMT)
    } catch (_: Exception) {
        iso
    }

    /** Retorna o nome completo do dia da semana em português com inicial maiúscula a partir de uma data ISO. */
    fun dayOfWeekName(iso: String): String = try {
        LocalDate.parse(iso, ISO_FMT)
            .dayOfWeek
            .getDisplayName(TextStyle.FULL, BR_LOCALE)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(BR_LOCALE) else it.toString() }
    } catch (_: Exception) {
        ""
    }

    /** Retorna a lista de 7 datas ISO (Segunda a Domingo) para a semana do offset especificado (`0` = semana atual). */
    @JvmOverloads
    fun getWeekDates(weekOffset: Int = 0, referenceDate: LocalDate = LocalDate.now()): List<String> {
        val monday = referenceDate
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .plusWeeks(weekOffset.toLong())
        return (0L until 7L).map { monday.plusDays(it).format(ISO_FMT) }
    }

    /** Converte uma data ISO `"YYYY-MM-DD"` em [Date] ou retorna `null` se inválida. */
    fun parseIso(iso: String): Date? = try {
        Date.from(LocalDate.parse(iso, ISO_FMT).atStartOfDay(ZoneId.systemDefault()).toInstant())
    } catch (_: Exception) {
        null
    }

    /** Converte um objeto [Date] legado para o formato ISO `"YYYY-MM-DD"`. */
    fun toIso(date: Date): String =
        date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().format(ISO_FMT)
}
