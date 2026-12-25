package br.com.corridaboa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Testes instrumentados reais no Android/Emulador validando o pipeline completo:
 * Bitmap escalado -> Google ML Kit OCR offline -> [OcrTextAssembler] -> [OfferParser] -> [RideEvaluator] e [FinanceDbHelper].
 */
@RunWith(AndroidJUnit4::class)
class OcrPipelineInstrumentedTest {

    private fun runOcrOnAsset(assetName: String, maskTopOverlay: Boolean = false): Pair<String, Offer?> {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val original = testContext.assets.open(assetName).use { BitmapFactory.decodeStream(it) }
        assertNotNull("Asset não encontrado: $assetName", original)

        val targetW = (original!!.width * 0.5f).toInt().coerceAtMost(720)
        val targetH = (original.height * (targetW.toFloat() / original.width)).toInt()
        val scaled = Bitmap.createScaledBitmap(original, targetW, targetH, true)
        original.recycle()

        val maskRect = if (maskTopOverlay) {
            intArrayOf(0, (targetH * 0.10f).toInt(), targetW, (targetH * 0.25f).toInt())
        } else {
            null
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val visionText = Tasks.await(recognizer.process(InputImage.fromBitmap(scaled, 0)), 15, TimeUnit.SECONDS)
            val boxes = ArrayList<OcrLineBox>()
            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val b = line.boundingBox ?: continue
                    boxes.add(OcrLineBox(line.text, b.left, b.top, b.right, b.bottom))
                }
            }
            val assembled = OcrTextAssembler.assemble(boxes, maskRect)
            return assembled to OfferParser.parse(assembled)
        } finally {
            scaled.recycle()
            recognizer.close()
        }
    }

    @Test
    fun mlKitReadsRealUberEnviosMotoScreenshotAccurately() {
        val (ocrText, offer) = runOcrOnAsset("uber_envios_moto_offer.png", maskTopOverlay = false)
        assertNotNull("OCR falhou em reconhecer a oferta real. Texto: $ocrText", offer)
        assertEquals("Texto OCR: $ocrText", 19.43, offer!!.price, 0.05)
        assertEquals("Texto OCR: $ocrText", 19.0, offer.totalKm, 0.15)
        assertEquals("Texto OCR: $ocrText", 31, offer.totalMin)
        assertTrue("Categoria inesperada em '$ocrText': ${offer.category}", offer.category?.contains("Moto", ignoreCase = true) == true)

        val ev = RideEvaluator.evaluate(offer, Thresholds(good = 1.50, medium = 1.00))
        assertNotNull(ev)
        assertEquals(Verdict.MEDIUM, ev!!.verdict)
    }

    @Test
    fun mlKitRejectsRealApp99AbasteceRandomScreenWithAndWithoutMask() {
        val (ocrNoMask, offerNoMask) = runOcrOnAsset("app99_abastece_non_offer.png", maskTopOverlay = false)
        assertNull("99Abastece deveria ser ignorada sem máscara. Texto: $ocrNoMask", offerNoMask)

        val (ocrMasked, offerMasked) = runOcrOnAsset("app99_abastece_non_offer.png", maskTopOverlay = true)
        assertNull("99Abastece deveria ser ignorada com máscara. Texto: $ocrMasked", offerMasked)
    }

    @Test
    fun sqliteFinanceDbHelperPersistsAndQueriesAtomically() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = FinanceDbHelper.DB_NAME
        appContext.deleteDatabase(dbName)
        val helper = FinanceDbHelper(appContext)
        try {
            val d1 = DailyRecord("2026-12-07", uberAmount = 120.50, app99Amount = 45.00, fuelTotal = 30.00, dailyGoal = 200.0)
            val d2 = DailyRecord("2026-12-08", uberAmount = 95.00, app99Amount = 60.25, otherExpenses = 12.00, dailyGoal = 200.0)
            assertTrue(helper.upsertRecordsAtomic(listOf(d1, d2)))

            val week = helper.getRecordsForDates(listOf("2026-12-07", "2026-12-08", "2026-12-09"))
            assertEquals(3, week.size)
            assertEquals(120.50, week[0].uberAmount, 0.001)
            assertEquals(60.25, week[1].app99Amount, 0.001)
            assertEquals(0.0, week[2].grossTotal, 0.001)

            val month = helper.getMonthSummary("2026-12")
            assertEquals(2, month.size)
            assertEquals(320.75, month.sumOf { it.grossTotal }, 0.001)

            val deleted = helper.deleteAllRecords()
            assertEquals(2, deleted)
            assertTrue(helper.getMonthSummary("2026-12").isEmpty())
        } finally {
            helper.close()
            appContext.deleteDatabase(dbName)
        }
    }
}
