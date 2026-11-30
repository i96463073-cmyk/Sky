package com.sky.agent

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class FxSession(val name: String, val start: Int, val end: Int, val color: Int) {
    fun contains(min: Int): Boolean =
        if (start <= end) min in start until end else (min >= start || min < end)
}

val FX_SESSIONS = listOf(
    FxSession("Sydney", 22 * 60, 7 * 60, Color.parseColor("#2196F3")),
    FxSession("Tokyo", 0, 9 * 60, Color.parseColor("#FF3B5C")),
    FxSession("London", 8 * 60, 17 * 60, Color.parseColor("#00E676")),
    FxSession("New York", 13 * 60, 22 * 60, Color.parseColor("#FFB300"))
)

fun utcMinuteOfDay(): Int {
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
}

/** 24h UTC timeline: one row per session, bright when active, with a white "now" line. */
class SessionBar(context: Context) : View(context) {
    private val d = context.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, w), (100 * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        val left = 64 * d
        val right = width - 6 * d
        val bw = right - left
        val top = 16 * d
        val rowH = 14 * d
        val gap = 6 * d
        val now = utcMinuteOfDay()

        p.textSize = 9 * d
        p.color = Color.parseColor("#8A93A6")
        p.textAlign = Paint.Align.CENTER
        for (h in listOf(0, 6, 12, 18, 24)) {
            c.drawText(String.format(Locale.US, "%02d", h), left + bw * h / 24f, 10 * d, p)
        }

        FX_SESSIONS.forEachIndexed { i, s ->
            val y = top + i * (rowH + gap)
            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#1B2130")
            r.set(left, y, right, y + rowH)
            c.drawRoundRect(r, 4 * d, 4 * d, p)

            val active = s.contains(now)
            p.color = ColorUtils.setAlphaComponent(s.color, if (active) 0xFF else 0x66)
            fun seg(a: Int, b: Int) {
                r.set(left + bw * a / 1440f, y, left + bw * b / 1440f, y + rowH)
                c.drawRoundRect(r, 4 * d, 4 * d, p)
            }
            if (s.start <= s.end) seg(s.start, s.end) else { seg(s.start, 1440); seg(0, s.end) }

            p.color = if (active) Color.WHITE else Color.parseColor("#8A93A6")
            p.textAlign = Paint.Align.LEFT
            p.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.textSize = 10 * d
            c.drawText(s.name, 0f, y + rowH - 3 * d, p)
            p.typeface = Typeface.DEFAULT
        }

        val x = left + bw * now / 1440f
        p.color = Color.WHITE
        p.strokeWidth = 2 * d
        c.drawLine(x, top - 4 * d, x, top + 4 * (rowH + gap) - gap + 4 * d, p)
    }
}

