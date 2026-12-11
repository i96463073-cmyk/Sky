package com.sky.agent

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.sky.agent.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

class RingView(context: Context) : View(context) {
    var ringColor = Color.GREEN
    var label = ""
    private var shown = 0f
    private val d = context.resources.displayMetrics.density
    private val trackP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 5 * d; color = Color.parseColor("#2A3449")
    }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 9 * d; strokeCap = Paint.Cap.ROUND
    }
    private val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 5 * d; strokeCap = Paint.Cap.ROUND
    }
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; textSize = 13 * d; color = Color.WHITE
    }
    private val r = RectF()

    fun setPercent(p: Int, animate: Boolean = true) {
        val target = p.coerceIn(0, 100).toFloat()
        if (!animate) { shown = target; invalidate(); return }
        ValueAnimator.ofFloat(0f, target).apply {
            duration = 800
            interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val pad = 8 * d
        r.set(pad, pad, width - pad, height - pad)
        c.drawOval(r, trackP)
        val sweep = 360f * shown / 100f
        glowP.color = ColorUtils.setAlphaComponent(ringColor, 0x33)
        c.drawArc(r, -90f, sweep, false, glowP)
        arcP.color = ringColor
        c.drawArc(r, -90f, sweep, false, arcP)
        c.drawText(label, width / 2f, height / 2f - (textP.descent() + textP.ascent()) / 2f, textP)
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: LinearLayout
    private lateinit var logoMark: TextView
    private lateinit var tvBrand: TextView
    private lateinit var statusPill: LinearLayout
    private lateinit var tickerContainer: LinearLayout
    private lateinit var tvUpdated: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var scrollMain: ScrollView

    private lateinit var chartSection: LinearLayout
    private lateinit var homeSection: LinearLayout
    private lateinit var homeCards: LinearLayout
    private lateinit var signalsSection: LinearLayout
    private lateinit var historySection: LinearLayout

    private lateinit var chartCard: LinearLayout
    private lateinit var tvChartTitle: TextView
    private lateinit var tvChartSub: TextView
    private lateinit var tvChartPrice: TextView
    private lateinit var btnRefresh: TextView
    private lateinit var tfContainer: LinearLayout
    private lateinit var chartFrame: FrameLayout
    private lateinit var tvTradeInfo: TextView
    private lateinit var tvLivePill: TextView
    private lateinit var filterContainer: LinearLayout
    private lateinit var statsCard: LinearLayout
    private lateinit var pendingContainer: LinearLayout
    private lateinit var completedContainer: LinearLayout
    private lateinit var newsContainer: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var tvSessionShort: TextView
    private lateinit var tvSession: TextView
    private lateinit var tvNewsStatus: TextView
    private lateinit var tvPendingCount: TextView
    private lateinit var tvCompletedCount: TextView
    private lateinit var tvWins: TextView
    private lateinit var tvLosses: TextView
    private lateinit var tvTotalPips: TextView
    private lateinit var tvWinRate: TextView
    private lateinit var tvBestPair: TextView
    private lateinit var chatPanel: LinearLayout
    private lateinit var chatQuick: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var etInput: EditText
    private lateinit var btnSend: Button
    private lateinit var tvCloseChat: TextView
    private lateinit var navHome: TextView
    private lateinit var navSignals: TextView
    private lateinit var navCharts: TextView
    private lateinit var navHistory: TextView
    private lateinit var navChat: TextView
    private lateinit var btnSettings: TextView

    private lateinit var web: WebView
    private lateinit var chartLoader: ProgressBar
    private lateinit var chartError: TextView

    private val BACKEND_BASE = "https://sky-ai-backend.i96463073.workers.dev"
    private val SIGNAL_WORKER_BASE = "https://sky-ai-backend.i96463073.workers.dev"

    // Must match the BRAIN_KEY secret you set in Cloudflare. It lets you teach the brain and pause pairs.
    // Leave it empty and the brain still answers questions, but will refuse to change its memory.
    private val BRAIN_KEY = ""

    // Prices only refresh about once a minute on the backend, so polling every 1.5s just burns requests.
    private val POLL_MS = 10_000L
    private val DAY_MS = 86_400_000L

    private val BG = Color.parseColor("#0B0E14")
    private val CARD = Color.parseColor("#131824")
    private val GREEN = Color.parseColor("#00E676")
    private val RED = Color.parseColor("#FF3B5C")
    private val AMBER = Color.parseColor("#FFB300")
    private val MUTED = Color.parseColor("#8A93A6")
    private val STROKE = Color.parseColor("#2A3449")
    private val PURPLE = Color.parseColor("#8C52FF")
    private val PURPLE_L = Color.parseColor("#B388FF")
    private val BLUE = Color.parseColor("#2196F3")
    private val SOFT = Color.parseColor("#C5CBD8")

    private val handler = Handler(Looper.getMainLooper())
    private val inFlight = AtomicBoolean(false)
    private var polling = false
    private var hasData = false
    private var pollCount = 0
    private var lastOkTime: String? = null
    private var lastSignalsSig: String? = null

    private val priceViews = LinkedHashMap<String, TextView>()
    private val chipViews = LinkedHashMap<String, LinearLayout>()
    private val tfChips = LinkedHashMap<String, TextView>()
    private val filterChips = LinkedHashMap<String, TextView>()
    private val lastPrices = HashMap<String, Double>()
    private val chartCache = HashMap<String, JSONObject>()

    private val TIMEFRAMES = listOf("M5", "M15", "H1", "H4")
    private val TF_LABELS = mapOf("M5" to "5m", "M15" to "15m", "H1" to "1h", "H4" to "4h")
    private val FALLBACK_SYMBOLS = listOf("XAUUSD", "EURUSD", "GBPUSD", "USDJPY", "AUDUSD", "USDCAD", "USDCHF", "NZDUSD")

    private var selectedSymbol = "XAUUSD"
    private var selectedTf = "M15"
    private var requestId = 0
    private var pageReady = false
    private val queued = ArrayList<String>()

    private lateinit var sharedPrefs: android.content.SharedPreferences
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var lastPhases: Map<String, Phase> = emptyMap()
    private var signalsSeen = false

    private var allPending = JSONArray()
    private var allCompleted = JSONArray()
    private var dirFilter = "ALL"

    private var activeTrade: JSONObject? = null
    private var activeTradeSym = ""

    // Manually entered by the user. -1 means "not set" (nothing is invented).
    private var accountBalance = -1.0
    private var riskPercent = 1.0
    private var sessionShort = "—"

    // "Signals today" counter from the backend (-1 = not received yet)
    private var dailyCount = -1
    private var dailyTarget = 3

    /** Where a signal is in its life: forming → waiting for entry → live → closed. */
    private enum class Phase { WATCH, WAITING, ACTIVE, WIN, LOSS, CLOSED }

    private class LivePip(
        val tv: TextView,
        val sub: TextView,
        val ring: RingView,
        val sym: String,
        val dir: String,
        val entry: Double,
        val sl: Double,
        val lastTp: Double,
        val phase: Phase
    )
    private data class PipResult(val pips: Double, val estimated: Boolean)
    private val livePips = ArrayList<LivePip>()

    private enum class Tab { HOME, SIGNALS, CHART, HISTORY }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            fetchLive()
            pollCount++
            if (pollCount % 60 == 1) syncBrain()   // about every 10 minutes
            if (pollCount % 3 == 1) fetchMarket()  // sessions, activity, rankings: about every 30 seconds
            if (pollCount % 6 == 0 && chartSection.visibility == View.VISIBLE) loadChart()
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        sharedPrefs = getSharedPreferences("SkyAiPrefs", Context.MODE_PRIVATE)
        selectedSymbol = sharedPrefs.getString("selectedSymbol", "XAUUSD") ?: "XAUUSD"
        selectedTf = sharedPrefs.getString("selectedTf", "M15") ?: "M15"

        accountBalance = if (sharedPrefs.contains("accountBalance"))
            sharedPrefs.getFloat("accountBalance", -1f).toDouble() else -1.0
        riskPercent = sharedPrefs.getFloat("riskPercent", 1f).toDouble()

        bindViews()
        setupWindow()
        styleStatic()
        buildTicker(FALLBACK_SYMBOLS)
        buildTfChips()
        buildFilterChips()
        buildChatQuick()
        setupChart()
        updateChartHeader()

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        } catch (_: Exception) {}

        applyBounce(btnRefresh); applyBounce(btnSend); applyBounce(tvCloseChat)
        btnRefresh.setOnClickListener { fetchLive(manual = true); loadChart() }
        btnSend.setOnClickListener { sendChat() }
        tvCloseChat.setOnClickListener { setChatOpen(false) }
        etInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendChat(); true } else false
        }
        tvTradeInfo.setOnClickListener {
            activeTrade = null
            updateTradeInfo()
            js("window.setTrade(null);")
        }

        btnSettings.setOnClickListener { showSettingsDialog() }

        navHome.setOnClickListener { showTab(Tab.HOME) }
        navSignals.setOnClickListener { showTab(Tab.SIGNALS) }
        navCharts.setOnClickListener { showTab(Tab.CHART) }
        navHistory.setOnClickListener { showTab(Tab.HISTORY) }
        navChat.setOnClickListener {
            setChatOpen(!chatOpen)
        }

        addEmptyText(pendingContainer, "Connecting to backend…")
        addEmptyText(completedContainer, "Connecting to backend…")
        tvNewsStatus.text = "No news data received from the backend yet."
        updateSessionPanel()
        showTab(Tab.HOME)
    }

    private fun showSettingsDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        val title = makeText("Risk Settings", 18f, Color.WHITE, true)
        title.setPadding(0, 0, 0, dp(8))
        layout.addView(title)
        layout.addView(makeText("Used only to estimate position size. No broker account is connected.", 11f, MUTED).apply {
            setPadding(0, 0, 0, dp(12))
        })

        layout.addView(makeText("Account Balance (\$) - leave blank if unknown", 12f, MUTED))
        val etBal = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            if (accountBalance > 0) setText(accountBalance.toString())
            setTextColor(Color.WHITE)
            setHintTextColor(MUTED)
            hint = "e.g. 1000"
        }
        layout.addView(etBal)

        layout.addView(makeText("Risk Per Trade (%)", 12f, MUTED).apply { setPadding(0, dp(12), 0, 0) })
        val etRisk = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(riskPercent.toString())
            setTextColor(Color.WHITE)
        }
        layout.addView(etRisk)

        AlertDialog.Builder(this)
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val b = etBal.text.toString().trim().toDoubleOrNull()
                accountBalance = if (b != null && b > 0) b else -1.0
                val r = etRisk.text.toString().trim().toDoubleOrNull()
                riskPercent = if (r != null && r > 0 && r <= 10) r else 1.0
                val ed = sharedPrefs.edit()
                if (accountBalance > 0) ed.putFloat("accountBalance", accountBalance.toFloat()) else ed.remove("accountBalance")
                ed.putFloat("riskPercent", riskPercent.toFloat()).apply()
                renderLists()
                renderHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // Approximate USD value of one pip for one standard lot, using the entry price for USD-base pairs.
    private fun pipValuePerLot(sym: String, price: Double): Double {
        val ps = pipSize(sym)
        val contract = if (sym.contains("XAU")) 100.0 else 100000.0
        return when {
            sym.endsWith("USD") -> contract * ps
            sym.startsWith("USD") && price > 0 -> contract * ps / price
            else -> Double.NaN
        }
    }

    /** riskScale = 0.5 for B-grade (relaxed tier) setups, which should be traded at half risk. */
    private fun calculateLotSize(symbol: String, entry: Double, sl: Double, riskScale: Double = 1.0): String {
        if (accountBalance <= 0) return "Set balance ⚙"
        if (entry.isNaN() || sl.isNaN() || entry == 0.0 || sl == 0.0) return "—"
        val pipsAtRisk = abs(entry - sl) / pipSize(symbol)
        val pv = pipValuePerLot(symbol, entry)
        if (pipsAtRisk <= 0.0 || pv.isNaN() || pv <= 0.0) return "—"
        val riskAmount = accountBalance * (riskPercent / 100.0) * riskScale
        val lots = riskAmount / (pipsAtRisk * pv)
        return String.format(Locale.US, "~%.2f lots", lots)
    }

    private fun bindViews() {
        rootLayout = findViewById(R.id.rootLayout)
        logoMark = findViewById(R.id.logoMark)
        tvBrand = findViewById(R.id.tvBrand)
        statusPill = findViewById(R.id.statusPill)
        tickerContainer = findViewById(R.id.tickerContainer)
        tvUpdated = findViewById(R.id.tvUpdated)
        progressBar = findViewById(R.id.progressBar)
        scrollMain = findViewById(R.id.scrollMain)

        chartSection = findViewById(R.id.chartSection)
        homeSection = findViewById(R.id.homeSection)
        homeCards = findViewById(R.id.homeCards)
        signalsSection = findViewById(R.id.signalsSection)
        historySection = findViewById(R.id.historySection)

        chartCard = findViewById(R.id.chartCard)
        tvChartTitle = findViewById(R.id.tvChartTitle)
        tvChartSub = findViewById(R.id.tvChartSub)
        tvChartPrice = findViewById(R.id.tvChartPrice)
        btnRefresh = findViewById(R.id.btnRefresh)
        tfContainer = findViewById(R.id.tfContainer)
        chartFrame = findViewById(R.id.chartFrame)
        tvTradeInfo = findViewById(R.id.tvTradeInfo)
        tvLivePill = findViewById(R.id.tvLivePill)
        filterContainer = findViewById(R.id.filterContainer)
        statsCard = findViewById(R.id.statsCard)
        pendingContainer = findViewById(R.id.pendingContainer)
        completedContainer = findViewById(R.id.completedContainer)
        newsContainer = findViewById(R.id.newsContainer)
        tvStatus = findViewById(R.id.tvStatus)
        tvSessionShort = findViewById(R.id.tvSessionShort)
        tvSession = findViewById(R.id.tvSession)
        tvNewsStatus = findViewById(R.id.tvNewsStatus)
        tvPendingCount = findViewById(R.id.tvPendingCount)
        tvCompletedCount = findViewById(R.id.tvCompletedCount)
        tvWins = findViewById(R.id.tvWins)
        tvLosses = findViewById(R.id.tvLosses)
        tvTotalPips = findViewById(R.id.tvTotalPips)
        tvWinRate = findViewById(R.id.tvWinRate)
        tvBestPair = findViewById(R.id.tvBestPair)
        btnSettings = findViewById(R.id.btnSettings)
        chatPanel = findViewById(R.id.chatPanel)
        chatQuick = findViewById(R.id.chatQuick)
        chatScroll = findViewById(R.id.chatScroll)
        chatContainer = findViewById(R.id.chatContainer)
        etInput = findViewById(R.id.etInput)
        btnSend = findViewById(R.id.btnSend)
        tvCloseChat = findViewById(R.id.tvCloseChat)
        navHome = findViewById(R.id.navHome)
        navSignals = findViewById(R.id.navSignals)
        navCharts = findViewById(R.id.navCharts)
        navHistory = findViewById(R.id.navHistory)
        navChat = findViewById(R.id.navChat)
    }

    override fun onResume() {
        super.onResume()
        if (!polling) {
            polling = true
            handler.removeCallbacks(pollRunnable); handler.post(pollRunnable)
        }
        handler.removeCallbacks(clockRunnable); handler.post(clockRunnable)   // live Kenya-time clock
    }

    override fun onPause() {
        super.onPause()
        polling = false
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { (web.parent as? ViewGroup)?.removeView(web); web.destroy() } catch (_: Exception) {}
        toneGenerator?.release()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun setupWindow() {
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private fun styleStatic() {
        logoMark.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR, intArrayOf(PURPLE_L, Color.parseColor("#5B2BD9"))
        ).apply { cornerRadius = dpf(10f) }

        val sp = SpannableString("SKY AI PRO")
        sp.setSpan(ForegroundColorSpan(PURPLE_L), 4, 10, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        tvBrand.text = sp

        statusPill.background = roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x18), dpf(14f), ColorUtils.setAlphaComponent(PURPLE_L, 0x80))
        chartCard.background = roundedBg(CARD, dpf(16f), STROKE)
        statsCard.background = roundedBg(CARD, dpf(14f), STROKE)
        tvLivePill.background = roundedBg(ColorUtils.setAlphaComponent(GREEN, 0x20), dpf(12f), GREEN)
        chatPanel.setBackgroundColor(CARD)
        etInput.background = roundedBg(Color.parseColor("#1B2130"), dpf(18f), STROKE)
        btnSend.background = roundedBg(GREEN, dpf(18f))
        btnSend.setTextColor(Color.BLACK)
    }

    private fun showTab(t: Tab) {
        if (chatOpen) setChatOpen(false)
        if (t == Tab.CHART) {
            chartSection.visibility = View.VISIBLE
            scrollMain.visibility = View.GONE
            loadChart()
        } else {
            chartSection.visibility = View.GONE
            scrollMain.visibility = View.VISIBLE

            homeSection.visibility = if (t == Tab.HOME) View.VISIBLE else View.GONE
            signalsSection.visibility = if (t == Tab.SIGNALS) View.VISIBLE else View.GONE
            historySection.visibility = if (t == Tab.HISTORY) View.VISIBLE else View.GONE

            if (t == Tab.HOME) renderHome()
            scrollMain.post { scrollMain.scrollTo(0, 0) }
        }

        setNav(when (t) {
            Tab.HOME -> navHome
            Tab.SIGNALS -> navSignals
            Tab.CHART -> navCharts
            Tab.HISTORY -> navHistory
        })
    }

    private fun setNav(active: TextView) {
        listOf(navHome, navSignals, navCharts, navHistory).forEach {
            it.setTextColor(if (it === active) PURPLE_L else MUTED)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun roundedBg(color: Int, radius: Float, strokeColor: Int? = null): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = radius
        g.setColor(color)
        if (strokeColor != null) g.setStroke(dp(1), strokeColor)
        return g
    }

    private fun makeText(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        return t
    }

    private fun col(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
    private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT

    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "").trim()
    private fun JSONObject.num(k: String): Double = if (isNull(k)) Double.NaN else optDouble(k, Double.NaN)
    private fun nowHms(): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    @SuppressLint("ClickableViewAccessibility")
    private fun applyBounce(v: View) {
        v.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(2f)).start()
            }
            false
        }
    }
        private fun pairName(sym: String): String = when (sym) {
        "XAUUSD" -> "Gold / US Dollar"
        "EURUSD" -> "Euro / US Dollar"
        "GBPUSD" -> "Pound / US Dollar"
        "USDJPY" -> "US Dollar / Yen"
        "AUDUSD" -> "Aussie / US Dollar"
        "USDCAD" -> "US Dollar / CAD"
        "USDCHF" -> "US Dollar / Franc"
        "NZDUSD" -> "Kiwi / US Dollar"
        else -> "Forex Pair"
    }

    private fun pipSize(sym: String): Double = when {
        sym.contains("JPY") -> 0.01
        sym.contains("XAU") -> 0.1
        sym.contains("BTC") -> 1.0
        else -> 0.0001
    }

    private fun tfKey(raw: String): String? {
        val r = raw.trim().uppercase(Locale.US)
        if (r in TIMEFRAMES) return r
        return when (r) { "5M" -> "M5"; "15M" -> "M15"; "1H" -> "H1"; "4H" -> "H4"; else -> null }
    }

    private fun pipsOf(sym: String, dir: String, from: Double, to: Double): Double {
        val diff = if (dir == "SELL") from - to else to - from
        return diff / pipSize(sym)
    }

    private fun fmtPips(p: Double): String = String.format(Locale.US, "%+.1f", p)

    private fun slOf(s: JSONObject): Double {
        val a = s.num("stop_loss")
        return if (a.isNaN()) s.num("sl") else a
    }

    private fun confOf(s: JSONObject): Int? {
        val c = s.num("confidence")
        if (c.isNaN()) return null
        return (if (c <= 1.0) c * 100 else c).toInt()
    }

    private fun JSONObject.tps(): List<Double> {
        val out = ArrayList<Double>()
        val a = optJSONArray("take_profit") ?: optJSONArray("take_profits") ?: optJSONArray("targets")
        if (a != null) {
            for (i in 0 until a.length()) { val v = a.optDouble(i, Double.NaN); if (!v.isNaN()) out.add(v) }
        } else {
            val single = num("take_profit")
            if (!single.isNaN()) out.add(single)
            for (k in listOf("tp1", "tp2", "tp3")) {
                val v = num(k)
                if (!v.isNaN() && !out.contains(v)) out.add(v)
            }
        }
        return out
    }

    // ---------------- TRADE PHASE ----------------

    /**
     * Works out where a signal is in its life.
     * Uses the backend fields `watch`, `entered` and `entryStatus`; older records
     * without them fall back to entryStatus only.
     */
    private fun phaseOf(s: JSONObject, isPending: Boolean): Phase {
        if (!isPending) {
            return when (s.str("result").uppercase(Locale.US)) {
                "WIN" -> Phase.WIN
                "LOSS" -> Phase.LOSS
                else -> Phase.CLOSED   // includes BREAKEVEN
            }
        }
        if (s.optBoolean("watch", false)) return Phase.WATCH
        val es = s.str("entryStatus").uppercase(Locale.US)
        val entered = if (s.has("entered") && !s.isNull("entered")) s.optBoolean("entered", true)
        else !es.startsWith("WAITING")
        return if (entered) Phase.ACTIVE else Phase.WAITING
    }

    private fun phaseColor(p: Phase): Int = when (p) {
        Phase.WATCH -> PURPLE_L
        Phase.WAITING -> AMBER
        Phase.ACTIVE -> GREEN
        Phase.WIN -> GREEN
        Phase.LOSS -> RED
        Phase.CLOSED -> MUTED
    }

    private fun phaseTitle(p: Phase): String = when (p) {
        Phase.WATCH -> "👀  WATCHLIST · NOT TRADABLE YET"
        Phase.WAITING -> "⏳  WAITING FOR ENTRY"
        Phase.ACTIVE -> "🟢  ACTIVE TRADE"
        Phase.WIN -> "✅  CLOSED · WIN"
        Phase.LOSS -> "❌  CLOSED · LOSS"
        Phase.CLOSED -> "⚪  CLOSED"
    }

    private fun phaseDetail(p: Phase, s: JSONObject, symbol: String, entry: Double, tps: List<Double>): String {
        val tpHit = s.optInt("tp_hit", 0)
        return when (p) {
            Phase.WATCH -> "Setup is still forming. Do NOT enter yet. You'll get an alert if it confirms."
            Phase.WAITING -> when (s.str("entryStatus").uppercase(Locale.US)) {
                "WAITING_FOR_RETEST" -> "Waiting for price to retest the Order Block near ${formatPrice(symbol, entry)}. Don't chase."
                "WAITING_FOR_CONFIRMATION" -> "Price is inside the Order Block. Wait for a confirmation candle."
                else -> "Waiting for price to reach ${formatPrice(symbol, entry)}."
            }
            Phase.ACTIVE -> {
                val steps = tps.indices.take(3).joinToString("  ·  ") { if (it < tpHit) "TP${it + 1} ✓" else "TP${it + 1}" }
                val be = if (tpHit >= 1) "  ·  SL at breakeven" else ""
                "Entry filled" + (if (steps.isNotEmpty()) "  ·  $steps" else "") + be
            }
            Phase.WIN -> if (tpHit > 0) "Closed in profit after reaching TP$tpHit." else "Closed in profit."
            Phase.LOSS -> "Stop loss was hit before any target."
            Phase.CLOSED -> ""
        }
    }

    private fun phaseCounts(arr: JSONArray): Triple<Int, Int, Int> {
        var a = 0; var w = 0; var wl = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            when (phaseOf(o, true)) {
                Phase.ACTIVE -> a++
                Phase.WAITING -> w++
                Phase.WATCH -> wl++
                else -> {}
            }
        }
        return Triple(a, w, wl)
    }

    private fun pipsForSignal(s: JSONObject): PipResult? {
        val sym = s.str("symbol").uppercase(Locale.US)
        val dir = s.str("direction").uppercase(Locale.US)
        val result = s.str("result").uppercase(Locale.US)
        val entry = s.num("entry")
        for (k in listOf("pips", "pips_achieved", "pnl_pips", "profit_pips")) {
            val v = s.num(k)
            if (!v.isNaN()) return PipResult(v, false)
        }
        if (entry.isNaN()) return null

        // Realized R already accounts for partial closes and breakeven, so convert it to pips.
        val rMultiple = s.num("r_multiple")
        val slPx = slOf(s)
        if (!rMultiple.isNaN() && !slPx.isNaN()) {
            return PipResult(rMultiple * abs(entry - slPx) / pipSize(sym), false)
        }

        for (k in listOf("exit_price", "close_price", "closed_price", "exit")) {
            val v = s.num(k)
            if (!v.isNaN()) return PipResult(pipsOf(sym, dir, entry, v), false)
        }
        val tps = s.tps()
        return when (result) {
            "WIN" -> {
                val hit = s.optInt("tp_hit", 0)
                val tp = (if (hit in 1..tps.size) tps[hit - 1] else tps.firstOrNull()) ?: return null
                PipResult(pipsOf(sym, dir, entry, tp), true)
            }
            "LOSS" -> {
                val sl = slOf(s)
                if (sl.isNaN()) null else PipResult(pipsOf(sym, dir, entry, sl), true)
            }
            else -> null
        }
    }

    /** Refreshes live numbers on cards: distance-to-entry for waiting trades, floating pips for active ones. */
    private fun refreshLivePips() {
        for (p in livePips) {
            val px = lastPrices[p.sym]
            if (px == null || p.entry.isNaN() || p.sl.isNaN()) {
                p.tv.text = "—"
                continue
            }
            val totalRisk = abs(pipsOf(p.sym, p.dir, p.entry, p.sl))

            if (p.phase == Phase.WAITING) {
                // Positive = price still on the "far" side of the entry, negative = already touched/crossed.
                val away = pipsOf(p.sym, p.dir, p.entry, px)
                p.tv.setTextColor(AMBER)
                p.sub.text = "pips to entry"
                p.ring.ringColor = AMBER
                p.ring.label = "Wait"
                if (away <= 0.5) {
                    p.tv.text = "AT ENTRY"
                    p.tv.textSize = 15f
                    p.ring.setPercent(100)
                } else {
                    p.tv.text = String.format(Locale.US, "%.1f", away)
                    p.tv.textSize = 20f
                    val closeness = if (totalRisk > 0) (100.0 - (away / (totalRisk * 3.0)) * 100.0) else 0.0
                    p.ring.setPercent(closeness.toInt().coerceIn(0, 100))
                }
                continue
            }

            if (p.phase != Phase.ACTIVE || p.lastTp.isNaN()) continue

            val v = pipsOf(p.sym, p.dir, p.entry, px)
            p.tv.text = fmtPips(v)
            p.tv.setTextColor(if (v >= 0) GREEN else RED)

            val totalReward = abs(pipsOf(p.sym, p.dir, p.entry, p.lastTp))
            if (v >= 0) {
                val pct = if (totalReward > 0) ((v / totalReward) * 100).toInt() else 0
                p.ring.ringColor = GREEN
                p.ring.label = "+$pct%"
                p.ring.setPercent(pct.coerceIn(0, 100), animate = true)
            } else {
                val pct = if (totalRisk > 0) ((abs(v) / totalRisk) * 100).toInt() else 0
                p.ring.ringColor = RED
                p.ring.label = "-$pct%"
                p.ring.setPercent(pct.coerceIn(0, 100), animate = true)
            }
        }
    }

    private fun httpGet(path: String, readMs: Int = 8000): Pair<Int, String> {
        val c = URL(BACKEND_BASE + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "GET"; c.connectTimeout = 8000; c.readTimeout = readMs
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return Pair(code, body)
        } finally { c.disconnect() }
    }

    private fun fetchLive(manual: Boolean = false) {
        if (!inFlight.compareAndSet(false, true)) return
        if (!hasData) setStatus(State.CONNECTING)
        if (manual) { progressBar.visibility = View.VISIBLE; btnRefresh.isEnabled = false }

        thread {
            var code = -1; var body = ""; var err: String? = null
            try {
                var r = httpGet("/api/live")
                if (r.first == 404) r = httpGet("/api/signals")
                code = r.first; body = r.second
            } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }

            runOnUiThread {
                inFlight.set(false)
                if (isFinishing || isDestroyed) return@runOnUiThread
                progressBar.visibility = View.GONE; btnRefresh.isEnabled = true
                when {
                    err != null -> onFailure("Network error: $err")
                    code !in 200..299 -> onFailure("HTTP $code")
                    else -> onSuccess(body)
                }
            }
        }
    }

    private fun onSuccess(body: String) {
        val json = try { JSONObject(body) } catch (e: Exception) { onFailure("Malformed response"); return }
        if (json.has("ok") && !json.optBoolean("ok", true)) { onFailure("Backend returned ok=false"); return }

        try {
            json.optJSONObject("live_prices")?.let { updateTicker(it) }
            val pending = json.optJSONArray("pending")
            val completed = json.optJSONArray("completed")
            if (pending != null || completed != null) renderSignals(pending ?: JSONArray(), completed ?: JSONArray())
            renderNews(json)
            json.optJSONObject("daily")?.let {
                dailyCount = it.optInt("count", -1)
                dailyTarget = it.optInt("target", 3)
            }
        } catch (e: Exception) { onFailure("Parse error: ${e.message}"); return }

        hasData = true; lastOkTime = nowHms()
        tvUpdated.text = "Last successful refresh $lastOkTime"
        setStatus(State.LIVE); updateSessionPanel()
        if (homeSection.visibility == View.VISIBLE) renderHome()
    }

    private fun onFailure(msg: String) {
        setStatus(State.OFFLINE)
        tvUpdated.text = if (lastOkTime != null) "Last successful refresh $lastOkTime · $msg" else msg
        if (!hasData) {
            pendingContainer.removeAllViews(); completedContainer.removeAllViews()
            addEmptyText(pendingContainer, msg)
            addEmptyText(completedContainer, msg)
        }
        if (homeSection.visibility == View.VISIBLE) renderHome()
    }

    private enum class State { LIVE, CONNECTING, OFFLINE }

    private fun setStatus(s: State) {
        when (s) {
            State.LIVE -> { tvStatus.text = "● LIVE"; tvStatus.setTextColor(GREEN) }
            State.CONNECTING -> { tvStatus.text = "● CONNECTING"; tvStatus.setTextColor(AMBER) }
            State.OFFLINE -> { tvStatus.text = if (hasData) "● OFFLINE · last data" else "● OFFLINE"; tvStatus.setTextColor(RED) }
        }
    }

    private fun buildTicker(keys: List<String>) {
        tickerContainer.removeAllViews(); priceViews.clear(); chipViews.clear()
        for (sym in keys) {
            val chip = col()
            chip.setPadding(dp(14), dp(8), dp(14), dp(8))
            val lp = LinearLayout.LayoutParams(WRAP, WRAP)
            lp.marginEnd = dp(8); chip.layoutParams = lp
            val price = makeText(lastPrices[sym]?.let { formatPrice(sym, it) } ?: "—", 14f, Color.WHITE, true)
            chip.addView(makeText(sym, 11f, MUTED)); chip.addView(price)
            chip.setOnClickListener { selectSymbol(sym) }
            applyBounce(chip)
            tickerContainer.addView(chip)
            priceViews[sym] = price; chipViews[sym] = chip
        }
        styleSymbolChips()
    }

    private fun styleSymbolChips() {
        chipViews.forEach { (n, c) ->
            c.background = if (n == selectedSymbol)
                roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x40), dpf(14f), PURPLE)
            else roundedBg(CARD, dpf(14f), STROKE)
        }
    }

    private fun updateTicker(prices: JSONObject) {
        val keys = ArrayList<String>()
        val it = prices.keys()
        while (it.hasNext()) keys.add(it.next())

        if (keys.toSet() != priceViews.keys.toSet()) buildTicker(keys)

        for (sym in keys) {
            val tv = priceViews[sym] ?: continue
            val v = prices.num(sym)
            tv.text = formatPrice(sym, v)
            val prev = lastPrices[sym]
            if (prev != null && !v.isNaN() && prev != v) {
                tv.setTextColor(if (v > prev) GREEN else RED)
                tv.postDelayed({ tv.setTextColor(Color.WHITE) }, 700)
            }
            if (!v.isNaN()) lastPrices[sym] = v

            if (sym == selectedSymbol && !v.isNaN()) {
                tvChartPrice.text = formatPrice(sym, v)
                if (pageReady) web.evaluateJavascript("window.tick($v);", null)
            }
        }
        refreshLivePips()
    }

    private fun buildTfChips() {
        for (tf in TIMEFRAMES) {
            val c = makeText(TF_LABELS[tf] ?: tf, 12f, Color.WHITE, true).apply {
                setPadding(dp(16), dp(7), dp(16), dp(7))
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.marginEnd = dp(6) }
            }
            applyBounce(c)
            c.setOnClickListener {
                selectedTf = tf
                sharedPrefs.edit().putString("selectedTf", selectedTf).apply()
                updateChartHeader(); styleTfChips(); loadChart()
            }
            tfChips[tf] = c; tfContainer.addView(c)
        }
        styleTfChips()
    }

    private fun styleTfChips() {
        tfChips.forEach { (n, c) ->
            val on = n == selectedTf
            c.setTextColor(if (on) Color.WHITE else MUTED)
            c.background = if (on) roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x55), dpf(10f), PURPLE)
            else roundedBg(Color.TRANSPARENT, dpf(10f))
        }
    }

    private fun buildFilterChips() {
        for (f in listOf("ALL", "BUY", "SELL", "HIGH")) {
            val c = makeText(if (f == "HIGH") "HIGH QUALITY" else f, 12f, Color.WHITE, true).apply {
                setPadding(dp(18), dp(7), dp(18), dp(7))
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.marginEnd = dp(8) }
            }
            applyBounce(c)
            c.setOnClickListener { dirFilter = f; styleFilterChips(); renderLists() }
            filterChips[f] = c; filterContainer.addView(c)
        }
        styleFilterChips()
    }

    private fun styleFilterChips() {
        filterChips.forEach { (n, c) ->
            val on = n == dirFilter
            val tint = when (n) { "BUY" -> GREEN; "SELL" -> RED; "HIGH" -> AMBER; else -> PURPLE }
            c.setTextColor(if (on) Color.WHITE else MUTED)
            c.background = if (on) roundedBg(ColorUtils.setAlphaComponent(tint, 0x55), dpf(14f), tint)
            else roundedBg(Color.TRANSPARENT, dpf(14f), STROKE)
        }
    }

    private fun updateChartHeader() {
        tvChartTitle.text = selectedSymbol
        tvChartSub.text = pairName(selectedSymbol) + " · " + (TF_LABELS[selectedTf] ?: selectedTf)
    }

    private fun updateTradeInfo() {
        val t = activeTrade
        if (t != null && activeTradeSym == selectedSymbol) {
            tvTradeInfo.text = "Showing ${t.optString("direction")} setup on $activeTradeSym · tap to clear"
            tvTradeInfo.visibility = View.VISIBLE
        } else tvTradeInfo.visibility = View.GONE
    }

    private fun selectSymbol(sym: String) {
        selectedSymbol = sym.trim().uppercase(Locale.US).ifEmpty { "XAUUSD" }
        sharedPrefs.edit().putString("selectedSymbol", selectedSymbol).apply()
        updateChartHeader(); styleSymbolChips(); updateTradeInfo()
        tvChartPrice.text = lastPrices[selectedSymbol]?.let { formatPrice(selectedSymbol, it) } ?: "—"
        loadChart()
    }

    private fun openChartFor(symbol: String, direction: String, entry: Double, sl: Double, tps: List<Double>, tf: String) {
        val t = JSONObject().put("direction", direction)
        if (!entry.isNaN()) t.put("entry", entry)
        if (!sl.isNaN()) t.put("stop_loss", sl)
        t.put("tps", JSONArray(tps))
        activeTrade = t
        activeTradeSym = symbol
        tfKey(tf)?.let {
            selectedTf = it
            sharedPrefs.edit().putString("selectedTf", it).apply()
            styleTfChips()
        }
        selectSymbol(symbol)
        showTab(Tab.CHART)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun setupChart() {
        web = WebView(this).apply { setBackgroundColor(BG) }
        chartLoader = ProgressBar(this).apply { layoutParams = FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER) }
        chartError = makeText("", 13f, AMBER).apply {
            gravity = Gravity.CENTER; setPadding(dp(22), dp(20), dp(22), dp(20)); visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        chartFrame.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        chartFrame.addView(chartLoader); chartFrame.addView(chartError)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = true
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady = true; queued.forEach { web.evaluateJavascript(it, null) }; queued.clear()
                loadChart()
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, e: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    chartLoader.visibility = View.GONE
                    chartError.text = "Chart page failed to load. Check your connection."
                    chartError.visibility = View.VISIBLE
                }
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
        }

        web.loadDataWithBaseURL("file:///android_asset/", buildChartHtml(), "text/html", "UTF-8", null)
    }

    private fun js(code: String) { if (pageReady) web.evaluateJavascript(code, null) else queued.add(code) }

    private fun render(json: JSONObject, key: String) {
        val t = activeTrade
        val trade = if (t != null && activeTradeSym == selectedSymbol) t.toString() else "null"
        js("window.renderSignal(JSON.parse(${JSONObject.quote(json.toString())}), ${JSONObject.quote(key)}); window.setTrade($trade);")
    }

    private fun loadChart() {
        val key = "$selectedSymbol|$selectedTf"
        val id = ++requestId
        val cached = chartCache[key]
        if (cached != null) { render(cached, key); chartLoader.visibility = View.GONE } else chartLoader.visibility = View.VISIBLE
        chartError.visibility = View.GONE

        loadSignalData(selectedSymbol, selectedTf) { json, msg ->
            if (json != null) chartCache[key] = json
            if (id != requestId) return@loadSignalData
            chartLoader.visibility = View.GONE
            if (json != null) render(json, key)
            else if (chartCache[key] == null) {
                chartError.text = "Couldn't load backend candles.\n$msg"; chartError.visibility = View.VISIBLE
            }
        }
    }

    private fun loadSignalData(symbol: String, timeframe: String, callback: (JSONObject?, String?) -> Unit) {
        thread {
            var connection: HttpURLConnection? = null
            try {
                val s = URLEncoder.encode(symbol, "UTF-8")
                val tf = URLEncoder.encode(timeframe, "UTF-8")
                // /api/chart is public; /test-signal can be locked with ADMIN_KEY without breaking the app.
                val endpoint = "$SIGNAL_WORKER_BASE/api/chart?symbol=$s&timeframe=$tf"
                connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 8000
                connection.readTimeout = 12000
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) throw IllegalStateException("HTTP $code: ${body.take(180)}")
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) throw IllegalStateException(json.optString("error", "Signal endpoint returned ok=false"))
                runOnUiThread { if (!isFinishing && !isDestroyed) callback(json, null) }
            } catch (e: Exception) {
                runOnUiThread { if (!isFinishing && !isDestroyed) callback(null, e.message ?: "Unable to load backend candles") }
            } finally { connection?.disconnect() }
        }
    }

    private fun buildChartHtml(): String {
        return try {
            assets.open("chart.html").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            "<html><body style='background:#0B0E14;color:#fff;padding:20px;font-family:sans-serif;'><h2>Chart Missing</h2><p>Could not find <b>chart.html</b> in the assets folder.</p></body></html>"
        }
    }

    private fun renderSignals(pending: JSONArray, completed: JSONArray) {
        val sig = pending.toString() + "|" + completed.toString()
        if (sig == lastSignalsSig) return
        lastSignalsSig = sig

        // Hide stale watchlist / unfilled setups after 12h. Live trades are never hidden.
        val validPending = JSONArray()
        val now = System.currentTimeMillis()
        for (i in 0 until pending.length()) {
            val o = pending.optJSONObject(i) ?: continue
            if (phaseOf(o, true) != Phase.ACTIVE) {
                val timeStr = o.str("created_at").ifEmpty { o.str("time").ifEmpty { o.str("timestamp") } }
                val date = parseIso(timeStr)
                if (date != null && now - date.time > 12 * 60 * 60 * 1000L) continue
            }
            validPending.put(o)
        }

        // Alert when a tradable setup appears or a setup moves to a new phase (e.g. watch → waiting → active).
        val phases = HashMap<String, Phase>()
        for (i in 0 until validPending.length()) {
            val o = validPending.optJSONObject(i) ?: continue
            val id = o.str("id")
            if (id.isNotEmpty()) phases[id] = phaseOf(o, true)
        }
        if (signalsSeen) {
            val changed = phases.any { (id, ph) -> ph != Phase.WATCH && lastPhases[id] != ph }
            if (changed) triggerAlert()
        }
        signalsSeen = true
        lastPhases = phases

        var wins = 0; var losses = 0; var totalPips = 0.0; var anyPips = false
        val pairPips = HashMap<String, Double>()

        for (i in 0 until completed.length()) {
            val o = completed.optJSONObject(i) ?: continue
            val sym = o.str("symbol").uppercase(Locale.US)
            when (o.str("result").uppercase(Locale.US)) { "WIN" -> wins++; "LOSS" -> losses++ }
            pipsForSignal(o)?.let {
                totalPips += it.pips; anyPips = true
                pairPips[sym] = (pairPips[sym] ?: 0.0) + it.pips
            }
        }

        var bestPair = "—"
        var bestPips = 0.0
        for ((sym, pips) in pairPips) {
            if (pips > bestPips) { bestPips = pips; bestPair = "$sym (${fmtPips(bestPips)} pips)" }
        }

        val (nActive, nWaiting, nWatch) = phaseCounts(validPending)
        tvPendingCount.text = "$nActive active · $nWaiting waiting · $nWatch watch"
        tvCompletedCount.text = completed.length().toString()
        tvWins.text = wins.toString(); tvLosses.text = losses.toString()
        tvTotalPips.text = if (anyPips) fmtPips(totalPips) else "—"
        tvTotalPips.setTextColor(if (!anyPips) Color.WHITE else if (totalPips >= 0) GREEN else RED)

        tvBestPair.text = "Best Pair: $bestPair"

        val decided = wins + losses
        tvWinRate.text = if (decided > 0) String.format(Locale.US, "Win rate: %.0f%% (%d/%d)", wins * 100.0 / decided, wins, decided) else "Win rate: —"

        allPending = validPending
        allCompleted = completed
        renderLists()
    }
    private fun passes(o: JSONObject?): Boolean {
        if (o == null) return false
        return when (dirFilter) {
            "ALL" -> true
            "HIGH" -> o.str("quality").ifEmpty { o.str("grade") }.uppercase(Locale.US) == "HIGH"
            else -> o.str("direction").uppercase(Locale.US) == dirFilter
        }
    }

    private fun addGroupHeader(container: LinearLayout, text: String, color: Int) {
        val h = makeText(text, 11f, color, true)
        h.setPadding(dp(2), dp(4), 0, dp(8))
        h.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        container.addView(h)
    }

    private fun renderLists() {
        livePips.clear()
        pendingContainer.removeAllViews(); completedContainer.removeAllViews()

        // Pending signals grouped by phase: live trades first, then waiting, then watchlist.
        val all = (0 until allPending.length()).mapNotNull { allPending.optJSONObject(it) }.filter { passes(it) }
        val groups = listOf(
            Triple(Phase.ACTIVE, "🟢 ACTIVE TRADES", GREEN),
            Triple(Phase.WAITING, "⏳ WAITING FOR ENTRY", AMBER),
            Triple(Phase.WATCH, "👀 WATCHLIST · NOT ENTERED", PURPLE_L)
        )
        var n = 0
        for ((ph, title, color) in groups) {
            val items = all.filter { phaseOf(it, true) == ph }
            if (items.isEmpty()) continue
            addGroupHeader(pendingContainer, "$title (${items.size})", color)
            for (o in items) addSignalCard(pendingContainer, o, true, n++)
        }
        if (n == 0) addEmptyText(pendingContainer, "No active signals right now.\nNO TRADE is a valid decision - the engine waits for a quality setup.")

        var m = 0
        for (i in 0 until allCompleted.length()) {
            val o = allCompleted.optJSONObject(i)
            if (o != null && passes(o)) addSignalCard(completedContainer, o, false, m++)
        }
        if (m == 0) addEmptyText(completedContainer, "No signal history yet.")

        refreshLivePips()
    }

    private fun triggerAlert() {
        try {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 200)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(200)
            }
        } catch (_: Exception) {}
    }

    private fun checkLevels(dir: String, e: Double, sl: Double, tp: Double): Pair<Double?, String?> {
        if (e.isNaN() || sl.isNaN() || tp.isNaN()) return Pair(null, null)
        val (risk, reward) = when (dir) {
            "BUY" -> Pair(e - sl, tp - e)
            "SELL" -> Pair(sl - e, e - tp)
            else -> return Pair(null, null)
        }
        if (risk <= 0 || reward <= 0) return Pair(null, "Inconsistent levels for $dir")
        return Pair(reward / risk, null)
    }

    private fun badge(text: String, bg: Int, fg: Int): TextView {
        val t = makeText(text, 10f, fg, true)
        t.setPadding(dp(8), dp(3), dp(8), dp(3))
        t.background = roundedBg(bg, dpf(8f))
        t.layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.marginStart = dp(6) }
        return t
    }

    private fun priceBox(label: String, value: String, color: Int, weight: Float, labelColor: Int = MUTED): LinearLayout {
        val b = col()
        b.addView(makeText(label, 9f, labelColor))
        b.addView(makeText(value, 13f, color, true))
        b.layoutParams = LinearLayout.LayoutParams(0, WRAP, weight)
        return b
    }

    private fun durationText(startRaw: String, endRaw: String): String? {
        val a = parseIso(startRaw)?.time ?: return null
        val b = parseIso(endRaw)?.time ?: return null
        val ms = b - a
        if (ms <= 0) return null
        val mins = ms / 60_000
        return when {
            mins < 60 -> "${mins}m"
            mins < 60 * 24 -> "${mins / 60}h ${mins % 60}m"
            else -> "${mins / (60 * 24)}d ${(mins / 60) % 24}h"
        }
    }

    private fun addSignalCard(container: LinearLayout, s: JSONObject, isPending: Boolean, index: Int) {
        val symbol = s.str("symbol").ifEmpty { "UNKNOWN" }.uppercase(Locale.US)
        val direction = s.str("direction").uppercase(Locale.US).ifEmpty { "—" }
        val entry = s.num("entry")
        val sl = slOf(s)
        val tps = s.tps()
        val tpHit = s.optInt("tp_hit", 0)
        val quality = s.str("quality").ifEmpty { s.str("grade") }.uppercase(Locale.US)
        val tf = s.str("timeframe")
        val whenRaw = s.str("created_at").ifEmpty { s.str("time").ifEmpty { s.str("timestamp") } }
        val accent = when (direction) { "BUY" -> GREEN; "SELL" -> RED; else -> MUTED }

        val phase = phaseOf(s, isPending)
        val pColor = phaseColor(phase)
        val confidence: Int? = confOf(s)

        val qColor = when (quality) {
            "HIGH" -> GREEN
            "GOOD" -> PURPLE_L
            "B-GRADE" -> AMBER
            "STANDARD" -> BLUE
            else -> MUTED
        }

        // B-grade (relaxed tier) setups should be traded at half the normal risk.
        val halfRisk = quality == "B-GRADE" || s.str("tier").uppercase(Locale.US) == "RELAXED"
        val lotSizeStr = calculateLotSize(symbol, entry, sl, if (halfRisk) 0.5 else 1.0)

        val card = col()
        card.setPadding(dp(14), dp(14), dp(14), dp(12))
        card.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(ColorUtils.setAlphaComponent(accent, 0x15), CARD)
        ).apply {
            cornerRadius = dpf(14f)
            val strokeCol = ColorUtils.setAlphaComponent(if (isPending) pColor else accent, 0x80)
            if (phase == Phase.WATCH) setStroke(dp(1), strokeCol, dpf(6f), dpf(4f)) // dashed = not a real trade yet
            else setStroke(dp(1), strokeCol)
        }
        card.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(12) }

        // ---- Phase banner: always tells you exactly what state this signal is in ----
        val banner = col()
        banner.setPadding(dp(10), dp(8), dp(10), dp(8))
        banner.background = roundedBg(ColorUtils.setAlphaComponent(pColor, 0x22), dpf(10f), ColorUtils.setAlphaComponent(pColor, 0x80))
        banner.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(12) }
        banner.addView(makeText(phaseTitle(phase), 12f, pColor, true))
        val detail = phaseDetail(phase, s, symbol, entry, tps)
        if (detail.isNotEmpty()) banner.addView(makeText(detail, 11f, SOFT).apply { setPadding(0, dp(3), 0, 0) })
        if (halfRisk && isPending) {
            banner.addView(makeText("⚠ Lower-confidence (B-grade): use half your normal risk.", 11f, AMBER).apply { setPadding(0, dp(3), 0, 0) })
        }
        card.addView(banner)

        val top = row()
        top.gravity = Gravity.CENTER_VERTICAL

        val ringCol = col()
        ringCol.gravity = Gravity.CENTER_HORIZONTAL
        val ring = RingView(this)
        ring.ringColor = accent
        var ringCaption = "Confluence"

        when (phase) {
            Phase.WATCH -> {
                ring.ringColor = PURPLE_L
                if (confidence != null) { ring.label = "$confidence%"; ring.setPercent(confidence) }
                else { ring.label = "—"; ring.setPercent(0) }
            }
            Phase.WAITING -> {
                ring.ringColor = AMBER; ring.label = "Wait"; ring.setPercent(0)
                ringCaption = "Proximity"
            }
            Phase.ACTIVE -> {
                ring.ringColor = GREEN; ring.label = "0%"; ring.setPercent(0)
                ringCaption = "Progress"
            }
            else -> {
                if (confidence != null) { ring.label = "$confidence%"; ring.setPercent(confidence) }
                else { ring.label = "—"; ring.setPercent(0) }
            }
        }

        ringCol.addView(ring, LinearLayout.LayoutParams(dp(68), dp(68)))
        ringCol.addView(makeText(ringCaption, 9f, MUTED).apply { gravity = Gravity.CENTER })
        top.addView(ringCol)

        val info = col()
        info.setPadding(dp(12), 0, dp(8), 0)
        info.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        val nameRow = row().apply { gravity = Gravity.CENTER_VERTICAL }
        nameRow.addView(makeText(symbol, 17f, Color.WHITE, true))
        nameRow.addView(badge(direction, accent, Color.BLACK))
        if (tf.isNotEmpty()) nameRow.addView(badge(TF_LABELS[tfKey(tf) ?: ""] ?: tf, Color.parseColor("#2A3449"), Color.WHITE))

        if (quality.isNotEmpty()) {
            nameRow.addView(badge(quality, qColor, Color.BLACK))
        }

        val isSd = s.optBoolean("is_sd", false)
        if (isSd) {
            nameRow.addView(badge("S&D", ColorUtils.setAlphaComponent(AMBER, 0x40), AMBER))
        }

        info.addView(nameRow)
        info.addView(makeText(pairName(symbol), 10f, MUTED))
        if (whenRaw.isNotEmpty()) info.addView(makeText(formatTime(whenRaw), 10f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
        top.addView(info)

        val pipCol = col()
        pipCol.gravity = Gravity.END
        val pipTv = makeText("—", 20f, MUTED, true)
        pipCol.addView(pipTv)
        val pipSubTv = makeText("pips", 9f, MUTED).apply { gravity = Gravity.END }
        when (phase) {
            Phase.WATCH -> {
                pipTv.text = "WATCH"; pipTv.textSize = 15f; pipTv.setTextColor(PURPLE_L)
                pipSubTv.text = "not entered"
            }
            Phase.WAITING -> {
                pipSubTv.text = "pips to entry"
                livePips.add(LivePip(pipTv, pipSubTv, ring, symbol, direction, entry, sl, tps.lastOrNull() ?: Double.NaN, phase))
            }
            Phase.ACTIVE -> {
                pipSubTv.text = "pips · live"
                livePips.add(LivePip(pipTv, pipSubTv, ring, symbol, direction, entry, sl, tps.lastOrNull() ?: Double.NaN, phase))
            }
            else -> {
                val pr = pipsForSignal(s)
                if (pr != null) {
                    pipTv.text = fmtPips(pr.pips)
                    pipTv.setTextColor(if (pr.pips >= 0) GREEN else RED)
                    if (pr.estimated) pipSubTv.text = "pips · est."
                }
            }
        }
        pipCol.addView(pipSubTv)
        top.addView(pipCol)
        card.addView(top)

        val rr = if (tps.isNotEmpty()) checkLevels(direction, entry, sl, tps[0]).first else null
        val entryLabel = when (phase) {
            Phase.WATCH -> "Planned entry"
            Phase.WAITING -> "Entry zone"
            else -> "Entry"
        }
        val row1 = row().apply { setPadding(0, dp(12), 0, 0) }
        row1.addView(priceBox(entryLabel, formatPrice(symbol, entry), Color.WHITE, 1f))
        row1.addView(priceBox("Stop Loss", formatPrice(symbol, sl), RED, 1f))
        row1.addView(priceBox("Risk : Reward", rr?.let { String.format(Locale.US, "1 : %.1f", it) } ?: "—", PURPLE_L, 1f))
        card.addView(row1)

        if (tps.isNotEmpty()) {
            val row2 = row().apply { setPadding(0, dp(8), 0, 0) }
            for (k in 0 until minOf(tps.size, 3)) {
                val hit = k < tpHit
                val trackHits = phase == Phase.ACTIVE || phase == Phase.WIN || phase == Phase.LOSS || phase == Phase.CLOSED
                val label = if (trackHits && hit) "TP${k + 1} ✓" else "TP${k + 1}"
                val labelColor = if (trackHits && hit) GREEN else MUTED
                val valueColor = when {
                    !trackHits -> GREEN
                    hit -> GREEN
                    phase == Phase.ACTIVE -> Color.WHITE
                    else -> MUTED
                }
                row2.addView(priceBox(label, formatPrice(symbol, tps[k]), valueColor, 1f, labelColor))
            }
            for (k in tps.size until 3) row2.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            card.addView(row2)
        }

        // session, market condition, news risk, expiry and the technical explanation (all from the engine)
        val sName = s.str("session_name"); val mCond = s.str("market_condition")
        if (sName.isNotEmpty() || mCond.isNotEmpty()) {
            val ctxRow = row().apply { setPadding(0, dp(8), 0, 0) }
            ctxRow.addView(priceBox("Session", sName.ifEmpty { "—" }, SOFT, 1f))
            ctxRow.addView(priceBox("Market", mCond.ifEmpty { "—" }, SOFT, 1f))
            val nrObj = s.optJSONObject("news_risk")
            val nLevel = nrObj?.optString("level", "CLEAR") ?: "CLEAR"
            ctxRow.addView(priceBox("News risk", nLevel, if (nLevel == "HIGH") RED else if (nLevel == "WATCH") AMBER else GREEN, 1f))
            card.addView(ctxRow)
            val nrText = nrObj?.optString("text", "") ?: ""
            if (nLevel != "CLEAR" && nrText.isNotEmpty()) card.addView(makeText("News: $nrText", 10f, AMBER).apply { setPadding(0, dp(4), 0, 0) })
            val validUntil = s.str("valid_until")
            if (isPending && validUntil.isNotEmpty()) card.addView(makeText("Signal expires: ${formatEat(validUntil)}", 10f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
        }
        val explArr = s.optJSONArray("explanation")
        if (explArr != null && explArr.length() > 0) {
            card.addView(makeText("Why", 10f, MUTED, true).apply { setPadding(0, dp(10), 0, dp(2)) })
            for (k2 in 0 until minOf(explArr.length(), 7)) card.addView(makeText("• " + explArr.optString(k2), 10f, SOFT).apply { setPadding(0, dp(1), 0, dp(1)) })
        }

        if (isPending && phase != Phase.WATCH) {
            val lotRow = row().apply { setPadding(0, dp(8), 0, 0) }
            lotRow.addView(priceBox(if (halfRisk) "Est. lot size (half risk)" else "Est. lot size", lotSizeStr, AMBER, 1f))
            lotRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 2f) })
            card.addView(lotRow)
        } else if (!isPending) {
            // History details: closing price, duration and R result, shown only when the backend provides them.
            var exit = Double.NaN
            for (k in listOf("exit_price", "close_price", "closed_price", "exit")) {
                val v = s.num(k)
                if (!v.isNaN()) { exit = v; break }
            }
            val dur = durationText(whenRaw, s.str("closed_at"))
            val rMult = s.num("r_multiple")
            if (!exit.isNaN() || dur != null || !rMult.isNaN()) {
                val hr = row().apply { setPadding(0, dp(8), 0, 0) }
                hr.addView(priceBox("Close", if (exit.isNaN()) "—" else formatPrice(symbol, exit), Color.WHITE, 1f))
                hr.addView(priceBox("Duration", dur ?: "—", Color.WHITE, 1f))
                hr.addView(priceBox("Result (R)",
                    if (rMult.isNaN()) "—" else String.format(Locale.US, "%+.2fR", rMult),
                    if (rMult.isNaN()) Color.WHITE else if (rMult >= 0) GREEN else RED, 1f))
                card.addView(hr)
            }
        }

        val breakdown = s.optJSONObject("breakdown")
        if (breakdown != null) {
            val divider = View(this).apply {
                setBackgroundColor(STROKE)
                layoutParams = LinearLayout.LayoutParams(MATCH, dp(1)).also { it.topMargin = dp(12); it.bottomMargin = dp(10) }
            }
            card.addView(divider)

            fun addBreakdownRow(label: String, score: Int, max: Int) {
                val r = row().apply { setPadding(0, dp(3), 0, dp(3)) }
                r.addView(makeText(label, 11f, Color.WHITE, true).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
                r.addView(makeText("$score/$max", 11f, if (score >= (max * 0.7)) GREEN else if (score >= (max * 0.4)) AMBER else RED, true))
                card.addView(r)
            }

            // Maximums match the engine: 20+20+20+15+5+10+10 = 100
            addBreakdownRow("HTF alignment", breakdown.optInt("htf", 0), 20)
            addBreakdownRow("Liquidity", breakdown.optInt("liquidity", 0), 20)
            addBreakdownRow("Market structure", breakdown.optInt("structure", 0), 20)
            addBreakdownRow("FVG / OB confirmation", breakdown.optInt("fvg_ob", 0), 15)
            addBreakdownRow("Supply / Demand bonus", breakdown.optInt("supply_demand", 0), 5)
            addBreakdownRow("Premium / Discount", breakdown.optInt("premium_discount", 0), 10)
            addBreakdownRow("Session", breakdown.optInt("session", 0), 10)

            card.addView(makeText("Confluence score only, not a prediction or measured win probability.", 9f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        } else {
            val conf = s.optJSONArray("confluence")
            if (conf != null && conf.length() > 0) {
                val items = ArrayList<String>()
                for (i in 0 until minOf(conf.length(), 5)) {
                    val item = conf.opt(i)
                    val text = when (item) { is String -> item; is JSONObject -> item.str("label").ifEmpty { item.str("text") }; else -> "" }
                    if (text.isNotBlank()) items.add("✓ $text")
                }
                if (items.isNotEmpty()) card.addView(makeText(items.joinToString("    "), 10f, SOFT).apply { setPadding(0, dp(10), 0, 0) })
            }
        }

        val bottom = row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0) }

        val backendStatus = s.str("status").uppercase(Locale.US).replace('_', ' ')
        val resultText = s.str("result").uppercase(Locale.US)
        val statusText = when (phase) {
            Phase.WATCH -> "● WATCHLIST"
            Phase.WAITING -> "● WAITING ENTRY"
            Phase.ACTIVE -> "● ACTIVE" + if (tpHit > 0) " · TP$tpHit ✓" else ""
            Phase.WIN -> if (tpHit > 0) "● WIN (TP$tpHit)" else "● WIN"
            Phase.LOSS -> "● LOSS"
            Phase.CLOSED -> "● " + resultText.ifEmpty { backendStatus.ifEmpty { "CLOSED" } }
        }
        bottom.addView(makeText(statusText, 11f, pColor, true).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
        val btnChart = makeText("📈 View Chart", 11f, Color.WHITE, true).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x40), dpf(10f), PURPLE)
            gravity = Gravity.CENTER
        }
        applyBounce(btnChart)
        btnChart.setOnClickListener { openChartFor(symbol, direction, entry, sl, tps, tf) }
        bottom.addView(btnChart)
        card.addView(bottom)

        card.alpha = 0f; card.translationX = dpf(20f); container.addView(card)
        card.animate().alpha(1f).translationX(0f).setStartDelay(index * 50L).setDuration(300).start()
    }

    // ---------------- HOME ----------------

    private fun homeCard(title: String): LinearLayout {
        val c = col()
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        c.background = roundedBg(CARD, dpf(14f), STROKE)
        c.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(12) }
        c.addView(makeText(title, 11f, MUTED, true).apply { setPadding(0, 0, 0, dp(8)) })
        homeCards.addView(c)
        return c
    }

    private fun periodPips(): Triple<Double?, Double?, Double?> {
        val now = System.currentTimeMillis()
        var d = 0.0; var w = 0.0; var m = 0.0
        var hd = false; var hw = false; var hm = false
        for (i in 0 until allCompleted.length()) {
            val o = allCompleted.optJSONObject(i) ?: continue
            val p = pipsForSignal(o) ?: continue
            val raw = o.str("closed_at").ifEmpty { o.str("created_at").ifEmpty { o.str("time").ifEmpty { o.str("timestamp") } } }
            val t = parseIso(raw)?.time ?: continue
            val age = now - t
            if (age <= DAY_MS) { d += p.pips; hd = true }
            if (age <= 7 * DAY_MS) { w += p.pips; hw = true }
            if (age <= 30 * DAY_MS) { m += p.pips; hm = true }
        }
        return Triple(if (hd) d else null, if (hw) w else null, if (hm) m else null)
    }

    private fun renderHome() {
        homeCards.removeAllViews()
        renderMarketCards()

        // ---- Account (manual entry only; no broker connected) ----
        val acc = homeCard("ACCOUNT")
        if (accountBalance > 0) {
            val r = row()
            r.addView(priceBox("Balance (manual)", String.format(Locale.US, "\$%,.2f", accountBalance), Color.WHITE, 1f))
            r.addView(priceBox("Risk / trade", String.format(Locale.US, "%.1f%%", riskPercent), PURPLE_L, 1f))
            r.addView(priceBox("Risk amount", String.format(Locale.US, "\$%,.2f", accountBalance * riskPercent / 100.0), AMBER, 1f))
            acc.addView(r)
        } else {
            acc.addView(makeText(
                "No broker account connected, so equity, drawdown and open positions are not available. Tap ⚙ to enter a balance for position sizing only.",
                12f, SOFT
            ))
        }
        val (d, w, m) = periodPips()
        fun pv(x: Double?): String = if (x == null) "—" else fmtPips(x)
        fun pc(x: Double?): Int = if (x == null) Color.WHITE else if (x >= 0) GREEN else RED
        val perf = row().apply { setPadding(0, dp(10), 0, 0) }
        perf.addView(priceBox("Today (pips)", pv(d), pc(d), 1f))
        perf.addView(priceBox("7 days (pips)", pv(w), pc(w), 1f))
        perf.addView(priceBox("30 days (pips)", pv(m), pc(m), 1f))
        acc.addView(perf)
        acc.addView(makeText("Pips come from closed signal history, after partial closes and breakeven.", 9f, MUTED).apply { setPadding(0, dp(6), 0, 0) })

        // ---- AI intelligence overview ----
        val ai = homeCard("AI INTELLIGENCE")
        val (nActive, nWaiting, nWatch) = phaseCounts(allPending)
        var buys = 0; var sells = 0
        var best: JSONObject? = null
        var bestC = -1
        for (i in 0 until allPending.length()) {
            val o = allPending.optJSONObject(i) ?: continue
            if (phaseOf(o, true) == Phase.WATCH) continue // watchlist isn't tradable, so it doesn't count toward bias or "strongest"
            val dir = o.str("direction").uppercase(Locale.US)
            if (dir == "BUY") buys++ else if (dir == "SELL") sells++
            val c = confOf(o) ?: -1
            if (best == null || c > bestC) { best = o; bestC = c }
        }
        val total = buys + sells
        val line1 = row()
        line1.addView(priceBox("Active trades", nActive.toString(), if (nActive > 0) GREEN else Color.WHITE, 1f))
        line1.addView(priceBox("Waiting entry", nWaiting.toString(), if (nWaiting > 0) AMBER else Color.WHITE, 1f))
        line1.addView(priceBox("Watchlist", nWatch.toString(), if (nWatch > 0) PURPLE_L else Color.WHITE, 1f))
        ai.addView(line1)
        val line1b = row().apply { setPadding(0, dp(8), 0, 0) }
        line1b.addView(priceBox("Buy / Sell", "$buys / $sells", Color.WHITE, 1f))
        line1b.addView(priceBox(
            "Signals today",
            if (dailyCount >= 0) "$dailyCount / $dailyTarget" else "—",
            if (dailyCount >= dailyTarget) GREEN else AMBER,
            1f
        ))
        line1b.addView(priceBox("Session", sessionShort, PURPLE_L, 2f))
        ai.addView(line1b)
        if (total > 0) {
            val bar = row()
            bar.layoutParams = LinearLayout.LayoutParams(MATCH, dp(8)).also { it.topMargin = dp(10); it.bottomMargin = dp(4) }
            bar.addView(View(this).apply { setBackgroundColor(GREEN); layoutParams = LinearLayout.LayoutParams(0, MATCH, buys.toFloat()) })
            bar.addView(View(this).apply { setBackgroundColor(RED); layoutParams = LinearLayout.LayoutParams(0, MATCH, sells.toFloat()) })
            ai.addView(bar)
        }
        val b = best
        val strongest = if (b != null) {
            val head = b.str("symbol").uppercase(Locale.US) + " " + b.str("direction").uppercase(Locale.US)
            if (bestC >= 0) "$head · $bestC% confluence" else head
        } else "None. NO TRADE is a valid decision."
        val line2 = row().apply { setPadding(0, dp(8), 0, 0) }
        line2.addView(priceBox("Strongest setup", strongest, if (b != null) GREEN else MUTED, 2f))
        line2.addView(priceBox("AI scan", if (hasData) "Scanning · $lastOkTime" else "Offline", if (hasData) GREEN else RED, 1.4f))
        ai.addView(line2)
        ai.addView(makeText("Bias counts only tradable setups (active + waiting), not the watchlist. It is not a market forecast.", 9f, MUTED).apply { setPadding(0, dp(6), 0, 0) })

        // ---- Best opportunities (tradable setups only, live trades first) ----
        val opp = homeCard("BEST AI OPPORTUNITIES")
        val list = ArrayList<JSONObject>()
        for (i in 0 until allPending.length()) {
            val o = allPending.optJSONObject(i) ?: continue
            if (phaseOf(o, true) != Phase.WATCH) list.add(o)
        }
        val top3 = list.sortedWith(
            compareBy<JSONObject> { if (phaseOf(it, true) == Phase.ACTIVE) 0 else 1 }
                .thenByDescending { confOf(it) ?: -1 }
        ).take(3)
        if (top3.isEmpty()) {
            val msg = if (nWatch > 0) "No tradable setups yet. $nWatch setup(s) on the watchlist are still forming. See the Signals tab."
            else "No active setups right now. The engine only publishes a signal when conditions are good."
            opp.addView(makeText(msg, 12f, SOFT))
        }
        for (o in top3) {
            val sym = o.str("symbol").uppercase(Locale.US)
            val dir = o.str("direction").uppercase(Locale.US)
            val tf = o.str("timeframe")
            val entry = o.num("entry")
            val sl = slOf(o)
            val tps = o.tps()
            val ph = phaseOf(o, true)
            val acc2 = if (dir == "BUY") GREEN else if (dir == "SELL") RED else MUTED
            val item = col()
            item.setPadding(dp(10), dp(10), dp(10), dp(10))
            item.background = roundedBg(Color.parseColor("#1B2130"), dpf(10f), ColorUtils.setAlphaComponent(phaseColor(ph), 0x80))
            item.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(8) }
            val head = row().apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(makeText(sym, 15f, Color.WHITE, true))
            head.addView(badge(dir, acc2, Color.BLACK))
            if (tf.isNotEmpty()) head.addView(badge(TF_LABELS[tfKey(tf) ?: ""] ?: tf, Color.parseColor("#2A3449"), Color.WHITE))
            val q = o.str("quality").uppercase(Locale.US)
            if (q == "B-GRADE") head.addView(badge("B-GRADE", ColorUtils.setAlphaComponent(AMBER, 0x40), AMBER))
            else confOf(o)?.let { head.addView(badge("$it%", ColorUtils.setAlphaComponent(PURPLE, 0x55), PURPLE_L)) }
            head.addView(badge(if (ph == Phase.ACTIVE) "ACTIVE" else "WAITING ENTRY", ColorUtils.setAlphaComponent(phaseColor(ph), 0x40), phaseColor(ph)))
            item.addView(head)
            val rr = if (tps.isNotEmpty()) checkLevels(dir, entry, sl, tps[0]).first else null
            val lv = row().apply { setPadding(0, dp(8), 0, 0) }
            lv.addView(priceBox(if (ph == Phase.ACTIVE) "Entry" else "Entry zone", formatPrice(sym, entry), Color.WHITE, 1f))
            lv.addView(priceBox("SL", formatPrice(sym, sl), RED, 1f))
            lv.addView(priceBox("TP1", if (tps.isNotEmpty()) formatPrice(sym, tps[0]) else "—", GREEN, 1f))
            lv.addView(priceBox("R:R", rr?.let { String.format(Locale.US, "1:%.1f", it) } ?: "—", PURPLE_L, 1f))
            item.addView(lv)
            applyBounce(item)
            item.setOnClickListener { openChartFor(sym, dir, entry, sl, tps, tf) }
            opp.addView(item)
        }
    }
    // ---------------- helpers ----------------

    private fun formatPrice(symbol: String, v: Double): String {
        if (v.isNaN() || v == 0.0 || v.isInfinite()) return "—"
        val decimals = when {
            symbol.contains("XAU") -> 2
            symbol.contains("BTC") -> 2
            symbol.contains("JPY") -> 3
            else -> 5
        }
        return String.format(Locale.US, "%.${decimals}f", v)
    }

    private fun parseIso(iso: String): Date? {
        if (iso.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (p in patterns) {
            try {
                val parser = SimpleDateFormat(p, Locale.US); parser.timeZone = TimeZone.getTimeZone("UTC")
                val d = parser.parse(iso)
                if (d != null) return d
            } catch (_: Exception) {}
        }
        return null
    }

    private fun formatTime(iso: String): String {
        val d = parseIso(iso) ?: return iso
        return SimpleDateFormat("dd MMM yyyy  HH:mm", Locale.getDefault()).format(d)
    }

    private fun addEmptyText(container: LinearLayout, text: String) {
        val tv = makeText(text, 14f, MUTED)
        tv.gravity = Gravity.CENTER; tv.setPadding(0, dp(24), 0, dp(24))
        tv.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        container.addView(tv)
    }

    private fun renderNews(json: JSONObject) {
        val news = json.optJSONArray("news")
        newsContainer.removeAllViews()
        if (news == null) { tvNewsStatus.text = "No news data from the backend yet."; return }
        if (news.length() == 0) { tvNewsStatus.text = "No news items returned."; return }
        tvNewsStatus.text = "Economic calendar · Kenya time (EAT)"
        for (i in 0 until news.length()) {
            val n = news.optJSONObject(i) ?: continue
            val title = n.str("title").ifEmpty { n.str("event") }
            if (title.isEmpty()) continue
            val parts = ArrayList<String>()
            for (k in listOf("currency", "impact", "time", "source")) n.str(k).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
            val box = col(); box.setPadding(0, dp(8), 0, dp(4))
            box.addView(makeText(title, 13f, Color.WHITE, true))
            if (parts.isNotEmpty()) box.addView(makeText(parts.joinToString(" · "), 11f, MUTED))
            val cat = n.str("category_label")
            val prev = n.str("previous"); val fc = n.str("forecast"); val actual = n.str("actual")
            if (cat.isNotEmpty() || prev.isNotEmpty() || fc.isNotEmpty() || actual.isNotEmpty()) {
                box.addView(makeText((if (cat.isNotEmpty()) "$cat · " else "") +
                    "Previous ${prev.ifEmpty { "—" }} · Forecast ${fc.ifEmpty { "—" }} · Actual ${actual.ifEmpty { "—" }}", 10f, SOFT))
            }
            val minsUntil = if (n.isNull("minutes_until")) null else n.optInt("minutes_until")
            if (minsUntil != null && minsUntil in 0..60) box.addView(makeText("⚠ Due in $minsUntil min: dangerous volatility possible", 10f, AMBER, true))
            newsContainer.addView(box)
        }
    }

    private fun updateSessionPanel() {
        val mk = marketJson
        if (mk != null) {
            val names = ArrayList<String>()
            val ss = mk.optJSONArray("sessions")
            if (ss != null) for (i in 0 until ss.length()) { val x = ss.getJSONObject(i); if (x.optBoolean("active", false)) names.add(x.optString("name")) }
            val closedNow = mk.optBoolean("closed", false)
            sessionShort = if (closedNow) "Closed" else if (names.isEmpty()) "Quiet" else names.joinToString(" · ")
            tvSessionShort.text = if (closedNow) "Market closed" else sessionShort
            tvSession.text = mk.optString("headline") + "\nKenya time: " + (mk.optJSONObject("eat")?.optString("clock") ?: "—") + " EAT"
            return
        }
        val now = System.currentTimeMillis()
        fun cal(tz: String): Calendar = Calendar.getInstance(TimeZone.getTimeZone(tz)).also { it.timeInMillis = now }
        val utc = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(now))
        val ny = cal("America/New_York")
        val dow = ny.get(Calendar.DAY_OF_WEEK)
        val nyMin = ny.get(Calendar.HOUR_OF_DAY) * 60 + ny.get(Calendar.MINUTE)
        val closed = dow == Calendar.SATURDAY || (dow == Calendar.FRIDAY && nyMin >= 17 * 60) || (dow == Calendar.SUNDAY && nyMin < 17 * 60)
        if (closed) {
            tvSession.text = "Forex market closed (weekend)\nUTC now: $utc"
            sessionShort = "Closed"
            tvSessionShort.text = "Market closed"
            return
        }
        val defs = listOf(Triple("Sydney", "Australia/Sydney", 7..15), Triple("Tokyo", "Asia/Tokyo", 9..17), Triple("London", "Europe/London", 8..16), Triple("New York", "America/New_York", 8..16))
        val active = defs.filter { cal(it.second).get(Calendar.HOUR_OF_DAY) in it.third }.map { it.first }
        val overlap = if ("London" in active && "New York" in active) "\nLondon–New York overlap active." else ""
        tvSession.text = "Active sessions: " + (if (active.isEmpty()) "none" else active.joinToString(", ")) + overlap + "\nUTC now: $utc"
        sessionShort = if (active.isEmpty()) "Quiet" else active.joinToString(" · ")
        tvSessionShort.text = sessionShort
    }

    // ---------------- Brain copy on the phone ----------------

    private fun brainFile() = File(filesDir, "sky_brain.json")

    /** Saves a copy of what the brain has learned to the phone's private storage. */
    private fun syncBrain() {
        thread {
            try {
                val r = httpGet("/api/brain")
                if (r.first in 200..299 && JSONObject(r.second).optBoolean("ok", false)) brainFile().writeText(r.second)
            } catch (_: Exception) {}
        }
    }

    /** Used when there is no connection: answers from the saved copy. */
    private fun offlineBrainReply(): String? {
        return try {
            val f = brainFile()
            if (!f.exists()) return null
            val j = JSONObject(f.readText())
            val lines = ArrayList<String>()
            lines.add("You're offline. This is the copy saved on your phone (updated ${j.optString("updatedAt", "unknown")}):")
            val lessons = j.optJSONArray("lessons")
            if (lessons != null) for (i in 0 until minOf(lessons.length(), 6)) lines.add("• " + lessons.optString(i))
            val notes = j.optJSONArray("notes")
            if (notes != null && notes.length() > 0) {
                lines.add("")
                lines.add("Your notes:")
                for (i in 0 until minOf(notes.length(), 8)) lines.add("• " + notes.getJSONObject(i).optString("text"))
            }
            lines.joinToString("\n")
        } catch (_: Exception) { null }
    }

    // ---------------- Market dashboard: sessions (Kenya time), activity, dead zone, rankings ----------------

    private var marketJson: JSONObject? = null
    private var tvClockMain: TextView? = null
    private var tvClockDate: TextView? = null
    private val eatClockFmt by lazy { SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("Africa/Nairobi") } }
    private val eatDateFmt by lazy { SimpleDateFormat("EEE dd MMM yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("Africa/Nairobi") } }
    private val eatShortFmt by lazy { SimpleDateFormat("dd MMM HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Africa/Nairobi") } }

    /** Ticks the Kenya-time clock every second while the app is open. */
    private val clockRunnable = object : Runnable {
        override fun run() {
            val d = Date()
            tvClockMain?.text = eatClockFmt.format(d) + " EAT"
            tvClockDate?.text = eatDateFmt.format(d)
            handler.postDelayed(this, 1000)
        }
    }

    private fun formatEat(iso: String): String {
        val d = parseIso(iso) ?: return iso
        return eatShortFmt.format(d) + " EAT"
    }

    private fun conditionColor(key: String): Int = when (key) {
        "DEAD_ZONE" -> RED
        "LOW_ACTIVITY" -> AMBER
        "NORMAL" -> GREEN
        "HIGH_ACTIVITY" -> BLUE
        "NEWS_VOLATILITY" -> Color.parseColor("#FFD54F")
        else -> MUTED
    }

    private fun fetchMarket() {
        thread {
            try {
                val r = httpGet("/api/market")
                if (r.first in 200..299) {
                    val j = JSONObject(r.second)
                    if (j.optBoolean("ok", false)) runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        marketJson = j
                        updateSessionPanel()
                        if (homeSection.visibility == View.VISIBLE) renderHome()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun noticeBox(text: String, color: Int): TextView =
        makeText(text, 12f, color, true).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBg(ColorUtils.setAlphaComponent(color, 0x22), dpf(10f), ColorUtils.setAlphaComponent(color, 0x88))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(8) }
        }

    private fun renderMarketCards() {
        val m = marketJson
        val closed = m?.optBoolean("closed", false) ?: false

        // ---- 1. MARKET CLOCK: Kenya time, four sessions, overlap, upcoming sessions ----
        val clock = homeCard("MARKET CLOCK · KENYA TIME (EAT)")
        val nowDate = Date()
        val big = makeText(eatClockFmt.format(nowDate) + " EAT", 30f, Color.WHITE, true)
        val dateLine = makeText(eatDateFmt.format(nowDate), 12f, MUTED)
        tvClockMain = big; tvClockDate = dateLine
        clock.addView(big); clock.addView(dateLine)
        if (m == null) {
            clock.addView(makeText("Loading sessions from the server…", 12f, SOFT).apply { setPadding(0, dp(8), 0, 0) })
        } else {
            clock.addView(makeText(m.optString("headline", ""), 15f, if (closed) RED else PURPLE_L, true).apply { setPadding(0, dp(8), 0, dp(6)) })
            val sessions = m.optJSONArray("sessions")
            if (sessions != null) for (i in 0 until sessions.length()) {
                val sx = sessions.getJSONObject(i)
                val on = sx.optBoolean("active", false)
                val line = row().apply { setPadding(0, dp(4), 0, dp(4)); gravity = Gravity.CENTER_VERTICAL }
                line.addView(makeText(if (on) "●" else "○", 14f, if (on) GREEN else MUTED, true).apply { setPadding(0, 0, dp(10), 0) })
                val box = col().apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) }
                box.addView(makeText(sx.optString("name"), 13f, Color.WHITE, true))
                val detail = if (on) "Open since ${sx.optString("opened_label")} · closes ${sx.optString("closes_label")}" else "Opens ${sx.optString("opens_label")}"
                box.addView(makeText(detail, 10f, MUTED))
                line.addView(box)
                clock.addView(line)
            }
            val ov = m.optJSONObject("overlap")
            if (ov != null) {
                clock.addView(noticeBox("🔥 ${ov.optString("name")} · until ${ov.optString("end_label")}\n${ov.optString("note")}", GREEN))
            } else if (!closed) {
                val overlaps = m.optJSONArray("overlaps")
                var nextName = ""; var nextAt = ""; var best = Int.MAX_VALUE
                if (overlaps != null) for (i in 0 until overlaps.length()) {
                    val o = overlaps.getJSONObject(i)
                    if (o.isNull("minutes_to_start")) continue
                    val mins = o.optInt("minutes_to_start", Int.MAX_VALUE)
                    if (mins < best) { best = mins; nextName = o.optString("name"); nextAt = o.optString("start_label") }
                }
                if (nextName.isNotEmpty()) clock.addView(makeText("Next overlap: $nextName at $nextAt", 11f, SOFT).apply { setPadding(0, dp(6), 0, 0) })
            }
            if (closed) clock.addView(noticeBox("⛔ Forex market closed. Reopens ${m.optString("next_market_open_label")}", RED))
            val pri = m.optJSONArray("priority_pairs")
            if (pri != null && pri.length() > 0 && !closed) {
                val names = ArrayList<String>()
                for (i in 0 until pri.length()) names.add(pri.optString(i))
                clock.addView(makeText("Priority pairs now: ${names.joinToString(", ")} (extra attention only; every pair is still analysed)", 10f, MUTED).apply { setPadding(0, dp(6), 0, 0) })
            }
            val warn = m.optJSONObject("warning")
            if (warn != null && warn.optBoolean("active", false)) clock.addView(noticeBox("⚠ ${warn.optString("text")}", AMBER))
        }

        // ---- 2. MARKET ACTIVITY: five conditions, Dead Zone warning, scanner status ----
        val act = homeCard("MARKET ACTIVITY")
        val mc = m?.optJSONObject("market")
        if (m == null) act.addView(makeText("Waiting for the first market reading…", 12f, SOFT))
        else if (closed) act.addView(makeText("The market is closed, so there is nothing to measure.", 12f, SOFT))
        else if (mc == null) act.addView(makeText("No reading yet. It is recorded when each new 15-minute candle arrives.", 12f, SOFT))
        else {
            val key = mc.optString("condition")
            val condCol = conditionColor(key)
            act.addView(makeText("  ${mc.optString("label")}  ", 17f, Color.BLACK, true).apply {
                background = roundedBg(condCol, dpf(10f)); setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
            })
            act.addView(makeText(mc.optString("advice"), 12f, SOFT).apply { setPadding(0, dp(6), 0, 0) })
            if (key == "DEAD_ZONE") act.addView(noticeBox("DEAD ZONE DETECTED\nWeak signals are stopped. Wait for better conditions. Scanning resumes automatically when the market wakes up.", RED))
            val reasons = mc.optJSONArray("reasons")
            if (reasons != null) for (i in 0 until minOf(reasons.length(), 3)) act.addView(makeText("• " + reasons.optString(i), 11f, MUTED).apply { setPadding(0, dp(3), 0, 0) })
            val pairs = m.optJSONObject("pairs")
            if (pairs != null) {
                val list = col().apply { setPadding(0, dp(8), 0, 0) }
                val keys = pairs.keys()
                while (keys.hasNext()) {
                    val sym = keys.next()
                    val p = pairs.getJSONObject(sym)
                    val line = row().apply { setPadding(0, dp(2), 0, dp(2)) }
                    line.addView(makeText("● ", 12f, conditionColor(p.optString("condition")), true))
                    line.addView(makeText(sym, 12f, Color.WHITE, true).apply { layoutParams = LinearLayout.LayoutParams(dp(78), WRAP) })
                    line.addView(makeText(p.optString("label"), 11f, MUTED))
                    list.addView(line)
                }
                act.addView(list)
            }
        }
        val scan = m?.optJSONObject("scan")
        if (scan != null) {
            val at = scan.optString("at")
            act.addView(makeText("Scanner: ${scan.optString("status")}" + (if (at.isNotEmpty()) " · last run ${formatEat(at)}" else "") +
                (if (!scan.isNull("reason")) "\n${scan.optString("reason")}" else ""), 10f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        }
        act.addView(makeText("Measured from real candles (volatility, range, trend efficiency, tick volume). Spread is not measured: the data feed has no bid/ask.", 9f, MUTED).apply { setPadding(0, dp(4), 0, 0) })

        // ---- 3. PAIR RANKINGS and the best valid opportunity ----
        val rk = homeCard("PAIR RANKINGS")
        val ranking = m?.optJSONArray("ranking")
        val bestObj = m?.optJSONObject("best")
        if (bestObj != null) {
            val dirCol = if (bestObj.optString("direction") == "BUY") GREEN else RED
            rk.addView(noticeBox("BEST OPPORTUNITY\n${bestObj.optString("symbol")} ${bestObj.optString("direction")} · ${bestObj.optString("timeframe")} · ${bestObj.optInt("rank")} pts · up to 1:${bestObj.optDouble("rr", 0.0)}", dirCol))
        } else {
            rk.addView(noticeBox(m?.optString("no_trade_text", "NO TRADE — WAITING FOR A VALID SETUP.") ?: "NO TRADE — WAITING FOR A VALID SETUP.", PURPLE_L))
        }
        if (ranking != null) for (i in 0 until minOf(ranking.length(), 8)) {
            val r = ranking.getJSONObject(i)
            val status = when (r.optString("status")) { "SETUP_FOUND" -> "${r.optString("direction")} signal"; "SETUP_FORMING" -> "forming"; else -> "no setup" }
            val line = row().apply { setPadding(0, dp(5), 0, dp(5)); gravity = Gravity.CENTER_VERTICAL }
            line.addView(makeText("${i + 1}", 12f, MUTED, true).apply { layoutParams = LinearLayout.LayoutParams(dp(22), WRAP) })
            line.addView(makeText(r.optString("symbol"), 13f, Color.WHITE, true).apply { layoutParams = LinearLayout.LayoutParams(dp(82), WRAP) })
            val mid = col().apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) }
            mid.addView(makeText(status, 12f, if (r.optInt("tier") == 2) GREEN else if (r.optInt("tier") == 1) PURPLE_L else MUTED, true))
            mid.addView(makeText(r.optString("conditionLabel", ""), 9f, MUTED))
            line.addView(mid)
            line.addView(makeText("${r.optInt("rank")} pts", 12f, Color.WHITE, true))
            rk.addView(line)
        }
        rk.addView(makeText("Ranked by setup quality, risk/reward, trend strength, liquidity and volatility, a small session bonus and news risk. A session never lifts a weak setup above a stronger one.", 9f, MUTED).apply { setPadding(0, dp(6), 0, 0) })

        // ---- 4. MARKET TREND OVERVIEW ----
        val trendCard = homeCard("MARKET TREND OVERVIEW")
        val pairs2 = m?.optJSONObject("pairs")
        if (pairs2 == null || pairs2.length() == 0) {
            trendCard.addView(makeText("No trend data yet.", 12f, SOFT))
        } else {
            var up = 0; var down = 0; var flat = 0
            val labels = col()
            val keys2 = pairs2.keys()
            while (keys2.hasNext()) {
                val sym = keys2.next()
                val p = pairs2.getJSONObject(sym)
                val t = p.optString("trend")
                val htf = p.optString("htf")
                val arrow = when (t) { "bullish" -> "▲"; "bearish" -> "▼"; else -> "▬" }
                when (t) { "bullish" -> up++; "bearish" -> down++; else -> flat++ }
                val tc = when (t) { "bullish" -> GREEN; "bearish" -> RED; else -> MUTED }
                val line = row().apply { setPadding(0, dp(2), 0, dp(2)) }
                line.addView(makeText("$arrow ", 12f, tc, true))
                line.addView(makeText(sym, 12f, Color.WHITE, true).apply { layoutParams = LinearLayout.LayoutParams(dp(78), WRAP) })
                line.addView(makeText(if (t.isEmpty()) "—" else t + (if (htf.isNotEmpty() && htf != "null") " · higher timeframe $htf" else ""), 11f, MUTED))
                labels.addView(line)
            }
            trendCard.addView(makeText("$up bullish · $down bearish · $flat unclear", 13f, Color.WHITE, true).apply { setPadding(0, 0, 0, dp(6)) })
            trendCard.addView(labels)
        }
    }

    // ---------------- Bigger chat + marked chart pictures ----------------

    // The last few messages are sent with each question so follow-ups ("what about 4 hour?") make sense.
    private val chatHistory = ArrayList<Pair<String, String>>()

    private var chatOpen = false
    private var savedScrollVis = View.VISIBLE
    private var savedChartVis = View.GONE

    /**
     * Opens the chat as a big panel that fills the whole area under the prices (the Home/Signals/Chart
     * content is hidden while you chat), or closes it and brings that content back.
     */
    private fun setChatOpen(open: Boolean) {
        if (open == chatOpen) { if (open) chatPanel.visibility = View.VISIBLE; return }
        chatOpen = open
        if (open) {
            savedScrollVis = scrollMain.visibility
            savedChartVis = chartSection.visibility
            scrollMain.visibility = View.GONE
            chartSection.visibility = View.GONE
            chatPanel.visibility = View.VISIBLE
            val lp = chatPanel.layoutParams
            if (lp is LinearLayout.LayoutParams) { lp.height = 0; lp.weight = 1f }
            else if (lp != null) lp.height = (resources.displayMetrics.heightPixels * 0.7).toInt()
            if (lp != null) chatPanel.layoutParams = lp
            val slp = chatScroll.layoutParams
            if (slp is LinearLayout.LayoutParams) { slp.height = 0; slp.weight = 1f; chatScroll.layoutParams = slp }
            navChat.setTextColor(PURPLE_L)
            scrollChatToBottom()
        } else {
            chatPanel.visibility = View.GONE
            scrollMain.visibility = savedScrollVis
            chartSection.visibility = savedChartVis
            navChat.setTextColor(MUTED)
        }
    }

    private fun addImageButton(path: String) {
        val b = makeText("🖼  Open marked chart", 14f, Color.WHITE, true).apply {
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x55), dpf(14f), PURPLE)
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.gravity = Gravity.START; it.bottomMargin = dp(8) }
        }
        applyBounce(b)
        b.setOnClickListener { showImageDialog(path) }
        chatContainer.addView(b)
        scrollChatToBottom()
    }

    /** Full-screen viewer for the explained trade picture. Pinch to zoom. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun showImageDialog(path: String) {
        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val frame = FrameLayout(this).apply { setBackgroundColor(BG) }
        val wv = WebView(this).apply {
            setBackgroundColor(BG)
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        }
        val loader = ProgressBar(this)
        val note = makeText("Drawing the chart…", 13f, SOFT).apply {
            gravity = Gravity.CENTER; setPadding(dp(22), dp(70), dp(22), dp(20))
        }
        val close = makeText("✕", 22f, Color.WHITE, true).apply {
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = roundedBg(ColorUtils.setAlphaComponent(Color.BLACK, 0xAA), dpf(20f))
            setOnClickListener { dialog.dismiss() }
        }
        frame.addView(wv, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(loader, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
        frame.addView(note, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
        frame.addView(close, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).also { it.topMargin = dp(36); it.marginEnd = dp(12) })
        dialog.setContentView(frame)
        dialog.setOnDismissListener { try { wv.destroy() } catch (_: Exception) {} }
        dialog.show()

        thread {
            var body = ""
            var err: String? = null
            try {
                val r = httpGet(path, 30000)
                if (r.first in 200..299 && r.second.trimStart().startsWith("<svg")) body = r.second
                else err = "Couldn't draw the chart (HTTP ${r.first}). ${r.second.take(160)}"
            } catch (e: Exception) { err = e.message ?: "Network error" }
            runOnUiThread {
                loader.visibility = View.GONE
                if (!dialog.isShowing) return@runOnUiThread
                if (err != null) { note.text = err; note.setTextColor(AMBER) }
                else {
                    note.visibility = View.GONE
                    val html = "<html><head><meta name='viewport' content='width=device-width, initial-scale=1, minimum-scale=0.5, maximum-scale=6, user-scalable=yes'></head>" +
                        "<body style='margin:0;background:#0B0E14'>$body</body></html>"
                    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                }
            }
        }
    }

    // ---------------- AI chat ----------------

    private fun buildChatQuick() {
        val items = listOf(
            "Analyse XAUUSD", "Scan All Markets", "Find High-Quality Setups",
            "Explain Latest Signal", "Show Trade Chart", "Analyse Market Structure", "Review Performance"
        )
        for (label in items) {
            val c = makeText(label, 11f, Color.WHITE, true).apply {
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = roundedBg(ColorUtils.setAlphaComponent(PURPLE, 0x40), dpf(14f), PURPLE)
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.marginEnd = dp(6) }
            }
            applyBounce(c)
            c.setOnClickListener {
                val prompt = quickPrompt(label)
                if (prompt != null) sendChat(prompt)
                else addBubble("There is no active signal to explain right now.", isUser = false)
            }
            chatQuick.addView(c)
        }
    }

    private fun quickPrompt(label: String): String? = when (label) {
        "Analyse XAUUSD" ->
            "Analyse XAUUSD with Smart Money Concepts on M15 with H1/H4 context: structure, key levels, and whether a trade is justified. Say NO TRADE if conditions are poor."
        "Scan All Markets" ->
            "Scan XAUUSD, EURUSD, GBPUSD, USDJPY, AUDUSD, USDCAD, USDCHF and NZDUSD. Rank them by setup quality and say NO TRADE where conditions are poor."
        "Find High-Quality Setups" ->
            "List only high-quality SMC setups right now with entry, stop loss, take profits and reasons. If there are none, say so."
        "Explain Latest Signal" -> latestSignalPrompt()
        "Show Trade Chart" -> "Show me the marked chart of the latest trade with explanations."
        "Analyse Market Structure" ->
            "Analyse the current market structure (BOS, CHoCH, liquidity, order blocks) for $selectedSymbol on ${TF_LABELS[selectedTf] ?: selectedTf}."
        "Review Performance" ->
            "Review my signal performance: ${tvCompletedCount.text} closed, ${tvWins.text} wins, ${tvLosses.text} losses, total pips ${tvTotalPips.text}. ${tvWinRate.text}. Point out weaknesses and what to improve. Do not invent numbers."
        else -> null
    }

    private fun latestSignalPrompt(): String? {
        val o = allPending.optJSONObject(0) ?: return null
        val sym = o.str("symbol").uppercase(Locale.US)
        val dir = o.str("direction").uppercase(Locale.US)
        val tf = o.str("timeframe")
        val tps = o.tps().joinToString(", ") { formatPrice(sym, it) }
        val state = when (phaseOf(o, true)) {
            Phase.WATCH -> "watchlist (still forming, not entered)"
            Phase.WAITING -> "waiting for entry"
            else -> "active trade"
        }
        return "Explain this signal and its risks in plain language: $sym $dir $tf ($state), entry ${formatPrice(sym, o.num("entry"))}, " +
            "stop loss ${formatPrice(sym, slOf(o))}, take profits $tps."
    }

    private fun sendChat(override: String? = null) {
        val text = (override ?: etInput.text.toString()).trim()
        if (text.isEmpty()) return
        if (override == null) etInput.setText("")
        setChatOpen(true)
        addBubble(text, isUser = true)
        val typing = addBubble("SKY AI is thinking…", isUser = false)
        btnSend.isEnabled = false

        val histJson = JSONArray()
        for ((role, content) in chatHistory.takeLast(8)) histJson.put(JSONObject().put("role", role).put("content", content.take(600)))

        thread {
            val reply: String = try {
                val c = URL("$BACKEND_BASE/chat").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.connectTimeout = 15000; c.readTimeout = 60000; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (BRAIN_KEY.isNotEmpty()) c.setRequestProperty("X-Sky-Key", BRAIN_KEY)
                c.outputStream.use { it.write(JSONObject().put("message", text).put("history", histJson).toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val s = if (code in 200..299) c.inputStream else c.errorStream
                val body = s?.bufferedReader()?.use { it.readText() } ?: ""
                c.disconnect()
                if (code in 200..299) extractReply(body) else "Server Error: $code"
            } catch (e: Exception) { offlineBrainReply() ?: "Network Error: ${e.message}" }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val marker = Regex("\\[\\[IMAGE:(.+?)\\]\\]").find(reply)
                val shown = if (marker != null) reply.replace(marker.value, "").trim() else reply
                typing.text = shown
                chatHistory.add("user" to text)
                chatHistory.add("assistant" to shown)
                while (chatHistory.size > 12) chatHistory.removeAt(0)
                btnSend.isEnabled = true
                if (marker != null) addImageButton(marker.groupValues[1])
                scrollChatToBottom()
            }
        }
    }

    private fun extractReply(body: String): String {
        if (body.isBlank()) return "(empty reply)"
        return try {
            val j = JSONObject(body)
            val keys = listOf("reply", "response", "text", "message", "answer", "content", "output")
            for (k in keys) { val v = j.optString(k, ""); if (v.isNotBlank() && v != "null") return v }
            body
        } catch (_: Exception) { body }
    }

    private fun addBubble(text: String, isUser: Boolean): TextView {
        val tv = makeText(text, 14f, if (isUser) Color.BLACK else Color.WHITE)
        tv.setPadding(dp(14), dp(10), dp(14), dp(10))
        tv.maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
        if (isUser) tv.background = roundedBg(GREEN, dpf(16f))
        else { tv.background = roundedBg(Color.parseColor("#262626"), dpf(16f), STROKE); tv.setTextIsSelectable(true) }
        tv.layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also {
            it.gravity = if (isUser) Gravity.END else Gravity.START; it.bottomMargin = dp(8)
        }
        chatContainer.addView(tv); scrollChatToBottom()
        return tv
    }

    private fun scrollChatToBottom() { chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) } }
}


