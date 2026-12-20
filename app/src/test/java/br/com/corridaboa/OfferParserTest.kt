package br.com.corridaboa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OfferParserTest {
    private val t = Thresholds(1.50, 1.00)

    private val sample = "Comfort | R\$ 27,98 | 5,00 (10) | 3 min (0,7 km) | Rua Alfa, Bairro Norte, Cidade Exemplo | " +
        "22 minutos (12,2 km) | Alameda Modelo, 22, Bairro Sul, Cidade Exemplo | Selecionar"

    @Test
    fun printExample() {
        val o = OfferParser.parse(sample)
        assertNotNull(o)
        assertEquals(27.98, o!!.price, 0.001)
        assertEquals(12.9, o.totalKm, 0.001)
        assertEquals(25, o.totalMin)
        assertEquals(5.0, o.rating!!, 0.001)
        assertEquals("Comfort", o.category)
        val ev = RideEvaluator.evaluate(o, t)!!
        assertEquals(2.17, ev.perKm, 0.001)
        assertEquals(67.15, ev.perHour!!, 0.01)
        assertEquals(Verdict.GOOD, ev.verdict)
    }

    @Test
    fun reverseOrderAndHours() {
        val o = OfferParser.parse("Entrega Moto | R\$ 30,00 | 2,3 km (8 min) | 1 h 5 min (20,0 km)")!!
        assertEquals(22.3, o.totalKm, 0.001)
        assertEquals(73, o.totalMin)
        assertEquals("Entrega Moto", o.category)
    }

    @Test
    fun metersAndThousandsPrice() {
        val o = OfferParser.parse("R\$ 1.234,50 | 5 min (850 m) | 10 min (4,2 km)")!!
        assertEquals(1234.50, o.price, 0.001)
        assertEquals(5.05, o.totalKm, 0.001)
    }

    @Test
    fun ignoresBonusPrice() {
        val o = OfferParser.parse("R\$ 10,00 | +R\$ 3,00 | 5 min (2,0 km)")!!
        assertEquals(10.0, o.price, 0.001)
    }

    @Test
    fun uberPassageiroComEstRPerKm() {
        val line = "1-6 min | Moto | Exclusivo | R$\u00A011,09 | Est. de R$0,97/km | 12 min • 5.5 km | " +
            "Rua Exemplo B, Bairro A | 4,82 (56) | 9 minutos • 5.9 km | R. Exemplo C | Aceitar"
        val o = OfferParser.parse(line)!!
        assertEquals(11.09, o.price, 0.001)
        assertEquals(11.4, o.totalKm, 0.001)
        assertEquals(21, o.totalMin)
        assertEquals(4.82, o.rating!!, 0.001)
    }

    @Test
    fun noa99EntregaMoto() {
        val o = OfferParser.parse(
            "Entrega Moto | R\$25,50 | Preço x1,6 | 4,84 | CPF e Cartão verif. | 9 min (3,2 km) | " +
                "Rua Exemplo D, 100, Bairro Leste | 24 min (19,6 km) | " +
                "Shopping Modelo, Avenida Central, 200 - Bairro Oeste | Aceitar"
        )!!
        assertEquals(25.50, o.price, 0.001)
        assertEquals(22.8, o.totalKm, 0.001)
        assertEquals(33, o.totalMin)
        assertEquals(4.84, o.rating!!, 0.001)
        assertEquals("Entrega Moto", o.category)
        assertEquals(1.12, RideEvaluator.evaluate(o, t)!!.perKm, 0.001)
        assertEquals(Verdict.MEDIUM, RideEvaluator.evaluate(o, t)!!.verdict)
    }

    @Test
    fun uberEnviosMoto() {
        val o = OfferParser.parse(
            "Envios Moto | R\$ 8,78 | 17 min (7.7 km) | Rua Exemplo E, 100 - Bairro Sul, " +
                "Cidade Exemplo - UF, 00000-000, Brasil | 4,95 (1600) | Verificado | Rodovia Exemplo, 500, Bairro Sul | Aceitar"
        )!!
        assertEquals(8.78, o.price, 0.001)
        assertEquals(7.7, o.totalKm, 0.001)
        assertEquals(17, o.totalMin)
        assertEquals(4.95, o.rating!!, 0.001)
        assertEquals("Envios Moto", o.category)
        assertEquals(1.14, RideEvaluator.evaluate(o, t)!!.perKm, 0.001)
    }

    @Test
    fun splitNodes() {
        val o = OfferParser.parse("R\$ 8,78 | 17 min | (7.7 km)")!!
        assertEquals(7.7, o.totalKm, 0.001)
    }

    @Test
    fun noa99Metros() {
        val o = OfferParser.parse(
            "Entrega Moto | R\$5,50 | Perfil Premium | 4,97 | 5 min (314 m) | " +
                "Rua Exemplo F, 30, Centro | 0 min (0 m) | " +
                "Rua Exemplo F, 30, Centro | Aceitar"
        )!!
        assertEquals(5.50, o.price, 0.001)
        assertEquals(0.314, o.totalKm, 0.001)
        assertEquals(5, o.totalMin)
        assertEquals(4.97, o.rating!!, 0.001)
        val ev = RideEvaluator.evaluate(o, t)!!
        assertEquals(17.52, ev.perKm, 0.01)
        assertEquals(Verdict.GOOD, ev.verdict)
    }

    @Test
    fun noOffer() {
        assertNull(OfferParser.parse("Ganhos de hoje R\$ 150,00 | Você está online"))
    }

    @Test
    fun boundaries() {
        fun v(price: Double) = RideEvaluator.evaluate(Offer(price, 10.0, 20, 1, null, null), t)!!.verdict
        assertEquals(Verdict.GOOD, v(15.0))
        assertEquals(Verdict.MEDIUM, v(14.9))
        assertEquals(Verdict.MEDIUM, v(10.0))
        assertEquals(Verdict.BAD, v(9.9))
    }

    @Test
    fun rejectsActiveInTripNavigation() {
        // Cenário anonimizado de navegação em andamento que causava card fantasma de R$ 28,85 sobre o GPS
        val inTrip = "Página inicial | R$ 28,85 | Pesquisar locais | 60 | LIMITE | Recursos de segurança | " +
            "Avenida Modelo A | Rua Modelo B | 70 m | Não é possível ficar offline | " +
            "Preferências | 6 min | 4,3 km | Retirando o item | Recomendado para você | Conteúdo | Cliente Exemplo | " +
            "Rua Modelo C, 100 - Bairro Centro | Cidade Exemplo - UF, 00000-000 | Item indicator | " +
            "Item | Envios Moto | Recebido | Ajuda e suporte | Ajuda e suporte | Registro de viagens"
        assertNull(OfferParser.parse(inTrip))
    }

    @Test
    fun rejectsSpeedometerNoise() {
        val speed = "Comércio Exemplo, Rua Modelo D, 200 - Bairro Centro, Cidade Exemplo - UF, 00000-000, Bra | 35 | km/h | R. Modelo D"
        assertNull(OfferParser.parse(speed))
    }

    @Test
    fun parsesOfferOnTopOfDashboard() {
        // Cenário anonimizado de oferta sobreposta ao painel inicial e saldo acumulado
        val line = "Página inicial | R$ 28,85 | Pesquisar locais | Recursos de segurança | Não é possível ficar offline | " +
            "Preferências | Procurando viagens | Recomendado para você | Conteúdo | Ganhe mais com a taxa semanal de 0%! | " +
            "Conclua uma viagem para ativar um passe de 24 horas por R$ 0 | Hoje, mais tarde | Veja as próximas promoções | " +
            "Ver tempo ao volante | Registro de viagens | Pacote | R$ 9,77 | 27 min (13.0 km) | Loja Exemplo A | " +
            "Confirmação do usuário | Foto da entrega | Rodovia Exemplo, 500, Bairro Norte, Cidade Exemplo | Aceitar"
        val o = OfferParser.parse(line)
        assertNotNull(o)
        assertEquals(9.77, o!!.price, 0.001)
        assertEquals(13.0, o.totalKm, 0.001)
        assertEquals(27, o.totalMin)
    }

    @Test
    fun parses99PopSeparatedPriceAndSlider() {
        val pop99 = "99Pop | R$ | 15,20 | 4 min (1,2 km) | Viagem 15 min (6,4 km) | " +
            "Rua Modelo E, 1200 - Centro | Rua Modelo F, 200 - Centro | Deslize para aceitar"
        val o = OfferParser.parse(pop99)
        assertNotNull(o)
        assertEquals(15.20, o!!.price, 0.001)
        assertEquals(7.6, o.totalKm, 0.001)
        assertEquals(19, o.totalMin)
        assertEquals("99Pop", o.category)
    }

    @Test
    fun parses99MotoTouchToAccept() {
        val moto99 = "99Moto | R$ 8,50 | Embarque a 3 min (1,0 km) | 8 min (3,5 km) | " +
            "Avenida Modelo Norte | Tocar para aceitar"
        val o = OfferParser.parse(moto99)
        assertNotNull(o)
        assertEquals(8.50, o!!.price, 0.001)
        assertEquals(4.5, o.totalKm, 0.001)
        assertEquals(11, o.totalMin)
        assertEquals("99Moto", o.category)
    }

    @Test
    fun parsesUberTripRadarSelecionarAndCombinarOverDashboard() {
        val radarSelecionar = "Página inicial | R$ 28,85 | Procurando viagens | Radar de viagens | " +
            "Comfort | R$ 27,98 | 25 min (12,9 km) | Selecionar"
        val o1 = OfferParser.parse(radarSelecionar)
        assertNotNull(o1)
        assertEquals(27.98, o1!!.price, 0.001)
        assertEquals(12.9, o1.totalKm, 0.001)
        assertEquals(25, o1.totalMin)
        assertEquals("Comfort", o1.category)

        val radarCombinar = "Página inicial | R$ 28,85 | Você está online | " +
            "UberX | R$ 14,50 | 12 min (5,2 km) | Combinar"
        val o2 = OfferParser.parse(radarCombinar)
        assertNotNull(o2)
        assertEquals(14.50, o2!!.price, 0.001)
        assertEquals(5.2, o2.totalKm, 0.001)
        assertEquals(12, o2.totalMin)
        assertEquals("UberX", o2.category)
    }

    @Test
    fun parsesQueuedUberOfferDuringActiveTripWithoutSummingCurrentLeg() {
        val queued = "Página inicial | R$ 28,85 | 6 min | 4,3 km | Retirando o item | " +
            "Cliente Exemplo | Envios Moto | Registro de viagens | " +
            "Pacote | R$ 9,77 | 27 min (13.0 km) | Loja Exemplo A | Aceitar"
        val o = OfferParser.parse(queued)
        assertNotNull(o)
        assertEquals(9.77, o!!.price, 0.001)
        assertEquals(13.0, o.totalKm, 0.001)
        assertEquals(27, o.totalMin)
        assertEquals("Pacote", o.category)
    }

    @Test
    fun parses99EntregaFoodWithSpeedometerAndNoAcceptText() {
        val line = "45 | km/h | Entrega Food | R$ 8,95 | 12 min (4,2 km) | Rua A | Rua B"
        val o = OfferParser.parse(line)
        assertNotNull(o)
        assertEquals(8.95, o!!.price, 0.001)
        assertEquals(4.2, o.totalKm, 0.001)
        assertEquals(12, o.totalMin)
        assertEquals("Entrega Food", o.category)
    }

    @Test
    fun parses99SeparatedNodesIgnoringSpeedometerKm() {
        val line = "45 km/h | 99Pop | R$ 15,20 | Embarque 3 min | Rua X | 1,2 km | Destino 10 min | Rua Y | 4,8 km"
        val o = OfferParser.parse(line)
        assertNotNull(o)
        assertEquals(15.20, o!!.price, 0.001)
        assertEquals(6.0, o.totalKm, 0.001)
        assertEquals(13, o.totalMin)
        assertEquals("99Pop", o.category)
    }

    @Test
    fun parsesZeroWidthSpaceAndDotDecimal() {
        val line = "99Moto | \u200BR$ 12.50 | 10 min • 5.0 km | Deslize para aceitar"
        val o = OfferParser.parse(line)
        assertNotNull(o)
        assertEquals(12.50, o!!.price, 0.001)
        assertEquals(5.0, o.totalKm, 0.001)
        assertEquals(10, o.totalMin)
        assertEquals("99Moto", o.category)
    }

    @Test
    fun rejects99SaldoAndRecompensasScreensFromRealLog() {
        val rewards = "Recompensas (5) | Ganhe até R$200 | +R$3/pedido. Mais 6 pedidos e ganhe +R$4/pedido | " +
            "Entrega Food | Termina às 22:00 | Aceitar corridas | Até + | R$4 | de recompensa por pedido | " +
            "home_daily_income_container | home_daily_income_amount | R$16,00 | Conectar"
        assertNull(OfferParser.parse(rewards))

        val saldo = "Saldo | Configurações | Você pode configurar o saque automático aqui | R$16,00 | Regras | " +
            "Motoristas com Conta99: Resgate para Conta99 em até 1 minuto | Resgatar | 26-11-2026 | " +
            "Transferência R$0,00 | Entrega Bicicleta/Moto | R$9,10 | 20:01 | " +
            "Selecione a identidade que deseja visualizar. Os dados dos ganhos da identidade selecionada serão exibidos. | Motorista"
        assertNull(OfferParser.parse(saldo))
    }

    @Test
    fun distanceOnlyOfferHasZeroMinutesAndNullPerHour() {
        val o = OfferParser.parse("99Entrega | R$ 9,50 | 3,8 km | Aceitar")
        assertNotNull(o)
        assertEquals(9.50, o!!.price, 0.001)
        assertEquals(3.8, o.totalKm, 0.001)
        assertEquals(0, o.totalMin)
        val ev = RideEvaluator.evaluate(o, t)!!
        assertEquals(2.50, ev.perKm, 0.001)
        assertNull(ev.perHour)
        assertEquals(Verdict.GOOD, ev.verdict)
    }

    @Test
    fun parsesHoursWithoutMinutesAndConnectorText() {
        val hoursOnly = OfferParser.parse("Comfort | R$ 85,00 | 1 h (40 km) | Aceitar")
        assertNotNull(hoursOnly)
        assertEquals(85.00, hoursOnly!!.price, 0.001)
        assertEquals(40.0, hoursOnly.totalKm, 0.001)
        assertEquals(60, hoursOnly.totalMin)

        val connector = OfferParser.parse("99Pop | R$ 16,00 | 15 min de viagem (6,4 km) | Aceitar")
        assertNotNull(connector)
        assertEquals(16.00, connector!!.price, 0.001)
        assertEquals(6.4, connector.totalKm, 0.001)
        assertEquals(15, connector.totalMin)
    }

    @Test
    fun rejectsActiveTripPickupNavigationWithBalance() {
        val activePickup = "Página inicial | R$ 40,57 | Pesquisar locais | 80 | LIMITE | Recursos de segurança | " +
            "Avenida Modelo Leste | Rua Modelo G | 1.5 km | Não é possível ficar offline | " +
            "Preferências | 4 min | 2,5 km | Previsão de chegada: 10:26 PM | Recomendado para você | Conteúdo | " +
            "Loja Exemplo B | Retirar encomenda no balcao da loja | Retirar 1 pedido | Começar | Registro de viagens"
        assertNull(OfferParser.parse(activePickup))
    }

    @Test
    fun standalonePriceDoesNotConfuseRatingWithPrice() {
        val withoutPriceOnlyRating = "Envios Moto | 37 min (21.5 km) | 4,94 (356) | Aceitar"
        assertNull(OfferParser.parse(withoutPriceOnlyRating))

        val withStandalonePriceAndRating = "Envios Moto | 19,71 | 37 min (21.5 km) | 4,94 (356) | Aceitar"
        val o = OfferParser.parse(withStandalonePriceAndRating)
        assertNotNull(o)
        assertEquals(19.71, o!!.price, 0.001)
        assertEquals(4.94, o.rating!!, 0.001)
    }

    @Test
    fun parsesRealDec08UberEnviosMotoScreenshot() {
        val offerScreen = "Envios Moto | R\$ 19,43 | 31 min (19.0 km) | " +
            "Rua Exemplo A, 100 - Centro, Cidade Exemplo - UF, 00000-000, Brasil | " +
            "5,00 (17) | Verificado | Estrada Exemplo, s/n, Bairro Rural, Cidade Exemplo B | Aceitar"
        val o = OfferParser.parse(offerScreen)
        assertNotNull(o)
        assertEquals(19.43, o!!.price, 0.001)
        assertEquals(19.0, o.totalKm, 0.001)
        assertEquals(31, o.totalMin)
        assertEquals(5.0, o.rating!!, 0.001)
        assertEquals("Envios Moto", o.category)
        val ev = RideEvaluator.evaluate(o, t)!!
        assertEquals(1.02, ev.perKm, 0.001)
        assertEquals(Verdict.MEDIUM, ev.verdict)
    }

    @Test
    fun rejectsRealDec08App99AbasteceRandomScreen() {
        val abasteceScreen = "99Abastece | Etanol | Corridas de moto | Corridas esta semana 7/75 | 1 | 25 | 45 | 75 | " +
            "Faça mais corridas esta semana para um desconto maior na próxima | " +
            "Relevância | Preço | Distância | Favoritos | Máx. 12% OFF acaba em 1 d 10 h 40 m | " +
            "Melhor preço em 3km | Posto Alfa - Bairro Sul | 4.9 | R\$ 4,67 | 4,5% OFF | " +
            "Desafio de corrida | R\$4,89 | AVENIDA EXEMPLO 100 | 2km | " +
            "Posto Beta - Centro | 4.8 | R\$ | 4,26 | 14 código(s) | Gerar código"
        assertNull(OfferParser.parse(abasteceScreen))
    }

    @Test
    fun rejectsCorcerOwnOverlayCardAndRandomApps() {
        val corcerOverlay = "● RUIM | Moto · 31 min · 19,0 km | R\$/KM 1,02 | R\$/HORA 38 | NOTA 5,00 | VALOR R\$ 19,43"
        assertNull(OfferParser.parse(corcerOverlay))

        val socialApp = "Pedidos de contato | Contato Exemplo | oi · 1 h | Spam | Excluir tudo"
        assertNull(OfferParser.parse(socialApp))

        val countdownNoise = "Promoção acaba em 1 d 10 h 40 m | R\$ 15,00 | Café Centro"
        assertNull(OfferParser.parse(countdownNoise))
    }

    @Test
    fun parsesOcrCurrencyTypoRS() {
        val ocrOffer = "Envios Moto | RS 19,43 | 31 min (19.0 km) | Aceitar"
        val o = OfferParser.parse(ocrOffer)
        assertNotNull(o)
        assertEquals(19.43, o!!.price, 0.001)

        val addressWithRsNoPrice = "Envios Moto | Cidade Exemplo - RS | 12,00 | Aceitar"
        assertNull(OfferParser.parse(addressWithRsNoPrice))
    }

    @Test
    fun parses99CardWithLongRideBonusIncludedAndTripsRating() {
        val card99 = "Dinheiro | R$27,90 | 1,5x | R$1,91/km | R$1,33 por corrida longa incl. | " +
            "5,00 · 37 corridas | Perfil Essencial | 7 min (2,3 km) | Rua Modelo A, 113, Bairro A | " +
            "18 min (12,3 km) | Avenida Modelo B, 457, Cidade Exemplo"
        val o = OfferParser.parse(card99)
        assertNotNull(o)
        assertEquals(27.90, o!!.price, 0.001)
        assertEquals(14.6, o.totalKm, 0.001)
        assertEquals(25, o.totalMin)
        assertEquals(5.0, o.rating!!, 0.001)
        val ev = RideEvaluator.evaluate(o, t)!!
        assertEquals(1.91, ev.perKm, 0.001)
        assertEquals(Verdict.GOOD, ev.verdict)
    }

    @Test
    fun parses99CardWhenLongRideBonusIsSplitByPipe() {
        val card99Split = "Dinheiro | R$27,90 | 1,5x | R$1,91/km | R$1,33 | por corrida longa incl. | " +
            "5,00 | 37 corridas | Perfil Essencial | 7 min (2,3 km) | Rua Modelo A, 113, Bairro A | " +
            "18 min (12,3 km) | Avenida Modelo B, 457, Cidade Exemplo"
        val o = OfferParser.parse(card99Split)
        assertNotNull(o)
        assertEquals(27.90, o!!.price, 0.001)
        assertEquals(14.6, o.totalKm, 0.001)
        assertEquals(25, o.totalMin)
        assertEquals(5.0, o.rating!!, 0.001)
    }
}
