package br.com.corridaboa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class UberCsvImporterTest {

    @Test
    fun testDetectDelimiter() {
        assertEquals(',', UberCsvImporter.detectDelimiter("Data,Viagem,Valor liquido"))
        assertEquals(';', UberCsvImporter.detectDelimiter("Data da viagem;Identificador;Valor liquido;Status"))
        assertEquals('\t', UberCsvImporter.detectDelimiter("Data\tViagem\tValor"))
    }

    @Test
    fun testSplitLineWithQuotes() {
        val line = "2026-11-12,\"R$ 21,37\",\"Viagem concluida, centro\""
        val cols = UberCsvImporter.splitLine(line, ',')
        assertEquals(3, cols.size)
        assertEquals("2026-11-12", cols[0])
        assertEquals("R$ 21,37", cols[1])
        assertEquals("Viagem concluida, centro", cols[2])
    }

    @Test
    fun testParseMoney() {
        assertEquals(21.37, UberCsvImporter.parseMoney("21,37")!!, 0.001)
        assertEquals(21.37, UberCsvImporter.parseMoney("R$ 21,37")!!, 0.001)
        assertEquals(1250.50, UberCsvImporter.parseMoney("1.250,50")!!, 0.001)
        assertEquals(1250.50, UberCsvImporter.parseMoney("R$ 1.250,50")!!, 0.001)
        assertEquals(15.00, UberCsvImporter.parseMoney("15.00")!!, 0.001)
        assertEquals(-12.50, UberCsvImporter.parseMoney("-R$ 12,50")!!, 0.001)
        assertEquals(-5.00, UberCsvImporter.parseMoney("(5,00)")!!, 0.001)
        assertNull(UberCsvImporter.parseMoney(""))
    }

    @Test
    fun testParseDateToStandardStrict() {
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("2026-11-12"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("12/11/2026"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("2026/11/12"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("12-11-2026"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("2026-11-12 14:35:00"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("12/11/2026 14:35"))
        assertEquals("2026-11-12", UberCsvImporter.parseDateToStandard("2026-11-12T14:35:00"))
        assertEquals("2026-11-25", UberCsvImporter.parseDateToStandard("11/25/2026"))
        assertNull(UberCsvImporter.parseDateToStandard("31/02/2026"))
        assertNull(UberCsvImporter.parseDateToStandard("data_invalida"))
    }

    @Test
    fun testParseStreamSemicolonWithBomAndAggregation() {
        val csv = "\uFEFFData da viagem;Tipo;Valor liquido\n" +
            "12/11/2026 09:10;UberX;R$ 10,10\n" +
            "12/11/2026 10:40;UberX;R$ 11,27\n" +
            "12/11/2026 11:00;Ajuste;-R$ 2,50\n" +
            "13/11/2026 14:00;Comfort;R$ 30,00\n"
        val parsed = UberCsvImporter.parseStream(ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)))
        assertEquals(4, parsed.tripsCount)
        assertEquals(2, parsed.dailyTotals.size)
        assertEquals(18.87, parsed.dailyTotals["2026-11-12"]!!, 0.001)
        assertEquals(30.00, parsed.dailyTotals["2026-11-13"]!!, 0.001)
        assertEquals("2026-11-12", parsed.minDate)
        assertEquals("2026-11-13", parsed.maxDate)
    }

    @Test
    fun testParseStreamCommaWithQuotesAndUsDates() {
        val csv = "Date,Description,Net Payout\n" +
            "11/25/2026,\"Trip 1, Center\",\"R$ 21,37\"\n" +
            "11/25/2026,\"Trip 2\",\"R$ 18,63\"\n"
        val parsed = UberCsvImporter.parseStream(ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)))
        assertEquals(2, parsed.tripsCount)
        assertEquals(1, parsed.dailyTotals.size)
        assertEquals(40.00, parsed.dailyTotals["2026-11-25"]!!, 0.001)
    }

    @Test
    fun testParseStreamFallbackHeaderlessAndMalformed() {
        val headerless = "2026-11-10;R$ 15,25;Concluida\n2026-11-10;R$ 14,75;Concluida\n"
        val parsed = UberCsvImporter.parseStream(ByteArrayInputStream(headerless.toByteArray(Charsets.UTF_8)))
        assertEquals(2, parsed.tripsCount)
        assertEquals(30.00, parsed.dailyTotals["2026-11-10"]!!, 0.001)

        val empty = UberCsvImporter.parseStream(ByteArrayInputStream("".toByteArray(Charsets.UTF_8)))
        assertEquals(0, empty.tripsCount)
        assertTrue(empty.dailyTotals.isEmpty())

        val malformed = UberCsvImporter.parseStream(ByteArrayInputStream("col1;col2\nfoo;bar\n".toByteArray(Charsets.UTF_8)))
        assertEquals(0, malformed.tripsCount)
        assertTrue(malformed.dailyTotals.isEmpty())
    }
}
