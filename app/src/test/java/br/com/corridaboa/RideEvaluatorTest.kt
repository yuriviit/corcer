package br.com.corridaboa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RideEvaluatorTest {
    private val t = Thresholds(good = 1.50, medium = 1.00)

    @Test
    fun roundingBoundariesGoodMediumBad() {
        // 14.95 / 10 = 1.495 -> arredonda para 1.50 -> GOOD
        val eGood = RideEvaluator.evaluate(Offer(14.95, 10.0, 20, 1, null, null), t)
        assertNotNull(eGood)
        assertEquals(1.50, eGood!!.perKm, 0.001)
        assertEquals(Verdict.GOOD, eGood.verdict)

        // 14.94 / 10 = 1.494 -> arredonda para 1.49 -> MEDIUM
        val eMedHigh = RideEvaluator.evaluate(Offer(14.94, 10.0, 20, 1, null, null), t)
        assertNotNull(eMedHigh)
        assertEquals(1.49, eMedHigh!!.perKm, 0.001)
        assertEquals(Verdict.MEDIUM, eMedHigh.verdict)

        // 9.95 / 10 = 0.995 -> arredonda para 1.00 -> MEDIUM
        val eMedLow = RideEvaluator.evaluate(Offer(9.95, 10.0, 20, 1, null, null), t)
        assertNotNull(eMedLow)
        assertEquals(1.00, eMedLow!!.perKm, 0.001)
        assertEquals(Verdict.MEDIUM, eMedLow.verdict)

        // 9.94 / 10 = 0.994 -> arredonda para 0.99 -> BAD
        val eBad = RideEvaluator.evaluate(Offer(9.94, 10.0, 20, 1, null, null), t)
        assertNotNull(eBad)
        assertEquals(0.99, eBad!!.perKm, 0.001)
        assertEquals(Verdict.BAD, eBad.verdict)
    }

    @Test
    fun zeroMinutesProducesNullPerHour() {
        val e = RideEvaluator.evaluate(Offer(20.0, 10.0, 0, 1, 4.9, "99Pop"), t)
        assertNotNull(e)
        assertEquals(2.00, e!!.perKm, 0.001)
        assertNull(e.perHour)
        assertEquals(Verdict.GOOD, e.verdict)
    }

    @Test
    fun positiveMinutesCalculatesPerHourAccurately() {
        val e = RideEvaluator.evaluate(Offer(30.0, 15.0, 30, 1, null, null), t)
        assertNotNull(e)
        assertEquals(2.00, e!!.perKm, 0.001)
        assertEquals(60.0, e.perHour!!, 0.001)
    }

    @Test
    fun invalidPriceOrKmReturnsNull() {
        assertNull(RideEvaluator.evaluate(Offer(0.0, 10.0, 15, 1, null, null), t))
        assertNull(RideEvaluator.evaluate(Offer(-5.0, 10.0, 15, 1, null, null), t))
        assertNull(RideEvaluator.evaluate(Offer(15.0, 0.0, 15, 1, null, null), t))
        assertNull(RideEvaluator.evaluate(Offer(15.0, -2.0, 15, 1, null, null), t))
    }
}