class ForexInsights(
    private val ctx: Context,
    private val prefs: SharedPreferences,
    private val onChange: () -> Unit
) {
    private val CARD = Color.parseColor("#131824")
    private val STROKE = Color.parseColor("#2A3449")
    private val GREEN = Color.parseColor("#00E676")
    private val RED = Color.parseColor("#FF3B5C")
    private val AMBER = Color.parseColor("#FFB300")
    private val MUTED = Color.parseColor("#8A93A6")
    private val SOFT = Color.parseColor("#C5CBD8")
    private val PURPLE = Color.parseColor("#8C52FF")
    private val PURPLE_L = Color.parseColor("#B388FF")
    private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    private var slPips = 20

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * ctx.resources.displayMetrics.density

    private fun bg(color: Int, radius: Float, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = radius; setColor(color)
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    private fun row(): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

    private fun card(container: LinearLayout, title: String): LinearLayout {
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        c.background = bg(CARD, dpf(14f), STROKE)
        c.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(12) }
        c.addView(tv(title, 11f, MUTED, true).apply { setPadding(0, 0, 0, dp(8)) })
        container.addView(c)
        return c
    }

    fun addTo(
        container: LinearLayout,
        prices: Map<String, Double>,
        balance: Double,
        riskPercent: Double,
        news: JSONArray?,
        dailyCount: Int,
        dailyTarget: Int
    ) {
        clockCard(container)
        checklistCard(container, riskPercent, news, dailyCount, dailyTarget)
        strengthCard(container, prices)
        plannerCard(container, prices, balance, riskPercent)
    }

    // ---------- Market clock ----------

    /** Forex is open from Sunday 17:00 to Friday 17:00 New York time. Returns (isOpen, minutes until it changes). */
    private fun marketState(): Pair<Boolean, Long> {
        val ny = Calendar.getInstance(TimeZone.getTimeZone("America/New_York"))
        val mow = (ny.get(Calendar.DAY_OF_WEEK) - 1) * 1440 + ny.get(Calendar.HOUR_OF_DAY) * 60 + ny.get(Calendar.MINUTE)
        val openAt = 17 * 60
        val closeAt = 5 * 1440 + 17 * 60
        return when {
            mow in openAt until closeAt -> Pair(true, (closeAt - mow).toLong())
            mow < openAt -> Pair(false, (openAt - mow).toLong())
            else -> Pair(false, (10080 - mow + openAt).toLong())
        }
    }

    private fun fmtDur(mins: Long): String = when {
        mins < 60 -> "${mins}m"
        mins < 1440 -> "${mins / 60}h ${mins % 60}m"
        else -> "${mins / 1440}d ${(mins / 60) % 24}h"
    }

    private fun clockCard(container: LinearLayout) {
        val (open, mins) = marketState()
        val c = card(container, "MARKET CLOCK")
        val head = row().apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv(if (open) "● OPEN" else "● CLOSED", 15f, if (open) GREEN else RED, true)
            .apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
        head.addView(tv((if (open) "closes in " else "opens in ") + fmtDur(mins), 13f, Color.WHITE, true))
        c.addView(head)
        c.addView(SessionBar(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(100)).also { it.topMargin = dp(8) }
        })
        val now = utcMinuteOfDay()
        val active = FX_SESSIONS.filter { it.contains(now) }.map { it.name }
        val tip = when {
            !open -> "Market is closed. Expect gaps and wide spreads right after the weekly open."
            "London" in active && "New York" in active -> "London–New York overlap (13:00–17:00 UTC): usually the highest liquidity of the day."
            active.isEmpty() -> "Quiet hours: thin liquidity, spreads can widen."
            else -> "Active: " + active.joinToString(", ") + ". Times shown in UTC (approximate, ignores daylight saving)."
        }
        c.addView(tv(tip, 11f, SOFT).apply { setPadding(0, dp(6), 0, 0) })
    }

    // ---------- Pre-trade checklist ----------

    private fun checklistCard(container: LinearLayout, riskPercent: Double, news: JSONArray?, dailyCount: Int, dailyTarget: Int) {
        val c = card(container, "PRE-TRADE CHECKLIST")
        val now = utcMinuteOfDay()
        val (open, _) = marketState()
        val liquid = FX_SESSIONS.any { (it.name == "London" || it.name == "New York") && it.contains(now) }
        var high = 0
        news?.let { for (i in 0 until it.length()) { val o = it.optJSONObject(i) ?: continue; if (o.optString("impact", "").contains("high", true)) high++ } }

        // state: 1 = ok, 0 = not ok, -1 = unknown
        val items = listOf(
            Triple("Market open", if (open) 1 else 0, if (open) "Trading hours" else "Closed"),
            Triple("Liquid session (London / NY)", if (open && liquid) 1 else 0, if (liquid) "Active" else "Thin liquidity"),
            Triple("No high-impact news", if (news == null) -1 else if (high == 0) 1 else 0,
                if (news == null) "No news data" else if (high == 0) "None listed" else "$high listed"),
            Triple("Risk per trade ≤ 2%", if (riskPercent <= 2.0) 1 else 0, String.format(Locale.US, "%.1f%%", riskPercent)),
            Triple("Daily signal limit", if (dailyCount < 0) -1 else if (dailyCount < dailyTarget) 1 else 0,
                if (dailyCount < 0) "—" else "$dailyCount / $dailyTarget")
        )
        for ((label, st, detail) in items) {
            val r = row().apply { setPadding(0, dp(3), 0, dp(3)); gravity = Gravity.CENTER_VERTICAL }
            val mark = when (st) { 1 -> "✓"; 0 -> "✗"; else -> "?" }
            val col = when (st) { 1 -> GREEN; 0 -> RED; else -> MUTED }
            r.addView(tv(mark, 14f, col, true).apply { layoutParams = LinearLayout.LayoutParams(dp(22), WRAP) })
            r.addView(tv(label, 12f, Color.WHITE).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
            r.addView(tv(detail, 11f, col, true))
            c.addView(r)
        }
        val passed = items.count { it.second == 1 }
        c.addView(tv("$passed / ${items.size} passed. A checklist, not a signal.", 9f, MUTED).apply { setPadding(0, dp(6), 0, 0) })
    }

    // ---------- Currency strength ----------

    private fun strengthCard(container: LinearLayout, prices: Map<String, Double>) {
        val c = card(container, "CURRENCY STRENGTH · TODAY")
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val ed = prefs.edit()
        prefs.all.keys.filter { it.startsWith("base_") && !it.startsWith("base_${today}_") }.forEach { ed.remove(it) }

        val sum = HashMap<String, Double>()
        val cnt = HashMap<String, Int>()
        for ((sym, px) in prices) {
            if (sym.length != 6 || px.isNaN() || px <= 0) continue
            val k = "base_${today}_$sym"
            val base = prefs.getString(k, null)?.toDoubleOrNull()
            if (base == null) { ed.putString(k, px.toString()); continue }
            val pct = (px - base) / base * 100.0
            val b = sym.take(3); val q = sym.takeLast(3)
            sum[b] = (sum[b] ?: 0.0) + pct; cnt[b] = (cnt[b] ?: 0) + 1
            sum[q] = (sum[q] ?: 0.0) - pct; cnt[q] = (cnt[q] ?: 0) + 1
        }
        ed.apply()

        val strengths = sum.map { (cur, s) -> cur to s / (cnt[cur] ?: 1) }.sortedByDescending { it.second }
        val maxAbs = strengths.maxOfOrNull { abs(it.second) } ?: 0.0
        if (strengths.isEmpty() || maxAbs < 0.005) {
            c.addView(tv("No movement recorded yet today. Strength fills in once prices are moving.", 12f, SOFT))
        } else {
            for ((cur, v) in strengths) {
                val r = row().apply { setPadding(0, dp(3), 0, dp(3)); gravity = Gravity.CENTER_VERTICAL }
                r.addView(tv(cur, 12f, Color.WHITE, true).apply { layoutParams = LinearLayout.LayoutParams(dp(42), WRAP) })
                val frac = (abs(v) / maxAbs).toFloat().coerceIn(0.04f, 1f)
                val bar = row().apply { layoutParams = LinearLayout.LayoutParams(0, dp(8), 1f) }
                bar.addView(View(ctx).apply {
                    background = bg(if (v >= 0) GREEN else RED, dpf(4f))
                    layoutParams = LinearLayout.LayoutParams(0, MATCH, frac)
                })
                bar.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f - frac + 0.0001f) })
                r.addView(bar)
                r.addView(tv(String.format(Locale.US, "%+.2f%%", v), 11f, if (v >= 0) GREEN else RED, true)
                    .apply { gravity = Gravity.END; layoutParams = LinearLayout.LayoutParams(dp(64), WRAP) })
                c.addView(r)
            }
            val strongest = strengths.first().first
            val weakest = strengths.last().first
            c.addView(tv("Idea: strongest $strongest vs weakest $weakest is the widest gap right now. Not a signal.", 11f, SOFT)
                .apply { setPadding(0, dp(6), 0, 0) })
        }
        c.addView(tv("Measured since the app first saw today's price (UTC day). Average move across all pairs shown.", 9f, MUTED)
            .apply { setPadding(0, dp(4), 0, 0) })
    }

    // ---------- Risk planner ----------

    private fun pipSize(sym: String) = when {
        sym.contains("JPY") -> 0.01
        sym.contains("XAU") -> 0.1
        sym.contains("BTC") -> 1.0
        else -> 0.0001
    }

    private fun pipValuePerLot(sym: String, price: Double): Double {
        val ps = pipSize(sym)
        val contract = if (sym.contains("XAU")) 100.0 else 100000.0
        return when {
            sym.endsWith("USD") -> contract * ps
            sym.startsWith("USD") && price > 0 -> contract * ps / price
            else -> Double.NaN
        }
    }

    private fun plannerCard(container: LinearLayout, prices: Map<String, Double>, balance: Double, riskPercent: Double) {
        val c = card(container, "RISK PLANNER")
        if (balance <= 0) {
            c.addView(tv("Tap ⚙ at the top and enter your balance to see lot sizes.", 12f, SOFT))
            return
        }
        val chips = row()
        for (v in listOf(10, 20, 30, 50)) {
            val on = v == slPips
            chips.addView(tv("$v pips", 12f, if (on) Color.WHITE else MUTED, true).apply {
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = if (on) bg(ColorUtils.setAlphaComponent(PURPLE, 0x55), dpf(10f), PURPLE) else bg(Color.TRANSPARENT, dpf(10f), STROKE)
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).also { it.marginEnd = dp(6) }
                setOnClickListener { slPips = v; onChange() }
            })
        }
        c.addView(chips)
        val risk = balance * riskPercent / 100.0
        c.addView(tv(String.format(Locale.US, "Risking \$%.2f with a %d-pip stop:", risk, slPips), 11f, SOFT)
            .apply { setPadding(0, dp(8), 0, dp(6)) })

        val cells = prices.entries.filter { !it.value.isNaN() && it.value > 0 }.mapNotNull { (sym, px) ->
            val pv = pipValuePerLot(sym, px)
            if (pv.isNaN() || pv <= 0) null else {
                val lots = risk / (slPips * pv)
                sym to (if (lots < 0.01) "<0.01" else String.format(Locale.US, "%.2f", lots))
            }
        }
        if (cells.isEmpty()) c.addView(tv("Waiting for prices…", 12f, MUTED))
        for (chunk in cells.chunked(4)) {
            val r = row().apply { setPadding(0, dp(4), 0, dp(4)) }
            for ((sym, lots) in chunk) {
                val b = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) }
                b.addView(tv(sym, 9f, MUTED))
                b.addView(tv(lots, 13f, AMBER, true))
                r.addView(b)
            }
            repeat(4 - chunk.size) { r.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }) }
            c.addView(r)
        }
        c.addView(tv("Approximate. Pairs without a USD leg (e.g. crosses) are skipped. Check your broker's contract size.", 9f, MUTED)
            .apply { setPadding(0, dp(4), 0, 0) })
    }
}
