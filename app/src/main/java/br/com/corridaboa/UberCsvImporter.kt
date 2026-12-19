package br.com.corridaboa

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * Resumo da importação gravada no banco após leitura de um relatório CSV da Uber.
 */
data class CsvImportResult(
    val tripsCount: Int,
    val daysCount: Int,
    val totalAmount: Double,
    val minDate: String,
    val maxDate: String
)

/**
 * Resultado intermediário em memória do parsing de um fluxo CSV antes da persistência no SQLite.
 */
data class ParsedCsv(
    val dailyTotals: Map<String, Double>,
    val tripsCount: Int,
    val minDate: String,
    val maxDate: String
)

/**
 * Importador de extratos CSV do portal `drivers.uber.com`, agrupando viagens válidas por data ISO.
 */
object UberCsvImporter {

    private val STRICT_DATE_FORMATTERS = listOf(
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu/MM/dd", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("MM/dd/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    )

    private val EMPTY_PARSED = ParsedCsv(emptyMap(), 0, "", "")

    /**
     * Realiza o parsing puro de um CSV da Uber sem depender de SQLite/Android, facilitando testes unitários em JVM.
     */
    fun parseStream(inputStream: InputStream): ParsedCsv {
        val rawLines = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).readLines()
        val lines = rawLines.mapIndexed { idx, line ->
            val cleaned = if (idx == 0) line.removePrefix("\uFEFF") else line
            cleaned.trim()
        }.filter { it.isNotEmpty() }

        if (lines.isEmpty()) return EMPTY_PARSED

        val headerLine = lines.first()
        val delimiter = detectDelimiter(headerLine)
        val headers = splitLine(headerLine, delimiter).map { normalize(it) }
        val dateIdx = findDateColumn(headers)
        val amountIdx = findAmountColumn(headers)

