package br.com.corridaboa

import java.util.Locale

/**
 * Extrai preço, trechos (tempo + distância), nota do passageiro/loja e categoria de uma tela de oferta Uber ou 99.
 *
 * A entrada esperada consiste nos textos visíveis da tela normalizados e unidos por `" | "`.
 */
object OfferParser {
    private const val NUM = """\d+(?:[.,]\d+)*"""
    private const val SEP = """(?:[\s(\[·•\-–,|/]+(?:\bde\s+(?:viagem|dist[âa]ncia|corrida|entrega)\b[\s(\[·•\-–,|/]*)?)?"""
    private const val DUR = """(?:(\d+)\s*h(?:oras?)?\s*(?:(\d+)\s*min(?:utos?)?)?|(\d+)\s*min(?:utos?)?)\b"""
    private const val DIST = """($NUM)\s*(km|m)\b(?!\s*/\s*h)"""

    // tempo -> distância, ex.: "22 minutos (12,2 km)", "1 h (40 km)", "15 min de viagem (6,4 km)"
    private val FORWARD = Regex("$DUR$SEP$DIST", RegexOption.IGNORE_CASE)
    // distância -> tempo, ex.: "2,3 km (8 min)"
    private val REVERSE = Regex("$DIST$SEP$DUR", RegexOption.IGNORE_CASE)
    private val DIST_REGEX = Regex(DIST, RegexOption.IGNORE_CASE)
    private val DUR_MIN_REGEX = Regex("""(?:(\d+)\s*h\s*)?(\d+)\s*min(?:utos?)?\b""", RegexOption.IGNORE_CASE)
    // Cronômetros de promoção/oferta como "1 d 10 h 40 m" ou "10 h 40 m" (jamais confundir "40 m" com 40 metros)
    private val COUNTDOWN_REGEX = Regex(
        """\b\d+[\s|]*d[\s|]+\d+[\s|]*h(?:[\s|]+\d+[\s|]*m\b)?|\b\d+[\s|]*h[\s|]+\d+[\s|]*m\b""",
        RegexOption.IGNORE_CASE
    )

