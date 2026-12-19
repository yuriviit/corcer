package br.com.corridaboa

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Serviço em primeiro plano (`mediaProjection`) que lê ofertas diretamente dos pixels da tela via ML Kit OCR offline.
 *
 * Substitui completamente o antigo `AccessibilityService`, eliminando bloqueios de apps bancários (como Banco Inter)
 * e contornando limitações de árvore vazia (`accessibilityDataSensitive`) na Uber e telas opacas na 99 Motorista.
 */
class ScreenOcrService : Service() {

    companion object {
        const val ACTION_START = "br.com.corridaboa.action.START_OCR"
        const val ACTION_STOP = "br.com.corridaboa.action.STOP_OCR"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "corcer_ocr_channel"
        private const val NOTIF_ID = 1042
        private const val SCAN_INTERVAL_MS = 650L
        private const val FORCE_RESCAN_MS = 2_500L
        private const val AUTO_HIDE_MS = 25_000L
        private const val MISSES_TO_HIDE = 2
        private const val STATS_WRITE_INTERVAL_MS = 3_000L
        private const val MAX_CAPTURE_WIDTH = 720
        private const val MAX_LOG_BYTES = 500_000L

        /** Indica se a projeção e o reconhecedor OCR estão ativos no momento. */
        @Volatile
        var isRunning: Boolean = false
            private set

        /** Referência ativa do serviço em execução para controle rápido pela tela principal. */
        @Volatile
        var instance: ScreenOcrService? = null
            private set

        /**
         * Solicita o encerramento imediato do serviço de captura OCR a partir de qualquer contexto Android.
         */
        fun stopService(ctx: Context) {
            ctx.startService(Intent(ctx, ScreenOcrService::class.java).apply { action = ACTION_STOP })
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val maskPaint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private val isProcessingFrame = AtomicBoolean(false)

    private lateinit var overlay: OverlayManager
    private lateinit var settings: Settings
    private lateinit var powerManager: PowerManager
    private lateinit var textRecognizer: TextRecognizer

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var screenReceiverRegistered = false

    private var captureWidth = 0
    private var captureHeight = 0
    private var displayWidth = 0
    private var displayHeight = 0
    private var scaleX = 1f
    private var scaleY = 1f

    @Volatile
    private var lastFrameAttemptMs = 0L

    @Volatile
    private var lastOcrCompletedMs = 0L

    @Volatile
    private var lastFrameHash = 0L

    private var frameCount = 0
    private var ocrScanCount = 0
    private var lastStatsWriteMs = 0L
    private var lastSignature: String? = null
    private var consecutiveMisses = 0
    private var lastDump: String? = null
    private var lastDumpTime = 0L

    private val hideRunnable = Runnable {
        consecutiveMisses = 0
        lastSignature = null
        overlay.hide()
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        /** Chamado pelo Android se o usuário revogar o compartilhamento de tela ou o sistema encerrar a projeção. */
        override fun onStop() {
            mainHandler.post { stopProjectionAndSelf() }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        /** Pausa exibição quando a tela apaga e força nova análise ao acender. */
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> mainHandler.post {
                    mainHandler.removeCallbacks(hideRunnable)
                    lastSignature = null
                    consecutiveMisses = 0
                    overlay.hide()
                }
                Intent.ACTION_SCREEN_ON -> {
                    lastFrameHash = 0L
                    lastFrameAttemptMs = 0L
                }
            }
        }
    }

    /**
     * Inicializa dependências básicas do serviço (overlay, preferências, ML Kit offline e receptor de tela).
     */
    override fun onCreate() {
        super.onCreate()
        instance = this
        overlay = OverlayManager(this)
        settings = Settings(this)
        powerManager = getSystemService(POWER_SERVICE) as PowerManager
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        registerScreenReceiver()
    }

    /**
     * Gerencia os comandos de início (`ACTION_START`) e parada (`ACTION_STOP`) respeitando a ordem exigida pelo Android 14.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopProjectionAndSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (intent != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }
        } else {
            null
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            settings.stats = "Permissão de captura de tela não concedida."
            stopSelf()
            return START_NOT_STICKY
        }

        // Android 14 exige chamar startForeground(FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) ANTES de getMediaProjection.
        promoteToForeground()
        if (!startMediaProjection(resultCode, resultData)) {
            stopProjectionAndSelf()
        }
        return START_NOT_STICKY
    }

    /** Serviços locais não expõem binding externo. */
    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Libera recursos gráficos, projeção, reconhecedor OCR e oculta o cartão flutuante antes de encerrar.
     */
    override fun onDestroy() {
        isRunning = false
        instance = null
        mainHandler.removeCallbacks(hideRunnable)
        if (::overlay.isInitialized) overlay.hide()
        releaseProjectionResources()
        if (::textRecognizer.isInitialized) {
            try {
                textRecognizer.close()
            } catch (_: Exception) {
            }
        }
        unregisterScreenReceiverSafely()
        super.onDestroy()
    }

    /**
     * Cria o canal de notificação e promove o serviço para Foreground com tipo `mediaProjection`.
     */
    private fun promoteToForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Copiloto Corcer (OCR)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Leitura visual offline de ofertas sem serviço de acessibilidade"
        }
        manager?.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Usa PendingIntent.getService para evitar startForegroundService em ação de parada.
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenOcrService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.ocr_notification_title))
            .setContentText(getString(R.string.ocr_notification_text))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Parar", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    /**
     * Inicializa a sessão de [MediaProjection], calcula escala reduzida e anexa o [VirtualDisplay] ao [ImageReader].
     */
    private fun startMediaProjection(resultCode: Int, resultData: Intent): Boolean {
        releaseProjectionResources()

        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (e: Exception) {
            settings.stats = "Falha ao iniciar captura: ${e.javaClass.simpleName}: ${e.message}"
            return false
        }
        if (projection == null) {
            settings.stats = "Sistema retornou MediaProjection nula."
            return false
        }

        val (realW, realH, densityDpi) = resolveDisplayMetrics()
        displayWidth = realW
        displayHeight = realH
        // Reduz resolução em 50% (limitada a 720px de largura) e força dimensões pares para eficiência de OCR/GPU.
        val factor = minOf(0.5f, MAX_CAPTURE_WIDTH.toFloat() / realW.toFloat())
        captureWidth = ((realW * factor).toInt().coerceAtLeast(2) / 2) * 2
        captureHeight = ((realH * factor).toInt().coerceAtLeast(2) / 2) * 2
        scaleX = captureWidth.toFloat() / realW.toFloat()
        scaleY = captureHeight.toFloat() / realH.toFloat()

        val thread = HandlerThread("CorcerOcrWorker").apply { start() }
        val wHandler = Handler(thread.looper)
        workerThread = thread
        workerHandler = wHandler

        return try {
            // Registra o callback antes de criar o VirtualDisplay (obrigatório no Android 14).
            projection.registerCallback(projectionCallback, mainHandler)
            val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ r -> onImageAvailable(r) }, wHandler)

            val vDisplay = projection.createVirtualDisplay(
                "CorcerOcrDisplay",
                captureWidth,
                captureHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                wHandler
            )

            mediaProjection = projection
            imageReader = reader
            virtualDisplay = vDisplay
            isRunning = true
            lastFrameHash = 0L
            lastFrameAttemptMs = 0L
            settings.stats = "OCR ativo em segundo plano (${captureWidth}x${captureHeight} px). Aguardando ofertas..."
            true
        } catch (e: Exception) {
            settings.stats = "Erro ao criar VirtualDisplay: ${e.javaClass.simpleName}: ${e.message}"
            try {
                projection.stop()
            } catch (_: Exception) {
            }
            false
        }
    }

    /**
     * Resolve largura física, altura física e densidade em DPI compatível com Android 8 até Android 14+.
     */
    private fun resolveDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val densityDpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(2), bounds.height().coerceAtLeast(2), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(2), metrics.heightPixels.coerceAtLeast(2), metrics.densityDpi)
        }
    }

    /**
     * Callback disparado na thread worker quando um novo quadro chega ao [ImageReader].
     *
     * Aplica throttling, pausa quando o app está pausado ou tela apagada, mascara o próprio cartão do Corcer,
     * descarta quadros idênticos por amostragem de hash e envia o bitmap para reconhecimento offline no ML Kit.
     */
    private fun onImageAvailable(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            if (!isRunning || !settings.appEnabled || !powerManager.isInteractive) {
                if (!settings.appEnabled && overlay.isShowing) {
                    mainHandler.post { overlay.hide() }
                }
                return
            }

            val now = System.currentTimeMillis()
            if (now - lastFrameAttemptMs < SCAN_INTERVAL_MS) return
            if (!isProcessingFrame.compareAndSet(false, true)) return
            lastFrameAttemptMs = now
            frameCount++

            val bitmap = rgbaImageToBitmap(image)
            if (bitmap == null) {
                isProcessingFrame.set(false)
                return
            }

            // Mascara o próprio card flutuante para impedir auto-leitura e manter frameHash estável.
            val scaledMask = computeScaledMaskRect()
            if (scaledMask != null) {
                Canvas(bitmap).drawRect(
                    scaledMask[0].toFloat(),
                    scaledMask[1].toFloat(),
                    scaledMask[2].toFloat(),
                    scaledMask[3].toFloat(),
                    maskPaint
                )
            }

            val hash = computeSampledFrameHash(bitmap)
            if (hash == lastFrameHash && now - lastOcrCompletedMs < FORCE_RESCAN_MS) {
                if (!bitmap.isRecycled) bitmap.recycle()
                isProcessingFrame.set(false)
                return
            }
            lastFrameHash = hash

            runOcrOnBitmap(bitmap, scaledMask)
        } catch (e: Exception) {
            isProcessingFrame.set(false)
            android.util.Log.e("ScreenOcrService", "Falha ao processar quadro: ${e.message}", e)
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Converte um [Image] no formato `RGBA_8888` para [Bitmap] `ARGB_8888` tratando eventual preenchimento de linha (`rowPadding`).
     */
    private fun rgbaImageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0) return null

        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val raw = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buffer)

        return if (rowPadding == 0) {
            raw
        } else {
            val cropped = Bitmap.createBitmap(raw, 0, 0, image.width, image.height)
            raw.recycle()
            cropped
        }
    }

    /**
     * Converte os limites atuais do overlay (em pixels da tela física) para coordenadas da imagem capturada.
     */
    private fun computeScaledMaskRect(): IntArray? {
        val screenBounds = overlay.getScreenBounds() ?: return null
        val marginPx = 8
        val left = ((screenBounds[0] * scaleX).toInt() - marginPx).coerceIn(0, captureWidth)
        val top = ((screenBounds[1] * scaleY).toInt() - marginPx).coerceIn(0, captureHeight)
        val right = ((screenBounds[2] * scaleX).toInt() + marginPx).coerceIn(0, captureWidth)
        val bottom = ((screenBounds[3] * scaleY).toInt() + marginPx).coerceIn(0, captureHeight)
        if (right <= left || bottom <= top) return null
        return intArrayOf(left, top, right, bottom)
    }

    /**
     * Calcula uma assinatura leve de 48 pixels abaixo da barra de status para detectar mudanças visuais na tela.
     */
    private fun computeSampledFrameHash(bitmap: Bitmap): Long {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return 0L
        var hash = -3750763034362895579L // FNV-1a offset basis
        val yStart = (h * 0.10f).toInt()
        val yEnd = (h * 0.94f).toInt()
        for (row in 0 until 8) {
            val y = (yStart + ((yEnd - yStart) * row) / 7).coerceIn(0, h - 1)
            for (col in 0 until 6) {
                val x = ((w * (col + 1)) / 7).coerceIn(0, w - 1)
                val pixel = bitmap.getPixel(x, y)
                // Quantiza bits menos significativos para tolerar pequenas variações de compressão/anti-aliasing.
                val quantized = (pixel and 0x00F8F8F8).toLong()
                hash = (hash xor quantized) * 1099511628211L
            }
        }
        return hash
    }

    /**
     * Executa o reconhecedor ML Kit offline de forma assíncrona e recicla o [Bitmap] ao término da tarefa.
     */
    private fun runOcrOnBitmap(bitmap: Bitmap, maskRect: IntArray?) {
        try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            textRecognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    lastOcrCompletedMs = System.currentTimeMillis()
                    ocrScanCount++
                    val boxes = ArrayList<OcrLineBox>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val box = line.boundingBox ?: continue
                            boxes.add(OcrLineBox(line.text, box.left, box.top, box.right, box.bottom))
                        }
                    }
                    val assembled = OcrTextAssembler.assemble(boxes, maskRect)
                    val lineCount = boxes.size
                    mainHandler.post { handleOcrResult(assembled, lineCount) }
                }
                .addOnFailureListener { e ->
                    mainHandler.post {
                        settings.stats = "Erro ML Kit OCR: ${e.javaClass.simpleName}: ${e.message}"
                    }
                }
                .addOnCompleteListener {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    isProcessingFrame.set(false)
                }
        } catch (e: Exception) {
            if (!bitmap.isRecycled) bitmap.recycle()
            isProcessingFrame.set(false)
            mainHandler.post {
                settings.stats = "Exceção ao enviar bitmap ao OCR: ${e.message}"
            }
        }
    }

    /**
     * Interpreta o texto montado com [OfferParser.parse], decide exibir ou ocultar o cartão e atualiza o diagnóstico.
     */
    private fun handleOcrResult(assembled: String, lineCount: Int) {
        if (!isRunning || !settings.appEnabled) {
            overlay.hide()
            return
        }

        val offer = OfferParser.parse(assembled)
        if (offer == null) {
            consecutiveMisses++
            if (overlay.isShowing && consecutiveMisses >= MISSES_TO_HIDE) {
                mainHandler.removeCallbacks(hideRunnable)
                consecutiveMisses = 0
                lastSignature = null
                overlay.hide()
            }
            writeStats(lineCount, null, assembled)
            if (settings.debug) dump(assembled, null, lineCount)
            return
        }

        val ev = RideEvaluator.evaluate(offer, settings.thresholds())
        if (ev == null) {
            writeStats(lineCount, offer, assembled)
            if (settings.debug) dump(assembled, offer, lineCount)
            return
        }

        consecutiveMisses = 0
        mainHandler.removeCallbacks(hideRunnable)

        val sig = "${offer.price}|${offer.totalKm}|${offer.totalMin}|${ev.verdict}"
        if (sig != lastSignature || !overlay.isShowing) {
            if (overlay.show(ev, settings.topOffsetDp)) {
                lastSignature = sig
            }
        }
        mainHandler.postDelayed(hideRunnable, AUTO_HIDE_MS)

        writeStats(lineCount, offer, assembled)
        if (settings.debug) dump(assembled, offer, lineCount)
    }

    /**
     * Atualiza as estatísticas resumidas exibidas no card "Diagnóstico em Tempo Real" da tela inicial.
     */
    private fun writeStats(lineCount: Int, offer: Offer?, sampleText: String) {
        val now = System.currentTimeMillis()
        if (offer == null && overlay.lastError == null && now - lastStatsWriteMs < STATS_WRITE_INTERVAL_MS) return
        lastStatsWriteMs = now

        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val parsed = offer?.let {
            "OFERTA LIDA: R$ ${DecimalParser.formatBr(it.price)} | ${DecimalParser.formatBr(it.totalKm, 1)} km | ${it.totalMin} min"
        } ?: "nenhuma oferta reconhecida"
        val errLine = overlay.lastError?.let { "\nErro overlay: $it" } ?: ""
        val snippet = sampleText.take(120).ifEmpty { "(vazio)" }

        settings.lastOcrPreview = snippet
        settings.stats = "Última leitura OCR: $ts\n" +
            "Modo: Captura Visual Offline (ML Kit)\n" +
            "Quadros/OCR: $frameCount / $ocrScanCount | Linhas lidas: $lineCount\n" +
            "Resultado: $parsed$errLine"
    }

    /**
     * Registra dumps de depuração em arquivo privado externo apenas quando o usuário habilitou o switch de debug.
     */
    private fun dump(text: String, offer: Offer?, lineCount: Int) {
        val body = if (lineCount == 0 || text.isBlank()) "[EMPTY_OCR]" else text
        val now = System.currentTimeMillis()
        if (offer == null) {
            if (body == lastDump && (body != "[EMPTY_OCR]" || now - lastDumpTime < 5_000L)) return
            if (now - lastDumpTime < 2_000L) return
        } else if (body == lastDump) {
            return
        }
        lastDump = body
        lastDumpTime = now
        try {
            val f = File(getExternalFilesDir(null), "debug.txt")
            if (f.exists() && f.length() > MAX_LOG_BYTES) f.delete()
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            f.appendText("[$ts] OCR lines=$lineCount parsed=$offer\n$body\n\n")
        } catch (_: Exception) {
        }
    }

    /**
     * Encerra a projeção, remove a notificação foreground e para este serviço de forma limpa.
     */
    private fun stopProjectionAndSelf() {
        isRunning = false
        mainHandler.removeCallbacks(hideRunnable)
        lastSignature = null
        consecutiveMisses = 0
        if (::overlay.isInitialized) overlay.hide()
        releaseProjectionResources()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    /**
     * Libera `VirtualDisplay`, `ImageReader`, `MediaProjection` e encerra a `HandlerThread` de processamento.
     */
    private fun releaseProjectionResources() {
        isProcessingFrame.set(false)
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null

        try {
            workerThread?.quitSafely()
        } catch (_: Exception) {
        }
        workerThread = null
        workerHandler = null
    }

    /**
     * Registra o receptor de ligar/desligar tela com compatibilidade para Android 13+ (`RECEIVER_NOT_EXPORTED`).
     */
    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    /** Desregistra o receptor de eventos de tela com segurança. */
    private fun unregisterScreenReceiverSafely() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        screenReceiverRegistered = false
    }
}