        if (dateIdx == -1 || amountIdx == -1) {
            return fallbackParse(lines, delimiter)
        }
        return aggregateLines(lines, startIdx = 1, dateIdx = dateIdx, amountIdx = amountIdx, delimiter = delimiter)
    }

    /**
     * Lê um fluxo CSV e grava os totais diários da Uber no SQLite em uma única transação atômica.
     */
    fun importStream(inputStream: InputStream, dbHelper: FinanceDbHelper): CsvImportResult {
        val parsed = parseStream(inputStream)
        if (parsed.dailyTotals.isEmpty()) {
            return CsvImportResult(0, 0, 0.0, "", "")
        }

        val sortedDates = parsed.dailyTotals.keys.sorted()
        val existingByDate = dbHelper.getRecordsForDates(sortedDates).associateBy { it.date }
        val updatedRecords = sortedDates.map { date ->
            val existing = existingByDate[date] ?: DailyRecord(date = date)
            val uberAmt = DecimalParser.roundCents(parsed.dailyTotals[date] ?: 0.0)
            existing.copy(uberAmount = uberAmt)
        }
        dbHelper.upsertRecordsAtomic(updatedRecords)

        val grandTotal = DecimalParser.roundCents(parsed.dailyTotals.values.sum())
        return CsvImportResult(
            tripsCount = parsed.tripsCount,
            daysCount = parsed.dailyTotals.size,
            totalAmount = grandTotal,
            minDate = parsed.minDate,
            maxDate = parsed.maxDate
        )
    }

    /**
     * Percorre as linhas de dados do CSV, extrai data/valor válidos e acumula o faturamento por dia.
     */
    private fun aggregateLines(
        lines: List<String>,
        startIdx: Int,
        dateIdx: Int,
        amountIdx: Int,
        delimiter: Char
    ): ParsedCsv {
        val dailyTotals = HashMap<String, Double>()
        var validTrips = 0

        for (i in startIdx until lines.size) {
            val cols = splitLine(lines[i], delimiter)
            if (dateIdx >= cols.size || amountIdx >= cols.size) continue

            val rawDate = cols[dateIdx].trim().trim('"', '\'')
            val rawAmount = cols[amountIdx].trim().trim('"', '\'')

            val standardDate = parseDateToStandard(rawDate) ?: continue
            val amount = parseMoney(rawAmount) ?: continue

            validTrips++
            dailyTotals[standardDate] = DecimalParser.roundCents((dailyTotals[standardDate] ?: 0.0) + amount)
        }

        if (dailyTotals.isEmpty()) return EMPTY_PARSED
        val sortedDates = dailyTotals.keys.sorted()
        return ParsedCsv(
            dailyTotals = dailyTotals,
            tripsCount = validTrips,
            minDate = sortedDates.first(),
            maxDate = sortedDates.last()
        )
    }

    /**
     * Detecta o delimitador predominante no cabeçalho (`;`, `\t` ou `,`).
     */
    internal fun detectDelimiter(header: String): Char {
        val semicolons = header.count { it == ';' }
        val commas = header.count { it == ',' }
        val tabs = header.count { it == '\t' }
        return when {
            semicolons >= commas && semicolons >= tabs -> ';'
            tabs >= commas -> '\t'
            else -> ','
        }
    }

    /**
     * Divide uma linha CSV respeitando delimitadores internos protegidos por aspas duplas.
     */
    internal fun splitLine(line: String, delimiter: Char): List<String> {
        val tokens = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            if (ch == '"') {
                inQuotes = !inQuotes
            } else if (ch == delimiter && !inQuotes) {
                tokens.add(sb.toString().trim())
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
        }
        tokens.add(sb.toString().trim())
        return tokens
    }

    /**
     * Remove acentos e pontuação de cabeçalhos CSV para facilitar o reconhecimento de colunas em PT-BR/EN.
     */
    private fun normalize(s: String): String {
        return Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .replace("[^a-z0-9 ]".toRegex(), " ")
            .trim()
    }

    /**
     * Localiza o índice da coluna de data entre os cabeçalhos normalizados.
     */
    private fun findDateColumn(headers: List<String>): Int {
        for ((idx, h) in headers.withIndex()) {
            if (h.contains("data") || h.contains("date") || h.contains("dia") || h.contains("timestamp") || h.contains("horario")) {
                return idx
            }
        }
        return -1
    }

    /**
     * Localiza a coluna financeira prioritária evitando colunas de distância, km ou duração.
     */
    private fun findAmountColumn(headers: List<String>): Int {
        val priorities = listOf(
            "valor liquido", "liquido", "repasse", "seus ganhos", "ganhos",
            "net payout", "payout", "fare", "sua remuneracao", "total", "valor"
        )
        for (p in priorities) {
            for ((idx, h) in headers.withIndex()) {
                if (h.contains(p) && !h.contains("distancia") && !h.contains("km") && !h.contains("tempo")) {
                    return idx
                }
            }
        }
        return -1
    }

    /**
     * Converte uma data textual em vários formatos aceitos (validação estrita de calendário) para `"YYYY-MM-DD"`.
     */
    internal fun parseDateToStandard(raw: String): String? {
        val clean = raw.removePrefix("\uFEFF").trim().split("T")[0].split(" ")[0].trim()
        if (clean.isEmpty()) return null
        for (fmt in STRICT_DATE_FORMATTERS) {
            try {
                val parsed = LocalDate.parse(clean, fmt)
                return parsed.format(DateTimeFormatter.ISO_LOCAL_DATE)
            } catch (_: Exception) {
            }
        }
        return null
    }

    /**
     * Extrai valores monetários positivos ou negativos (ex.: `-R$ 12,50` ou `(5,00)`) usando [DecimalParser].
     */
    internal fun parseMoney(raw: String): Double? {
        var clean = raw.replace("R$", "").replace("$", "").replace("BRL", "").replace("\u00A0", "").trim()
        if (clean.isEmpty()) return null
        val isNegative = clean.startsWith("-") || clean.startsWith("(")
        clean = clean.replace("-", "").replace("(", "").replace(")", "").trim()
        val v = DecimalParser.parse(clean) ?: return null
        return if (isNegative) -v else v
    }

    /**
     * Infere colunas de data e valor diretamente pelas primeiras linhas de dados quando o CSV não possui cabeçalho padrão.
     */
    private fun fallbackParse(lines: List<String>, delimiter: Char): ParsedCsv {
        var dateIdx = -1
        var amountIdx = -1
        for (i in 0 until minOf(lines.size, 5)) {
            val cols = splitLine(lines[i], delimiter)
            for ((idx, col) in cols.withIndex()) {
                val text = col.trim('"', ' ', '\'')
                if (dateIdx == -1 && parseDateToStandard(text) != null) dateIdx = idx
                if (amountIdx == -1 && (text.contains("R$") || text.contains("$") || (text.contains(",") && parseMoney(text) != null))) {
                    amountIdx = idx
                }
            }
        }
        if (dateIdx == -1 || amountIdx == -1) return EMPTY_PARSED
        return aggregateLines(lines, startIdx = 0, dateIdx = dateIdx, amountIdx = amountIdx, delimiter = delimiter)
    }
}
