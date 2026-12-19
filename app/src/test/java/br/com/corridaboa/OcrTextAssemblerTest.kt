package br.com.corridaboa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes unitários de ordenação espacial, limpeza de texto e mascaramento do overlay em [OcrTextAssembler].
 */
class OcrTextAssemblerTest {

    @Test
    fun cleansInvisibleCharactersAndSpaces() {
        assertEquals("R$ 19,43", OcrTextAssembler.cleanText(" \u200BR$\u00A0 19,43 \n "))
        assertNull(OcrTextAssembler.cleanText("  \u200B\u00A0\r\n "))
    }

    @Test
    fun detectsOverlapWithMaskedOverlayArea() {
        val mask = intArrayOf(10, 100, 500, 260)
        val insideLine = OcrLineBox("● RUIM R$/KM 1,02", 40, 130, 320, 180)
        val outsideBelow = OcrLineBox("Envios Moto", 30, 300, 200, 330)
        val outsideAbove = OcrLineBox("13:56", 20, 10, 90, 40)

        assertTrue(OcrTextAssembler.intersectsMask(insideLine, mask[0], mask[1], mask[2], mask[3]))
        assertFalse(OcrTextAssembler.intersectsMask(outsideBelow, mask[0], mask[1], mask[2], mask[3]))
        assertFalse(OcrTextAssembler.intersectsMask(outsideAbove, mask[0], mask[1], mask[2], mask[3]))
    }

    @Test
    fun assemblesLinesTopToBottomLeftToRightIgnoringMask() {
        val mask = intArrayOf(0, 80, 540, 220)
        val lines = listOf(
            // Cartão mascarado do próprio Corcer (deve ser descartado)
            OcrLineBox("R$/KM 0,02", 20, 110, 180, 150),
            // Mesma linha visual fora de ordem no array (esquerda e direita)
            OcrLineBox("5,00 (17)", 250, 400, 360, 425),
            OcrLineBox("Envios Moto", 30, 280, 210, 305),
            OcrLineBox("R$ 19,43", 30, 320, 220, 365),
            OcrLineBox("Verificado", 370, 404, 480, 428),
            OcrLineBox("Aceitar", 200, 620, 340, 655)
        )

        val result = OcrTextAssembler.assemble(lines, maskRect = mask, rowTolerancePx = 16)
        assertEquals("Envios Moto | R$ 19,43 | 5,00 (17) | Verificado | Aceitar", result)
    }
}
