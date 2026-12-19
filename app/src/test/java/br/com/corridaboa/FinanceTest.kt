package br.com.corridaboa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class FinanceTest {

    @Test
    fun testDailyRecordCalculations() {
        val record = DailyRecord(
            date = "2026-11-12",
            uberAmount = 150.00,
            app99Amount = 120.00,
            fuelLiters = 10.0,
            fuelPricePerLiter = 5.50,
            fuelTotal = 55.00,
            otherExpenses = 15.00,
            dailyGoal = 200.00
        )

        assertEquals(270.00, record.grossTotal, 0.001)
        assertEquals(70.00, record.totalExpenses, 0.001)
        assertEquals(200.00, record.netProfit, 0.001)
        assertEquals(135, record.goalPercent)
        assertTrue(record.isGoalReached)
    }

    @Test
    fun testDailyRecordGoalNotReached() {
        val record = DailyRecord(
            date = "2026-11-12",
            uberAmount = 80.00,
            app99Amount = 20.00,
            dailyGoal = 200.00
        )

        assertEquals(100.00, record.grossTotal, 0.001)
        assertEquals(50, record.goalPercent)
        assertFalse(record.isGoalReached)
    }

    @Test
    fun testWeekSummaryAggregates() {
        val day1 = DailyRecord(date = "2026-11-09", uberAmount = 100.0, app99Amount = 50.0, fuelTotal = 40.0)
        val day2 = DailyRecord(date = "2026-11-10", uberAmount = 200.0, app99Amount = 80.0, fuelTotal = 60.0)
        val day3 = DailyRecord(date = "2026-11-11", uberAmount = 150.0, app99Amount = 50.0, fuelTotal = 0.0)

        val week = WeekSummary(
            startDate = "2026-11-09",
            endDate = "2026-11-15",
            days = listOf(day1, day2, day3),
            weeklyGoal = 1000.00
        )

        assertEquals(630.00, week.totalGross, 0.001)
        assertEquals(450.00, week.totalUber, 0.001)
        assertEquals(180.00, week.total99, 0.001)
        assertEquals(100.00, week.totalFuel, 0.001)
        assertEquals(530.00, week.totalNet, 0.001)
        assertEquals(63, week.goalPercent)
    }

    @Test
    fun testDecimalParserAndFormatting() {
        assertEquals(21.37, DecimalParser.parse("21,37")!!, 0.001)
        assertEquals(21.37, DecimalParser.parse("21.37")!!, 0.001)
        assertEquals(1250.50, DecimalParser.parse("1.250,50")!!, 0.001)
        assertEquals(1250.50, DecimalParser.parse("1,250.50")!!, 0.001)
        assertEquals(1250.50, DecimalParser.parse("1250.50")!!, 0.001)
        assertNull(DecimalParser.parse(""))
        assertNull(DecimalParser.parse("abc"))
        assertNull(DecimalParser.parse("NaN"))
        assertNull(DecimalParser.parse("Infinity"))

        assertEquals(0.0, DecimalParser.parseOrZero(""), 0.001)
        assertEquals(0.0, DecimalParser.parseOrZero("abc"), 0.001)
        assertEquals(1.01, DecimalParser.roundCents(1.005), 0.001)
        assertEquals(1.50, DecimalParser.roundCents(1.495), 0.001)
        assertEquals("21,37", DecimalParser.formatBr(21.37))
    }

    @Test
    fun testDateUtilsWeekBoundariesAndLeapYear() {
        // Domingo 2026-12-06 deve permanecer na semana Segunda 2026-11-30 .. Domingo 2026-12-06
        val sundayWeek = DateUtils.getWeekDates(0, LocalDate.of(2026, 12, 6))
        assertEquals(7, sundayWeek.size)
        assertEquals("2026-11-30", sundayWeek.first())
        assertEquals("2026-12-06", sundayWeek.last())

        // Segunda e Sábado da mesma semana
        val mondayWeek = DateUtils.getWeekDates(0, LocalDate.of(2026, 11, 30))
        val saturdayWeek = DateUtils.getWeekDates(0, LocalDate.of(2026, 12, 5))
        assertEquals(sundayWeek, mondayWeek)
        assertEquals(sundayWeek, saturdayWeek)

        // Offsets de semana a partir de domingo
        assertEquals("2026-11-23", DateUtils.getWeekDates(-1, LocalDate.of(2026, 12, 6)).first())
        assertEquals("2026-12-07", DateUtils.getWeekDates(1, LocalDate.of(2026, 12, 6)).first())

        // Virada de ano (quinta 2026-01-01 -> segunda 2025-12-29 .. domingo 2026-01-04)
        val yearBoundary = DateUtils.getWeekDates(0, LocalDate.of(2026, 1, 1))
        assertEquals("2025-12-29", yearBoundary.first())
        assertEquals("2026-01-04", yearBoundary.last())

        // Ano bissexto (2024-02-29)
        val leapWeek = DateUtils.getWeekDates(0, LocalDate.of(2024, 2, 29))
        assertEquals("2024-02-26", leapWeek.first())
        assertEquals("2024-03-03", leapWeek.last())

        val formatted = DateUtils.formatDisplayDate("2026-11-12")
        assertTrue(formatted.contains("12"))
        assertTrue(formatted.contains("novembro"))
    }

    @Test
    fun testDateUtilsThreadSafety() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (1..40).map { idx ->
                Callable {
                    val date = LocalDate.of(2026, 11, (idx % 28) + 1)
                    val week = DateUtils.getWeekDates(0, date)
                    val iso = date.toString()
                    val display = DateUtils.formatDisplayDate(iso)
                    val dow = DateUtils.dayOfWeekName(iso)
                    Triple(week.size, display.isNotBlank(), dow.isNotBlank())
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            for ((size, hasDisplay, hasDow) in results) {
                assertEquals(7, size)
                assertTrue(hasDisplay)
                assertTrue(hasDow)
            }
        } finally {
            pool.shutdown()
        }
    }

    @Test
    fun testDateUtilsMonthHelpersAndLeapYear() {
        assertEquals("2026-12", DateUtils.currentYearMonthIso(LocalDate.of(2026, 12, 8)))
        assertEquals("2024-02", DateUtils.currentYearMonthIso(LocalDate.of(2024, 2, 29)))

        assertEquals(29, DateUtils.daysInMonth(YearMonth.of(2024, 2)))
        assertEquals(28, DateUtils.daysInMonth(YearMonth.of(2026, 2)))
        assertEquals(31, DateUtils.daysInMonth(YearMonth.of(2026, 12)))

        val monthLabel = DateUtils.formatMonthYear(YearMonth.of(2026, 12))
        assertTrue(monthLabel.contains("Dezembro"))
        assertTrue(monthLabel.contains("2026"))
    }
}
