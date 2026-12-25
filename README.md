# Corcer (v2.1)

Copiloto **100% offline** para motoristas da **Uber** e da **99** no Android, combinando análise instantânea de rentabilidade por **R$/km** e **R$/hora** em cartão flutuante com **gestão financeira semanal/mensal** e **importação de CSV da Uber**.

> Projeto open-source independente, sem vínculo, afiliação ou endosso da Uber Technologies Inc. ou da 99 Tecnologia Ltda. (DiDi).

## Como funciona (Arquitetura v2.0)

- **Leitura visual offline (`MediaProjection` + Google ML Kit Text Recognition `16.0.1`):**
  - Substitui totalmente o antigo `AccessibilityService`, eliminando bloqueios de **Configurações Restritas** do Android 14 e falsos alertas em aplicativos bancários.
  - O modelo OCR de texto latino é embutido localmente e as permissões `INTERNET` e `ACCESS_NETWORK_STATE` são removidas explicitamente no `AndroidManifest.xml`.
  - A área retangular do próprio cartão flutuante é mascarada antes do reconhecimento para impedir auto-leitura.
- **Anti-falso-positivo:**
  - Bloqueio explícito para telas que não são ofertas de corrida (extratos, `99Abastece`, combustíveis, cupons, mensagens e a própria interface do Corcer).
  - Filtro contra cronômetros de promoção (`1 d 10 h 40 m`) e preços com moeda confundidos com nota do passageiro.
- **Gestão Financeira (SQLite local):**
  - Controle diário e semanal de ganhos (Uber e 99), abastecimento (litros, preço/litro, tipo de combustível), despesas extras e metas.
  - Relatórios semanais e mensais com lucro líquido real e média por dia trabalhado.
  - Importação atômica de extratos CSV do portal `drivers.uber.com`.

## Estrutura dos principais arquivos

Em `app/src/main/java/br/com/corridaboa/`:

| Arquivo | Responsabilidade |
| :--- | :--- |
| `MainActivity.kt` | Tela principal com abas Copiloto, Finanças e Relatórios, fluxo de permissões (`MediaProjection`, Sobreposição, Bateria) e botão **Modo Banco**. |
| `ScreenOcrService.kt` | Serviço em primeiro plano (`mediaProjection`) que captura quadros escalados, mascara o overlay, aplica hash de mudança e executa ML Kit OCR offline. |
| `OcrTextAssembler.kt` | Limpa, filtra linhas mascaradas e ordena caixas de texto OCR (cima→baixo, esquerda→direita) no formato `"A | B | C"`. |
| `OfferParser.kt` | Interpreta texto de tela, rejeita não-ofertas e extrai preço, trechos (km/min), nota e categoria. |
| `RideEvaluator.kt` | Calcula R$/km (arredondamento exato `HALF_UP`), R$/hora estimado e veredito (`GOOD` / `MEDIUM` / `BAD`). |
| `OverlayManager.kt` | Constrói e exibe o cartão flutuante (`TYPE_APPLICATION_OVERLAY`) e informa seus limites em pixels para a máscara anti-auto-leitura. |
| `FinanceDbHelper.kt` | Banco SQLite local (`corcer_finances.db`) com operações atômicas para registros diários. |
| `FinanceData.kt` | Modelos financeiros (`DailyRecord`, `WeekSummary`, `FuelType`) e `DateUtils` thread-safe baseado em `java.time`. |
| `FinanceView.kt` | Aba semanal de finanças com barra de progresso e edição por dia. |
| `ReportsView.kt` | Aba de relatórios semanais e mensais consolidados. |
| `DayEditDialog.kt` | Diálogo modal para lançamento de ganhos, combustível, despesas e meta diária com recálculo ao vivo. |
| `UberCsvImporter.kt` | Parser e importador transacional de relatórios CSV da Uber. |
| `DecimalParser.kt` | Utilitário centralizado para parsing, arredondamento e formatação decimal PT-BR/EN. |
| `Settings.kt` | Persistência de metas, altura do cartão, switch de debug (padrão `false`) e diagnóstico em `SharedPreferences`. |

## Regras de avaliação (padrão configurável)

- **BOA (Verde):** ≥ R$ 1,50/km
- **MÉDIA (Amarela):** R$ 1,00–1,49/km
- **RUIM (Vermelha):** < R$ 1,00/km
- **R$/km** = valor / (km de deslocamento + km da corrida)
- **R$/hora** = valor / (minutos totais / 60)

## Compilação e testes

### Pré-requisitos
- Android Studio ou JDK 17 + Android SDK (`compileSdk 34`, `minSdk 26`, `targetSdk 34`).

### Assinatura Release
Copie `keystore.properties.example` para `keystore.properties` e preencha com os dados do seu arquivo `.jks` local (tanto `*.jks` quanto `keystore.properties` estão ignorados pelo Git):

```bash
cp keystore.properties.example keystore.properties
```

### Comandos
```powershell
# Testes unitários JVM (53 testes)
.\gradlew.bat testDebugUnitTest --rerun-tasks

# Build Release assinado
.\gradlew.bat assembleRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease -x lintVitalRelease
```

## Privacidade, Termos e Licença

- **[LICENSE](LICENSE):** Código aberto distribuído sob a **MIT License**.
- **[PRIVACY.md](PRIVACY.md):** Política de Privacidade alinhada à LGPD (100% offline, sem `INTERNET`, processamento apenas em RAM e botão **Apagar Todos os Dados** no app).
- **[TERMS.md](TERMS.md):** Termos de Uso, aviso de independência (Uber/99), uso por maiores de 18 anos e isenção de garantia.
- **[NOTICE.md](NOTICE.md):** Auditoria das bibliotecas de terceiros (`androidx.core`, `Google ML Kit` offline) e ativos visuais.

## Privacidade dos testes instrumentados

Os arquivos PNG de captura de tela usados localmente em `app/src/androidTest/assets/` **são ignorados pelo `.gitignore`** (`app/src/androidTest/assets/*.png`) para não expor endereços pessoais no repositório.
Para rodar `connectedDebugAndroidTest` localmente, coloque suas próprias capturas em:
- `app/src/androidTest/assets/uber_envios_moto_offer.png`
- `app/src/androidTest/assets/app99_abastece_non_offer.png`
