package br.com.corridaboa

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * Tela principal do Corcer contendo as abas Copiloto (OCR offline), Finanças e Relatórios.
 */
class MainActivity : Activity() {
    companion object {
        private const val REQUEST_CODE_CSV = 2002
        private const val REQUEST_CODE_MEDIA_PROJECTION = 2003
        private const val REQUEST_CODE_NOTIF = 2004
        private const val CURRENT_TERMS_VERSION = 1
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var statusText: TextView
    private lateinit var statusBadge: TextView
    private lateinit var toggleMasterBtn: TextView
    private lateinit var goodEt: EditText
    private lateinit var mediumEt: EditText
    private lateinit var topEt: EditText
    private lateinit var debugSw: Switch
    private lateinit var diag: TextView
    private lateinit var settings: Settings
    private lateinit var dbHelper: FinanceDbHelper
    private lateinit var financeView: FinanceView
    private lateinit var reportsView: ReportsView

    private var previewOverlay: OverlayManager? = null
    private val previewHideRunnable = Runnable { previewOverlay?.hide() }

    // Paleta Dark Purple Neumorphic
    private val bgDark = Color.parseColor("#0F0D22")
    private val surfaceDark = Color.parseColor("#181534")
    private val surfaceCard = Color.parseColor("#201C46")
    private val purplePrimary = Color.parseColor("#8B5CF6")
    private val purpleLight = Color.parseColor("#A78BFA")
    private val greenActive = Color.parseColor("#10B981")
    private val redInactive = Color.parseColor("#EF4444")
    private val textMuted = Color.parseColor("#94A3B8")

    /**
     * Inicializa componentes visuais, banco local, controle do serviço OCR e barra de navegação inferior.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        dbHelper = FinanceDbHelper(this)
        financeView = FinanceView(this, dbHelper, {
            reportsView.refresh()
        }, {
            openCsvPicker()
        })
        reportsView = ReportsView(this, dbHelper)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
            setPadding(dp(18), dp(24), dp(18), dp(32))
        }

        // Top App Bar com Logo e Nome
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }

        val logoView = ImageView(this).apply {
            contentDescription = "Logo do aplicativo Corcer"
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply {
                setMargins(0, 0, dp(14), 0)
            }
            try {
                setImageResource(R.drawable.ic_corcer_logo)
            } catch (_: Throwable) {
                setImageResource(R.mipmap.ic_launcher)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(27).toFloat()
                setStroke(dp(2), purplePrimary)
            }
        }
        topBar.addView(logoView)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(this).apply {
            text = "Corcer"
            textSize = 28f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        })
        titleCol.addView(TextView(this).apply {
            text = "Copiloto Offline (OCR) • Uber & 99"
            textSize = 13f
            setTextColor(purpleLight)
        })
        topBar.addView(titleCol)
        root.addView(topBar)

        // Botão Master Iniciar / Parar Copiloto OCR
        toggleMasterBtn = TextView(this).apply {
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(14), dp(16), dp(14))
            textSize = 16f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setOnClickListener { onMasterToggleClicked() }
        }
        updateMasterBtn()
        root.addView(toggleMasterBtn)

        // Card de Status das Permissões e Captura OCR
        val statusCard = createCardLayout()
        val statusHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusHeader.addView(TextView(this).apply {
            text = "Status do Sistema"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        statusBadge = TextView(this).apply {
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        statusHeader.addView(statusBadge)
        statusCard.addView(statusHeader)

        statusText = TextView(this).apply {
            setTextColor(textMuted)
            textSize = 13f
            setPadding(0, dp(8), 0, dp(4))
        }
        statusCard.addView(statusText)

        statusCard.addView(TextView(this).apply {
            text = "Modo 100% offline sem Acessibilidade. Ao iniciar, escolha 'Tela inteira' para monitorar Uber e 99 juntos."
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 11f
            setPadding(0, 0, 0, dp(10))
        })

        statusCard.addView(styledBtn("🪟 1. Sobreposição de Tela (Permitir)") {
            openOverlayPermissionSettings()
        })
        statusCard.addView(styledBtn("🔋 2. Bateria Sem Restrições (Não Fechar)") {
            try {
                startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {
                toast("Abra Configurações > Bateria")
            }
        })
        statusCard.addView(styledBtn("🏦 Modo Banco (Parar OCR / Abrir Ajustes)") {
            onBankingModeClicked()
        })
        root.addView(statusCard)

        // Card de Metas e Valores
        val metasCard = createCardLayout()
        metasCard.addView(TextView(this).apply {
            text = "Configuração de Ganhos"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })

        metasCard.addView(inputLabel("Meta R$/km para BOA (Verde)"))
        goodEt = styledInputField(fmt(settings.goodMin))
        metasCard.addView(goodEt)

        metasCard.addView(inputLabel("Meta R$/km para MÉDIA (Amarelo / abaixo é Vermelho)"))
        mediumEt = styledInputField(fmt(settings.mediumMin))
        metasCard.addView(mediumEt)

        metasCard.addView(inputLabel("Posição do Cartão no topo (dp)"))
        topEt = styledInputField(settings.topOffsetDp.toString())
        metasCard.addView(topEt)

        debugSw = Switch(this).apply {
            text = "Gravar Log de Depuração"
            setTextColor(Color.WHITE)
            isChecked = settings.debug
            setPadding(0, dp(10), 0, dp(4))
            setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    toast("Aviso: debug.txt grava textos visíveis da tela apenas localmente neste aparelho.")
                }
            }
        }
        metasCard.addView(debugSw)

        metasCard.addView(styledBtn("💾 Salvar Configurações", true) { save() })
        metasCard.addView(styledBtn("✨ Testar Janela Flutuante") { showDemoPreview() })
        root.addView(metasCard)

        // Card de Diagnóstico
        val diagCard = createCardLayout()
        diagCard.addView(TextView(this).apply {
            text = "Diagnóstico em Tempo Real"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        diag = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, dp(8), 0, dp(8))
        }
        diagCard.addView(diag)
        diagCard.addView(styledBtn("🔄 Atualizar Diagnóstico") {
            updateStatus()
            updateMasterBtn()
            diag.text = diagText()
        })
        diagCard.addView(styledBtn("📤 Compartilhar Log de Depuração") { shareLog() })
        root.addView(diagCard)

        // Card de Privacidade, Termos e Exclusão de Dados (LGPD)
        val legalCard = createCardLayout()
        legalCard.addView(TextView(this).apply {
            text = "Privacidade & Legal"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        legalCard.addView(TextView(this).apply {
            text = "Corcer v2.1 • Licença MIT • 100% offline, sem permissão INTERNET. Sem vínculo com Uber ou 99."
            setTextColor(textMuted)
            textSize = 12f
            setPadding(0, dp(6), 0, dp(4))
        })
        legalCard.addView(styledBtn("📄 Sobre, Termos e Privacidade") {
            showTermsConsentDialog(requireAccept = false)
        })
        legalCard.addView(styledBtn("🗑️ Apagar Todos os Dados") {
            confirmWipeAllData()
        })
        root.addView(legalCard)

        val copilotoView = ScrollView(this).apply {
            setBackgroundColor(bgDark)
            isFillViewport = true
            addView(root)
        }
        val finView = financeView.createView().apply { visibility = View.GONE }
        val repView = reportsView.createView().apply { visibility = View.GONE }

        val contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(copilotoView)
            addView(finView)
            addView(repView)
        }

        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#15132B"))
            setPadding(dp(12), dp(8), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val navItems = listOf(
            Triple("⚡ Copiloto", copilotoView, 0),
            Triple("💰 Finanças", finView, 1),
            Triple("📊 Relatórios", repView, 2)
        )
        val tabButtons = ArrayList<TextView>()

        /** Alterna a aba visível (Copiloto, Finanças ou Relatórios) e atualiza seus dados. */
        fun selectTab(index: Int) {
            for (i in navItems.indices) {
                val isSel = i == index
                navItems[i].second.visibility = if (isSel) View.VISIBLE else View.GONE
                tabButtons[i].setTextColor(if (isSel) Color.WHITE else textMuted)
                tabButtons[i].background = if (isSel) {
                    GradientDrawable().apply {
                        setColor(purplePrimary)
                        cornerRadius = dp(14).toFloat()
                    }
                } else null
            }
            if (index == 1) financeView.refresh()
            if (index == 2) reportsView.refresh()
        }

        for (i in navItems.indices) {
            val (label, _, idx) = navItems[i]
            val btn = TextView(this).apply {
                text = label
                contentDescription = "Aba $label"
                isClickable = true
                isFocusable = true
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) setMargins(dp(6), 0, 0, 0)
                }
                setOnClickListener { selectTab(idx) }
            }
            tabButtons.add(btn)
            bottomNav.addView(btn)
        }
        selectTab(0)

        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
            addView(contentContainer)
            addView(bottomNav)
        }

        setContentView(mainLayout)

        if (settings.termsAcceptedVersion < CURRENT_TERMS_VERSION) {
            showTermsConsentDialog(requireAccept = true)
        }
    }

    /**
     * Atualiza indicadores de permissão, estado do serviço OCR e abas financeiras sempre que a Activity volta ao foco.
     */
    override fun onResume() {
        super.onResume()
        updateStatus()
        updateMasterBtn()
        diag.text = diagText()
        if (::financeView.isInitialized) financeView.refresh()
        if (::reportsView.isInitialized) reportsView.refresh()
    }

    /**
     * Libera handlers pendentes, oculta cartão de pré-visualização e fecha a conexão SQLite ao destruir a Activity.
     */
    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        previewOverlay?.hide()
        previewOverlay = null
        if (::dbHelper.isInitialized) dbHelper.close()
        super.onDestroy()
    }

    /**
     * Alterna o estado do Copiloto OCR: para imediatamente se ativo ou inicia o fluxo de permissões e MediaProjection.
     */
    private fun onMasterToggleClicked() {
        if (ScreenOcrService.isRunning) {
            settings.appEnabled = false
            ScreenOcrService.stopService(this)
            toast("Copiloto OCR parado.")
            updateMasterBtn()
            mainHandler.postDelayed({
                updateStatus()
                updateMasterBtn()
                diag.text = diagText()
            }, 400L)
            return
        }

        if (settings.termsAcceptedVersion < CURRENT_TERMS_VERSION) {
            showTermsConsentDialog(requireAccept = true)
            return
        }

        if (!AndroidSettings.canDrawOverlays(this)) {
            toast("Ative 'Sobrepor a outros apps' antes de iniciar.")
            openOverlayPermissionSettings()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_CODE_NOTIF)
            return
        }

        launchMediaProjectionPrompt()
    }

    /**
     * Abre a tela de permissão "Sobrepor a outros apps" diretamente para o pacote do Corcer.
     */
    private fun openOverlayPermissionSettings() {
        try {
            startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: Throwable) {
            toast("Abra Configurações > Apps > Corcer > Sobrepor a outros apps")
        }
    }

    /**
     * Exibe o diálogo nativo do Android autorizando a captura visual local via [MediaProjectionManager].
     */
    private fun launchMediaProjectionPrompt() {
        try {
            val pm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(pm.createScreenCaptureIntent(), REQUEST_CODE_MEDIA_PROJECTION)
        } catch (t: Throwable) {
            toast("Não foi possível solicitar captura de tela: ${t.message}")
        }
    }

    /**
     * Interrompe imediatamente qualquer captura OCR em execução antes de abrir bancos como o Banco Inter.
     */
    private fun onBankingModeClicked() {
        if (ScreenOcrService.isRunning) {
            settings.appEnabled = false
            ScreenOcrService.stopService(this)
            toast("OCR parado. Nenhuma Acessibilidade está ativa neste app.")
            mainHandler.postDelayed({
                updateStatus()
                updateMasterBtn()
                diag.text = diagText()
            }, 400L)
        } else {
            toast("OCR já parado e sem Acessibilidade instalada. Abrindo ajustes de Sobreposição...")
            openOverlayPermissionSettings()
        }
    }

    /**
     * Atualiza visualmente o botão principal de acordo com o estado ativo ou parado do [ScreenOcrService].
     */
    private fun updateMasterBtn() {
        val active = ScreenOcrService.isRunning && settings.appEnabled
        toggleMasterBtn.text = if (active) {
            "⏹ PARAR COPILOTO (OCR ATIVO)"
        } else {
            "▶ INICIAR COPILOTO (OCR OFFLINE)"
        }
        toggleMasterBtn.contentDescription = toggleMasterBtn.text
        toggleMasterBtn.setTextColor(Color.WHITE)
        toggleMasterBtn.background = GradientDrawable().apply {
            setColor(if (active) greenActive else purplePrimary)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), if (active) Color.parseColor("#6EE7B7") else purpleLight)
        }
    }

    /**
     * Atualiza o selo e o texto resumido de permissões (OCR ativo, Sobreposição e Bateria sem restrições).
     */
    private fun updateStatus() {
        val overlayOn = AndroidSettings.canDrawOverlays(this)
        val ocrOn = ScreenOcrService.isRunning
        val batOn = isBatteryOptimizedIgnored()
        val ocrLabel = if (ocrOn) "Ativo ✅" else "Parado ⏸️"
        val overlayLabel = if (overlayOn) "Permitida ✅" else "Pendente ❌"
        val batLabel = if (batOn) "Ilimitada ✅" else "Restrita ⚠️"

        if (ocrOn && overlayOn) {
            statusBadge.text = "100% ATIVO"
            statusBadge.setTextColor(greenActive)
            statusBadge.background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = dp(6).toFloat()
            }
        } else if (overlayOn) {
            statusBadge.text = "PRONTO"
            statusBadge.setTextColor(Color.parseColor("#FBBF24"))
            statusBadge.background = GradientDrawable().apply {
                setColor(Color.parseColor("#422006"))
                cornerRadius = dp(6).toFloat()
            }
        } else {
            statusBadge.text = "PENDENTE"
            statusBadge.setTextColor(redInactive)
            statusBadge.background = GradientDrawable().apply {
                setColor(Color.parseColor("#450A0A"))
                cornerRadius = dp(6).toFloat()
            }
        }
        statusText.text = "OCR: $ocrLabel | Sobreposição: $overlayLabel | Bateria: $batLabel"
    }

    /**
     * Verifica se o Corcer está isento das restrições de otimização de bateria do Android.
     */
    private fun isBatteryOptimizedIgnored(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(packageName) ?: false
    }

    /**
     * Monta o texto consolidado exibido no card de Diagnóstico em Tempo Real.
     */
    private fun diagText(): String = settings.stats + "\n\nÚltimo texto OCR:\n" + settings.lastOcrPreview

    /**
     * Valida os campos de meta e altura do cartão antes de persistir em [Settings].
     */
    private fun save() {
        val good = DecimalParser.parse(goodEt.text.toString())
        val medium = DecimalParser.parse(mediumEt.text.toString())
        val top = topEt.text.toString().trim().toIntOrNull()

        if (good == null || good <= 0.0) {
            toast("Informe uma meta BOA válida maior que 0.")
            return
        }
        if (medium == null || medium < 0.0 || good < medium) {
            toast("A meta MÉDIA deve ser >= 0 e menor ou igual à meta BOA.")
            return
        }
        if (top == null || top !in 0..800) {
            toast("A posição no topo deve estar entre 0 e 800 dp.")
            return
        }

        settings.goodMin = DecimalParser.roundCents(good)
        settings.mediumMin = DecimalParser.roundCents(medium)
        settings.topOffsetDp = top
        settings.debug = debugSw.isChecked
        toast("Configurações salvas!")
    }

    /**
     * Exibe um exemplo do cartão flutuante (overlay real por 6s se autorizado, ou prévia segura em Dialog).
     */
    private fun showDemoPreview() {
        save()
        val offer = Offer(27.98, 12.9, 25, 2, 5.0, "Comfort")
        val ev = RideEvaluator.evaluate(offer, settings.thresholds()) ?: return
        if (AndroidSettings.canDrawOverlays(this)) {
            val mgr = previewOverlay ?: OverlayManager(this).also { previewOverlay = it }
            mainHandler.removeCallbacks(previewHideRunnable)
            if (mgr.show(ev, settings.topOffsetDp)) {
                mainHandler.postDelayed(previewHideRunnable, 6_000L)
                toast("Cartão flutuante exibido no topo por 6 segundos!")
                return
            }
        }
        val preview = OverlayManager(this).buildPreviewCard(ev)
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dlg.setContentView(preview)
        dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dlg.show()
        toast("Prévia interna. Permita 'Sobrepor a outros apps' para mostrar sobre Uber/99.")
    }

    /**
     * Compartilha o arquivo privado `debug.txt` via [FileProvider] caso tenha sido gerado.
     */
    private fun shareLog() {
        val f = File(getExternalFilesDir(null), "debug.txt")
        if (!f.exists()) {
            toast("Nenhum log encontrado ainda (ative 'Gravar Log de Depuração').")
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(i, "Compartilhar Log Corcer"))
    }

    /**
     * Cria um container retangular estilizado no padrão Dark Purple Neumorphic para seções da tela Copiloto.
     */
    private fun createCardLayout() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(surfaceDark)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#2D2856"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, dp(14), 0, 0)
        }
    }

    /**
     * Exibe o resumo de Termos de Uso, Política de Privacidade (LGPD), independência Uber/99 e SDKs de terceiros.
     *
     * @param requireAccept Quando `true`, exige aceite explícito antes do primeiro uso e impede fechamento externo.
     */
    private fun showTermsConsentDialog(requireAccept: Boolean) {
        val message = "Corcer v2.1 — Open Source (MIT License)\n\n" +
            "• Independência: sem vínculo, afiliação ou endosso da Uber Technologies Inc. ou da 99 Tecnologia Ltda. (DiDi).\n" +
            "• Privacidade (LGPD): operação 100% offline, sem permissão INTERNET. A captura de tela é analisada apenas na memória RAM via Google ML Kit embarcado e descartada logo em seguida.\n" +
            "• Finalidade: R$/km e R$/hora são estimativas auxiliares. Confira sempre os valores na plataforma antes de aceitar uma corrida.\n" +
            "• Público-alvo: exclusivo para motoristas maiores de 18 anos habilitados.\n" +
            "• SDKs: AndroidX Core KTX (Apache-2.0) e Google ML Kit Text Recognition 16.0.1 (offline).\n" +
            "• Exclusão: você pode apagar todos os dados locais a qualquer momento no cartão \"Privacidade & Legal\"."

        val builder = AlertDialog.Builder(this)
            .setTitle(if (requireAccept) "Termos de Uso e Privacidade" else "Sobre, Termos e Privacidade")
            .setMessage(message)

        if (requireAccept) {
            builder.setCancelable(false)
                .setPositiveButton("Li e concordo") { _, _ ->
                    settings.termsAcceptedVersion = CURRENT_TERMS_VERSION
                }
        } else {
            builder.setPositiveButton("Fechar", null)
        }
        builder.show()
    }

    /**
     * Solicita confirmação dupla antes de excluir permanentemente banco financeiro, preferências e log local.
     */
    private fun confirmWipeAllData() {
        AlertDialog.Builder(this)
            .setTitle("Apagar Todos os Dados?")
            .setMessage(
                "Esta ação é irreversível e vai:\n" +
                    "• Parar o serviço OCR (se estiver ativo);\n" +
                    "• Apagar todos os lançamentos financeiros (SQLite);\n" +
                    "• Excluir o arquivo debug.txt (se existir);\n" +
                    "• Restaurar metas e preferências padrão."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar tudo") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Confirmação final")
                    .setMessage("Tem certeza de que deseja remover permanentemente todos os seus dados locais?")
                    .setNegativeButton("Voltar", null)
                    .setPositiveButton("Confirmar exclusão") { _, _ ->
                        wipeAllUserData()
                    }
                    .show()
            }
            .show()
    }

    /**
     * Executa a limpeza completa dos dados locais (LGPD): para OCR, limpa SQLite, remove log e zera preferências.
     */
    private fun wipeAllUserData() {
        if (ScreenOcrService.isRunning) {
            ScreenOcrService.stopService(this)
        }
        mainHandler.removeCallbacks(previewHideRunnable)
        previewOverlay?.hide()

        dbHelper.deleteAllRecords()
        try {
            val logFile = File(getExternalFilesDir(null), "debug.txt")
            if (logFile.exists()) logFile.delete()
        } catch (_: Exception) {
        }
        settings.clearAll()

        goodEt.setText(fmt(settings.goodMin))
        mediumEt.setText(fmt(settings.mediumMin))
        topEt.setText(settings.topOffsetDp.toString())
        debugSw.isChecked = settings.debug
        diag.text = diagText()
        financeView.refresh()
        reportsView.refresh()
        updateStatus()
        updateMasterBtn()
        toast("Todos os dados locais foram apagados.")
    }

    /**
     * Cria um botão estilizado full-width (roxo primário ou cartão secundário) com callback de clique e suporte a foco/acessibilidade.
     */
    private fun styledBtn(label: String, isPrimary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label
        contentDescription = label
        isClickable = true
        isFocusable = true
        textSize = 14f
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = GradientDrawable().apply {
            setColor(if (isPrimary) purplePrimary else surfaceCard)
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), if (isPrimary) purpleLight else Color.parseColor("#383268"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, dp(8), 0, 0)
        }
        setOnClickListener { onClick() }
    }

    /**
     * Abre o seletor nativo de arquivos para importação de relatório CSV da Uber.
     */
    private fun openCsvPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/csv"))
        }
        try {
            startActivityForResult(Intent.createChooser(intent, "Selecione o relatório CSV da Uber"), REQUEST_CODE_CSV)
        } catch (_: Exception) {
            toast("Nenhum gerenciador de arquivos encontrado.")
        }
    }

    /**
     * Prossegue com o pedido de captura de tela logo após a resposta da permissão de notificação (Android 13+).
     */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_NOTIF) {
            launchMediaProjectionPrompt()
        }
    }

    /**
     * Trata o retorno da seleção de CSV e da autorização do diálogo de captura `MediaProjection`.
     */
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_CSV && resultCode == RESULT_OK) {
            data?.data?.let { processCsv(it) }
        } else if (requestCode == REQUEST_CODE_MEDIA_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                settings.appEnabled = true
                val serviceIntent = Intent(this, ScreenOcrService::class.java).apply {
                    action = ScreenOcrService.ACTION_START
                    putExtra(ScreenOcrService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenOcrService.EXTRA_RESULT_DATA, data)
                }
                ContextCompat.startForegroundService(this, serviceIntent)
                toast("Corcer OCR ativado! Abra Uber ou 99.")
                mainHandler.postDelayed({
                    updateStatus()
                    updateMasterBtn()
                    diag.text = diagText()
                }, 500L)
            } else {
                toast("Captura de tela cancelada.")
            }
        }
    }

    /**
     * Importa o arquivo CSV escolhido pelo motorista via [UberCsvImporter] e exibe resumo dos resultados.
     */
    private fun processCsv(uri: Uri) {
        try {
            val result = contentResolver.openInputStream(uri)?.use { stream ->
                UberCsvImporter.importStream(stream, dbHelper)
            }
            if (result == null) {
                toast("Não foi possível abrir o arquivo selecionado.")
                return
            }
            if (result.tripsCount > 0) {
                financeView.refresh()
                reportsView.refresh()
                val msg = "✅ Importação concluída com sucesso!\n\n" +
                    "• Viagens importadas: ${result.tripsCount}\n" +
                    "• Dias atualizados: ${result.daysCount}\n" +
                    "• Total Uber: R$ ${fmt(result.totalAmount)}\n" +
                    "• Período: ${result.minDate} até ${result.maxDate}"
                AlertDialog.Builder(this)
                    .setTitle("Ganhos Uber Importados")
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show()
            } else {
                toast("Nenhuma viagem identificada no arquivo CSV.")
            }
        } catch (e: Exception) {
            toast("Erro ao ler CSV: ${e.message}")
        }
    }

    /**
     * Cria campo numérico estilizado aceitando vírgula e ponto para configuração de metas e altura.
     */
    private fun styledInputField(initialVal: String) = EditText(this).apply {
        setText(initialVal)
        setTextColor(Color.WHITE)
        textSize = 16f
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        keyListener = DigitsKeyListener.getInstance("0123456789,.")
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#13112A"))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), Color.parseColor("#332E60"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, dp(4), 0, dp(8))
        }
    }

    /**
     * Cria rótulo discreto em cinza acima dos campos de entrada numérica.
     */
    private fun inputLabel(txt: String) = TextView(this).apply {
        text = txt
        setTextColor(textMuted)
        textSize = 12f
        setPadding(0, dp(4), 0, 0)
    }

    /** Formata valores numéricos em padrão brasileiro delegando para [DecimalParser.formatBr]. */
    private fun fmt(d: Double) = DecimalParser.formatBr(d)

    /** Exibe aviso rápido flutuante (`Toast`) na tela. */
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    /** Converte `dp` em pixels considerando a densidade da tela atual. */
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
