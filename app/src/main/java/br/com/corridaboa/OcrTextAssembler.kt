package br.com.corridaboa

/**
 * Representa uma linha de texto reconhecida pelo OCR acompanhada de sua caixa delimitadora na imagem.
 *
 * @property text Texto bruto retornado pelo reconhecedor para esta linha.
 * @property left Coordenada X esquerda em pixels na imagem analisada.
 * @property top Coordenada Y superior em pixels na imagem analisada.
 * @property right Coordenada X direita em pixels na imagem analisada.
 * @property bottom Coordenada Y inferior em pixels na imagem analisada.
 */
data class OcrLineBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

/**
 * Ordena, filtra e concatena linhas reconhecidas pelo OCR no formato `"A | B | C"` esperado pelo [OfferParser].
 */
object OcrTextAssembler {

    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    /**
     * Normaliza um texto vindo do OCR removendo caracteres invisíveis, quebras de linha e espaços duplicados.
     *
     * @param raw Texto bruto de entrada.
     * @return Texto limpo ou `null` quando vazio após normalização.
     */
    fun cleanText(raw: String): String? {
        val cleaned = raw
            .replace("\u200B", "")
            .replace('\u00A0', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    /**
     * Verifica se a caixa delimitadora da linha OCR intercepta a área mascarada do cartão flutuante do Corcer.
     *
     * @param line Linha reconhecida com coordenadas na imagem.
     * @param maskLeft Borda esquerda da máscara em pixels.
     * @param maskTop Borda superior da máscara em pixels.
     * @param maskRight Borda direita da máscara em pixels.
     * @param maskBottom Borda inferior da máscara em pixels.
     * @return `true` se houver interseção retangular (evitando auto-leitura do próprio cartão).
     */
    fun intersectsMask(
        line: OcrLineBox,
        maskLeft: Int,
        maskTop: Int,
        maskRight: Int,
        maskBottom: Int
    ): Boolean {
        if (maskRight <= maskLeft || maskBottom <= maskTop) return false
        return line.left < maskRight &&
            line.right > maskLeft &&
            line.top < maskBottom &&
            line.bottom > maskTop
    }

    /**
     * Agrupa linhas OCR por ordem de leitura humana (cima para baixo, esquerda para direita na mesma linha visual).
     *
     * @param lines Lista de linhas detectadas pelo OCR com suas caixas delimitadoras.
     * @param maskRect Retângulo opcional `[left, top, right, bottom]` do overlay próprio para exclusão.
     * @param rowTolerancePx Diferença máxima no centro Y (em pixels) para considerar duas caixas na mesma linha visual.
     * @return Texto concatenado com separador `" | "` pronto para consumo em [OfferParser.parse].
     */
    fun assemble(
        lines: List<OcrLineBox>,
        maskRect: IntArray? = null,
        rowTolerancePx: Int = 18
    ): String {
        val validMask = maskRect != null && maskRect.size >= 4
        val filtered = ArrayList<Pair<OcrLineBox, String>>(lines.size)
        for (box in lines) {
            if (validMask && intersectsMask(box, maskRect!![0], maskRect[1], maskRect[2], maskRect[3])) {
                continue
            }
            val cleaned = cleanText(box.text) ?: continue
            filtered.add(box to cleaned)
        }
        if (filtered.isEmpty()) return ""

        // Ordena verticalmente pelo centro Y antes de agrupar em faixas horizontais.
        val sortedByY = filtered.sortedWith(
            compareBy<Pair<OcrLineBox, String>> { (it.first.top + it.first.bottom) / 2 }
                .thenBy { it.first.left }
        )

        val visualRows = ArrayList<MutableList<Pair<OcrLineBox, String>>>()
        var currentRowAnchorY = 0
        for (entry in sortedByY) {
            val centerY = (entry.first.top + entry.first.bottom) / 2
            if (visualRows.isEmpty() || kotlin.math.abs(centerY - currentRowAnchorY) > rowTolerancePx) {
                visualRows.add(arrayListOf(entry))
                currentRowAnchorY = centerY
            } else {
                visualRows.last().add(entry)
            }
        }

        val orderedTexts = ArrayList<String>(filtered.size)
        for (row in visualRows) {
            row.sortBy { it.first.left }
            for ((_, text) in row) {
                orderedTexts.add(text)
            }
        }
        return orderedTexts.joinToString(" | ")
    }
}