    // Aceita R$, BRL ou erro comum de OCR "RS" (case-sensitive para não casar códigos aleatórios)
    private val PRICE = Regex("""(?:R[$]|RS|BRL)[\s\u00A0\u200B|]*((?:\d{1,3}(?:\.\d{3})+|\d+)[.,]\d{2})(?!\s*/\s*km)""")
    private val STANDALONE_PRICE = Regex("""(?:^|\|\s*)((?:\d{1,3}(?:\.\d{3})+|\d+)[.,]\d{2})(?!\s*(?:(?:km|m|h|min)\b|[★()%/]))""")
    private val RATING_SUFFIX = Regex("""(?<![\d,.])([0-5][.,]\d{1,2})\s*\(\d+\)""")
    // Nota seguida de contagem de corridas/viagens na 99, ex.: "5,00 · 37 corridas" ou "5,00 | 37 corridas"
    private val RATING_TRIPS = Regex(
        """(?<![\d,.])([0-5][.,]\d{1,2})\s*(?:[·•\-–,|]+\s*)?\d+\s*(?:corridas?|viagens?|entregas?|avalia[çc][õo]es?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val RATING_PREFIX = Regex("""★\s*([0-5][.,]\d{1,2})""")
    // Nota isolada em um nó (ex.: "4,84"), aplicada somente após remover valores monetários com R$
    private val RATING_ALONE = Regex("""(?:^|\|\s)([0-5][.,]\d{2})(?=\s\||$)""")

    private val PRICE_IGNORE_BEFORE = listOf(
        "ganhos de",
        "passe",
        "página inicial",
        "saldo",
        "resgate",
        "transferência",
        "bônus",
        "ganhe até",
        "est. de",
        "estimativa",
        "inclui",
        "incluindo",
        "adicional",
        "pedágio",
        "pedagio",
        "gorjeta"
    )

    // Rótulos no mesmo segmento logo após um valor que indicam adicional/detalhamento e não o preço total da corrida
    private val PRICE_IGNORE_AFTER = listOf(
        "hoje",
        "/pedido",
        "por pedido",
        "por corrida",
        "corrida longa",
        "incl.",
        "incluíd",
        "incluid",
        "incluso",
        "inclusa",
        "adicional",
        "bônus",
        "bonus",
        "gorjeta",
        "pedágio",
        "pedagio",
        "deslocamento",
        "por parada",
        "dinâmic",
        "dinamic",
        "taxa",
        "/km",
        "por km",
        "/min",
        "por min",
        "desconto",
        "extra"
    )

    // Prefixos verificados apenas no segmento imediatamente seguinte após " | " (quando o OCR quebra a linha do adicional)
    private val PRICE_IGNORE_NEXT_SEGMENT_PREFIXES = PRICE_IGNORE_AFTER

    // Telas de viagem em andamento (NÃO são ofertas novas)
    private val ACTIVE_TRIP_MARKERS = listOf(
        "retirando o item",
        "retirar encomenda",
        "retirar 1 pedido",
        "retirando",
        "entregar pedido",
        "entregando",
        "em viagem",
        "iniciar viagem",
        "começar",
        "você chegou",
        "chegando",
        "previsão de chegada",
        "observações do estabelecimento"
    )

    // Telas de painel inicial / espera
    private val DASHBOARD_MARKERS = listOf(
        "página inicial",
        "pesquisar locais",
        "você está online",
        "procurando viagens",
        "registro de viagens",
        "tempo ao volante",
        "recursos de segurança",
        "não é possível ficar offline",
        "passe por tempo"
    )

    // Telas que nunca são ofertas de corrida (extratos, abastecimento/promoções, próprio Corcer, redes sociais)
    private val NON_OFFER_MARKERS = listOf(
        "saque automático",
        "resgate para conta99",
        "histórico de ganhos",
        "selecione a identidade",
        "99abastece",
        "abastece",
        "melhor preço",
        "gerar código",
        "desafio de corrida",
        "% off",
        "relevância",
        "favoritos",
        "etanol",
        "gasolina",
        "gnv",
        "diesel",
        "código(s)",
        "faça mais corridas esta semana",
        "r$/km",
        "r$/hora",
        "copiloto para uber",
        "configuração de ganhos",
        "diagnóstico em tempo real",
        "lançamento de faturamento",
        "relatórios financeiros",
        "pedidos de contato",
        "digite uma mensagem",
        "enviar mensagem"
    )

    // Apenas ações/gatilhos reais de oferta (sem nomes de categoria que aparecem em banners/menus)
    private val ACCEPT_TRIGGERS = listOf(
        "aceitar",
        "toque para aceitar",
        "deslize para aceitar",
        "tocar para aceitar",
        "toque para confirmar",
        "deslize para confirmar",
        "selecionar",
        "combinar",
        "corresponder",
        "radar de viagens",
        "solicitar",
        "confirmar",
        "pegar pedido",
        "nova chamada",
        "nova corrida",
        "chamada recebida",
        "nova viagem",
        "solicitação de entrega",
        "solicitação de corrida",
        "exclusivo",
        "recusar",
        "rejeitar"
    )

    // Ordenado do rótulo mais específico para o mais genérico.
    private val CATEGORIES = listOf(
        "entrega moto empresas" to "Entrega Moto Empresas",
        "entrega food" to "Entrega Food",
        "entrega bicicleta/moto" to "Entrega Moto",
        "entrega moto" to "Entrega Moto",
        "envios moto" to "Envios Moto",
        "uber envios" to "Uber Envios",
        "uber flash" to "Uber Flash",
        "uber moto" to "Uber Moto",
        "envios+" to "Envios+",
        "entregas" to "Entregas",
        "envios" to "Envios",
        "pacote" to "Pacote",
        "comfort" to "Comfort",
        "uberx" to "UberX",
        "99pop" to "99Pop",
        "99moto" to "99Moto",
        "99entrega" to "99Entrega",
        "99comfort" to "99Comfort",
        "99plus" to "99Plus",
        "99taxi" to "99Táxi",
        "99táxi" to "99Táxi",
        "99compartilhado" to "99Compartilhado",
        "flash" to "Flash",
        "moto" to "Moto"
    )

    // Exige segmento isolado para "moto" (evita "Corridas de moto") e palavra inteira para "flash"
    private val SHORT_WORD_REGEXES = mapOf(
        "moto" to Regex("""(?:^|\|\s*)moto(?:\s*\||$)"""),
        "flash" to Regex("""\bflash\b""")
    )

    /** Estrutura interna representando um trecho individual extraído (posição no texto, km e minutos). */
    private data class Leg(val start: Int, val km: Double, val min: Int)

    /**
     * Analisa o texto completo capturado da tela e retorna uma [Offer] se representar um card real de oferta.
     *
     * Aplica bloqueios de telas não-oferta (abastece, extratos, próprio Corcer), valida se há gatilho de aceite
     * quando existem marcadores de painel/viagem em andamento no fundo e isola a fatia correspondente ao card.
     *
     * @param text Texto consolidado da tela unido por `" | "`.
     * @return [Offer] extraída ou `null` se a tela não corresponder a uma solicitação de corrida válida.
     */
    fun parse(text: String): Offer? {
        val normalized = text
            .replace("\u200B", "")
            .replace('\u00A0', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()
        if (normalized.isEmpty()) return null

        val lower = normalized.lowercase(Locale.ROOT)
        if (NON_OFFER_MARKERS.any { lower.contains(it) }) return null

        val hasActiveTrip = ACTIVE_TRIP_MARKERS.any { lower.contains(it) }
        val hasDashboard = DASHBOARD_MARKERS.any { lower.contains(it) }
        val hasAcceptTrigger = ACCEPT_TRIGGERS.any { lower.contains(it) }

        // 1. Se a tela contém marcadores de viagem em andamento ou painel inicial, só aceita como oferta
        // caso exista um botão/gatilho explícito de aceite sobreposto.
        if ((hasActiveTrip || hasDashboard) && !hasAcceptTrigger) return null

        // 2. Quando há marcadores de fundo + gatilho, isola a fatia da oferta em torno do último gatilho.
        if (hasActiveTrip || hasDashboard) {
            val triggerIdx = ACCEPT_TRIGGERS.maxOfOrNull { lower.lastIndexOf(it) } ?: -1
            if (triggerIdx >= 0) {
                val allMarkers = ACTIVE_TRIP_MARKERS + DASHBOARD_MARKERS
                val lastMarkerEnd = allMarkers
                    .mapNotNull { marker ->
                        val idx = lower.lastIndexOf(marker, triggerIdx)
                        if (idx in 0 until triggerIdx) idx + marker.length else null
                    }
                    .maxOrNull() ?: -1

                val firstMarkerAfter = allMarkers
                    .mapNotNull { marker ->
                        val idx = lower.indexOf(marker, triggerIdx)
                        if (idx > triggerIdx) idx else null
                    }
                    .minOrNull() ?: normalized.length

                if (lastMarkerEnd > 0) {
                    if (firstMarkerAfter > lastMarkerEnd) {
                        parseOfferCore(normalized.substring(lastMarkerEnd, firstMarkerAfter), true)?.let { return it }
                    }
                    parseOfferCore(normalized.substring(lastMarkerEnd), true)?.let { return it }
                }
                if (firstMarkerAfter < normalized.length && firstMarkerAfter > 0) {
                    parseOfferCore(normalized.substring(0, firstMarkerAfter), true)?.let { return it }
                }
            }
        }

        return parseOfferCore(normalized, hasAcceptTrigger)
    }

    /**
     * Extrai os campos principais da fatia de texto candidata à oferta e valida limites operacionais plausíveis.
     *
     * @param text Fatia de texto já normalizada.
     * @param hasAcceptTrigger Indica se houve detecção de palavra-chave de aceite na tela.
     * @return [Offer] preenchida ou `null` quando os dados forem insuficientes ou inconsistentes.
     */
    private fun parseOfferCore(text: String, hasAcceptTrigger: Boolean): Offer? {
        val legs = findLegs(text, hasAcceptTrigger)
        if (legs.isEmpty()) return null
        val price = findPrice(text, legs.minOf { it.start }) ?: return null
        val km = legs.sumOf { it.km }
        val min = legs.sumOf { it.min }
        if (price !in 1.0..5000.0 || km !in 0.05..500.0) return null
        return Offer(price, km, min, legs.size, findRating(text), findCategory(text))
    }

    /**
     * Identifica trechos (distância e duração) em pares compostos (`FORWARD`/`REVERSE`) ou nós separados.
     *
     * Remove cronômetros (`1 d 10 h 40 m`) antes do fallback e bloqueia somatórias longas de telas de listagem.
     *
     * @param text Texto normalizado da oferta.
     * @param hasAcceptTrigger Indica se há gatilho explícito de aceite para liberar fallback somente-distância.
     * @return Lista ordenada de trechos encontrados.
     */
    private fun findLegs(text: String, hasAcceptTrigger: Boolean): List<Leg> {
        val legs = ArrayList<Leg>()
        val work = StringBuilder(text)
        for (m in FORWARD.findAll(text)) {
            toLeg(m.range.first, m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[5])?.let(legs::add)
            blank(work, m.range)
        }
        val rest = work.toString()
        for (m in REVERSE.findAll(rest)) {
            toLeg(m.range.first, m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[1], m.groupValues[2])?.let(legs::add)
        }
        if (legs.isNotEmpty()) return legs.sortedBy { it.start }

        // Remove cronômetros antes de tentar extrair distâncias/durações em nós separados.
        val withoutCountdowns = COUNTDOWN_REGEX.replace(text, " ")
        val distMatches = DIST_REGEX.findAll(withoutCountdowns).toList()
        val durMatches = DUR_MIN_REGEX.findAll(withoutCountdowns).toList()
        if (distMatches.size !in 1..3) return emptyList()

        // Sem par tempo+distância fechado, exige gatilho de aceite OU duração + categoria identificável.
        val hasCategoryAndDur = durMatches.isNotEmpty() && findCategory(text) != null
        if (!hasAcceptTrigger && !hasCategoryAndDur) return emptyList()

        val totalKm = distMatches.sumOf { m ->
            val v = parseNumber(m.groupValues[1]) ?: 0.0
            if (m.groupValues[2].equals("m", ignoreCase = true)) v / 1000.0 else v
        }
        val totalMin = durMatches.sumOf { m ->
            val h = m.groupValues[1].toIntOrNull() ?: 0
            val min = m.groupValues[2].toIntOrNull() ?: 0
            h * 60 + min
        }
        if (totalKm <= 0.0 || totalKm > 250.0) return emptyList()
        if (totalMin == 0 && totalKm > 80.0) return emptyList()

        legs.add(Leg(distMatches.first().range.first, totalKm, totalMin))
        return legs.sortedBy { it.start }
    }

    /**
     * Substitui por espaços um intervalo já consumido no [StringBuilder] auxiliar para impedir dupla contagem.
     */
    private fun blank(sb: StringBuilder, r: IntRange) {
        for (i in r) sb.setCharAt(i, ' ')
    }

    /**
     * Converte os grupos capturados por regex de duração e distância em um objeto [Leg].
     */
    private fun toLeg(start: Int, h: String, minAfterH: String, minAlone: String, num: String, unit: String): Leg? {
        val value = parseNumber(num) ?: return null
        val km = if (unit.equals("m", ignoreCase = true)) value / 1000.0 else value
        val hours = h.toIntOrNull() ?: 0
        val mins = minAfterH.toIntOrNull() ?: minAlone.toIntOrNull() ?: 0
        if (hours == 0 && mins == 0 && h.isEmpty() && minAfterH.isEmpty() && minAlone.isEmpty()) return null
        return Leg(start, km, hours * 60 + mins)
    }

    /**
     * Localiza o valor da corrida escolhendo preferencialmente o preço válido imediatamente anterior ao 1º trecho.
     *
     * @param text Texto normalizado da oferta.
     * @param firstLegStart Índice inicial do primeiro trecho detectado.
     * @return Preço em reais ou `null` se nenhum valor válido for encontrado.
     */
    private fun findPrice(text: String, firstLegStart: Int): Double? {
        val prices = PRICE.findAll(text).filter { isValidPriceMatch(text, it) }.toList()
        if (prices.isNotEmpty()) {
            val chosen = prices.lastOrNull { it.range.first < firstLegStart } ?: prices.first()
            return parseNumber(chosen.groupValues[1])
        }

        val standalone = STANDALONE_PRICE.findAll(text).filter { isValidPriceMatch(text, it) }.toList()
        if (standalone.isNotEmpty()) {
            val chosen = standalone.lastOrNull { it.range.first < firstLegStart } ?: standalone.first()
            return parseNumber(chosen.groupValues[1])
        }
        return null
    }

    /**
     * Valida se uma ocorrência monetária não pertence a bônus (`+R$`), saldo acumulado, assinatura estadual (`- RS`),
     * ganhos por pedido ou detalhamento/adicional (ex.: `"R$1,33 por corrida longa incl."`).
     */
    private fun isValidPriceMatch(text: String, m: MatchResult): Boolean {
        val prev = if (m.range.first > 0) text[m.range.first - 1] else ' '
        if (prev == '+' || prev == '/' || prev == '-') return false
        val before = text.substring(maxOf(0, m.range.first - 24), m.range.first).lowercase(Locale.ROOT)
        // Evita que "Cidade - RS | 12,34" seja interpretado como moeda via tolerância OCR "RS"
        if (m.value.startsWith("RS") && (before.endsWith("- ") || before.endsWith(", ") || before.endsWith(" -") || before.endsWith(","))) {
            return false
        }
        if (PRICE_IGNORE_BEFORE.any { before.contains(it) }) return false

        val afterRaw = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 64))
        val pipeIdx = afterRaw.indexOf('|')
        val afterSameSegment = (if (pipeIdx >= 0) afterRaw.substring(0, pipeIdx) else afterRaw).lowercase(Locale.ROOT)
        if (PRICE_IGNORE_AFTER.any { afterSameSegment.contains(it) }) return false

        // Checa apenas o segmento imediatamente seguinte (sem atravessar outros campos como "1,5x | R$1,91/km")
        if (pipeIdx >= 0) {
            val restAfterPipe = afterRaw.substring(pipeIdx + 1)
            val secondPipeIdx = restAfterPipe.indexOf('|')
            val nextSegment = (if (secondPipeIdx >= 0) restAfterPipe.substring(0, secondPipeIdx) else restAfterPipe)
                .trim()
                .lowercase(Locale.ROOT)
            if (PRICE_IGNORE_NEXT_SEGMENT_PREFIXES.any { nextSegment.startsWith(it) }) return false
        }
        return true
    }

    /**
     * Extrai a avaliação do usuário/estabelecimento (`5,00 (17)`, `5,00 · 37 corridas`, `★ 5,00` ou nota isolada),
     * evitando colisão com preços monetários (ex.: `R$ | 4,26`).
     */
    private fun findRating(text: String): Double? {
        val mDirect = RATING_SUFFIX.find(text) ?: RATING_TRIPS.find(text) ?: RATING_PREFIX.find(text)
        if (mDirect != null) return parseNumber(mDirect.groupValues[1])

        // Remove valores com prefixo monetário antes de testar nota solta entre delimitadores
        val withoutCurrency = PRICE.replace(text, " ")
        val mAlone = RATING_ALONE.find(withoutCurrency) ?: return null
        return parseNumber(mAlone.groupValues[1])
    }

    /**
     * Identifica a modalidade/categoria da corrida a partir da lista ordenada de rótulos conhecidos.
     */
    private fun findCategory(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        return CATEGORIES.firstOrNull { (key, _) ->
            val wordRegex = SHORT_WORD_REGEXES[key]
            if (wordRegex != null) wordRegex.containsMatchIn(lower) else lower.contains(key)
        }?.second
    }

    /**
     * Converte texto numérico brasileiro/internacional em `Double` delegando para [DecimalParser.parse].
     */
    internal fun parseNumber(s: String): Double? = DecimalParser.parse(s)
}
