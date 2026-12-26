package app.sitetrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.sitetrack.R
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private class Slip(data: JSONObject) {
    val month: String = data.text("month")
    val worker: JSONObject = data.getJSONObject("worker")
    val t: JSONObject = data.getJSONObject("totals")
    val marks: Map<Int, String> = data.list("days").filter { it.text("mark").isNotEmpty() }.associate { LocalDate.parse(it.text("date")).dayOfMonth to it.text("mark") }
    val payments: List<JSONObject> = data.list("entries").filter { it.text("voided_at").isEmpty() && (it.text("kind") == "payment" || it.text("kind") == "advance") }
    val present = t.optInt("present")
    val half = t.optInt("half")
    val absent = t.optInt("absent")
    val extraMinutes = t.optInt("ot_minutes")
    val extraPay = t.long("ot_paise")
    val basic = t.long("earned_paise") - extraPay
    val bonus = t.long("bonus_paise")
    val repaid = t.long("reimbursement_paise")
    val earnings = basic + extraPay + bonus + repaid
    val advances = t.long("advance_paise")
    val cuts = t.long("deduction_paise")
    val deductions = advances + cuts
    val net = earnings - deductions
    val paid = t.long("paid_paise")
    val days = present + half * 0.5
    val daysText = if (days % 1.0 == 0.0) days.toInt().toString() else days.toString()
    val name: String = worker.text("full_name")
    val business: String = worker.text("org_name")
}

private val ONES = listOf("", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen")
private val TENS = listOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")

private fun words(n: Long): String {
    fun rest(r: Long) = if (r > 0L) " " + words(r) else ""
    return when {
        n < 20L -> ONES[n.toInt()]
        n < 100L -> TENS[(n / 10L).toInt()] + rest(n % 10L)
        n < 1000L -> ONES[(n / 100L).toInt()] + " Hundred" + rest(n % 100L)
        n < 100000L -> words(n / 1000L) + " Thousand" + rest(n % 1000L)
        n < 10000000L -> words(n / 100000L) + " Lakh" + rest(n % 100000L)
        else -> words(n / 10000000L) + " Crore" + rest(n % 10000000L)
    }
}

/** "Rupees Twelve Thousand Six Hundred Fifty only", the way Indian slips write it. */
private fun inWords(paise: Long): String {
    val r = kotlin.math.abs(paise) / 100
    return (if (paise < 0) "Minus " else "") + "Rupees " + (if (r == 0L) "Zero" else words(r)) + " only"
}

/** The month's salary slip on screen, with an A4 PDF (always in English) to share or open. */
@Composable
fun SlipScreen(vm: AppViewModel, path: String, onBack: () -> Unit) {
    val load = useLoad(vm, path)
    val context = LocalContext.current
    val slip = load.data?.let { if (it.has("totals")) Slip(it) else null }
    val c = Site.colors

    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Salary slip", "वेतन पर्ची"), onBack = onBack) {
            if (slip != null) IconBtn(Icn.Share2, "Share", { shareFile(context, makePdf(context, slip), "application/pdf") })
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LoadNote(load)
            if (slip != null) {
                Column(Modifier.fillMaxWidth().appear().cardSurface()) {
                    SlipTop(slip)
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Fact(slip.present.toString(), L("Present", "हाज़िर"), c.green, Modifier.weight(1f))
                            Fact(slip.half.toString(), L("Half day", "आधा दिन"), c.ochre, Modifier.weight(1f))
                            Fact(slip.absent.toString(), L("Absent", "गैरहाज़िर"), c.kiln, Modifier.weight(1f))
                            Fact(hours(slip.extraMinutes), L("Extra hrs", "अतिरिक्त"), c.accent, Modifier.weight(1f))
                        }
                        MonthGrid(slip.month, slip.marks)
                        Money(L("Earnings", "कमाई"), c.green, slip.earnings, listOf(
                            L("Pay for ${slip.daysText} days", "${slip.daysText} दिन की मज़दूरी") to slip.basic,
                            L("Extra hours", "अतिरिक्त घंटे") to slip.extraPay,
                            L("Bonus", "बोनस") to slip.bonus,
                            L("Expenses repaid", "खर्च वापसी") to slip.repaid,
                        ))
                        Money(L("Taken out", "कटा हुआ"), c.kiln, slip.deductions, listOf(
                            L("Advance already given", "पहले दिया एडवांस") to slip.advances,
                            L("Other cuts", "अन्य कटौती") to slip.cuts,
                        ))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(brandBrush()).padding(16.dp)) {
                            Text(L("Net payable", "देय राशि"), style = AppText.small, color = Color.White.copy(alpha = 0.85f))
                            Text(rupees(slip.net), style = AppText.hero, color = Color.White)
                            Text(inWords(slip.net), style = AppText.small, color = Color.White.copy(alpha = 0.9f))
                        }
                        if (slip.payments.isNotEmpty()) {
                            Text(L("Money given this month", "इस महीने दिया गया"), style = AppText.bodyStrong, color = c.ink)
                            slip.payments.forEach { p ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconBubble(methodIcon(p.text("method")), c.accent, 34)
                                    RowSpacer(10)
                                    Column(Modifier.weight(1f)) {
                                        Text(entryName(p.text("kind")) + " · " + p.text("method").uppercase(), style = AppText.body, color = c.ink)
                                        Text(dayTitle(p.text("entry_date")), style = AppText.small, color = c.muted)
                                    }
                                    Text(rupees(p.long("amount_paise")), style = AppText.bodyStrong, color = c.ink)
                                }
                            }
                        }
                    }
                }
                PrimaryButton(L("Send PDF (WhatsApp, email…)", "PDF भेजें (WhatsApp, ईमेल…)"), { shareFile(context, makePdf(context, slip), "application/pdf") }, Modifier.fillMaxWidth(), icon = Icn.Share2)
                GhostButton(L("Open or print PDF", "PDF खोलें या प्रिंट करें"), { openFile(context, makePdf(context, slip), "application/pdf") }, Modifier.fillMaxWidth(), icon = Icn.FileText)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SlipTop(slip: Slip) {
    val white = Color.White
    Column(Modifier.fillMaxWidth().background(brandBrush()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(44.dp)
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(slip.business, style = AppText.heading, color = white)
                Text(monthTitle(slip.month), style = AppText.small, color = white.copy(alpha = 0.85f))
            }
            val status = if (slip.net > 0 && slip.paid >= slip.net) L("PAID ✓", "दिया ✓") else if (slip.paid > 0) L("PART PAID", "कुछ दिया") else L("NOT PAID", "बाकी")
            Text(
                status, style = AppText.label, color = white,
                modifier = Modifier.graphicsLayer { rotationZ = -9f }.border(2.dp, white, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(white.copy(alpha = 0.14f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(white), contentAlignment = Alignment.Center) {
                Text(initialsOf(slip.name), style = AppText.bodyStrong, color = Color(0xFF4A4DF0))
            }
            RowSpacer()
            Column {
                Text(slip.name, style = AppText.bodyStrong, color = white)
                Text(listOf(slip.worker.text("worker_code"), slip.worker.text("site_name"), rupees(slip.worker.long("daily_paise")) + "/day").filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = white.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun Fact(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.11f)).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = AppText.figure, color = color)
        Text(label, style = AppText.nav, color = Site.colors.muted, maxLines = 1)
    }
}

/** Every day of the month, coloured by how it was marked. */
@Composable
private fun MonthGrid(month: String, marks: Map<Int, String>) {
    val ym = YearMonth.parse(month)
    val lead = ym.atDay(1).dayOfWeek.value - 1
    val total = ym.lengthOfMonth()
    val c = Site.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, style = AppText.nav, color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
        (0 until (lead + total + 6) / 7).forEach { week ->
            Row {
                (0 until 7).forEach { column ->
                    val day = week * 7 + column - lead + 1
                    Box(Modifier.weight(1f).height(32.dp), contentAlignment = Alignment.Center) {
                        if (day in 1..total) {
                            val color = when (marks[day]) {
                                "present" -> c.green
                                "half" -> c.ochre
                                "absent" -> c.kiln
                                else -> null
                            }
                            Box(Modifier.size(28.dp).clip(CircleShape).background(color ?: c.soft), contentAlignment = Alignment.Center) {
                                Text(day.toString(), style = AppText.nav, color = if (color == null) c.muted else Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Money(title: String, color: Color, total: Long, lines: List<Pair<String, Long>>) {
    val c = Site.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, c.rule, RoundedCornerShape(16.dp))) {
        Row(Modifier.fillMaxWidth().background(color.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 9.dp)) {
            Text(title, style = AppText.bodyStrong, color = color, modifier = Modifier.weight(1f))
            Text(rupees(total), style = AppText.bodyStrong, color = color)
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            lines.forEach { (label, amount) -> InfoRow(label, rupees(amount)) }
        }
    }
}

private fun makePdf(context: Context, slip: Slip): File {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val canvas = page.canvas
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val indigo = 0xFF4A4DF0.toInt()
    val violet = 0xFF8A6BFF.toInt()
    val ink = 0xFF13142B.toInt()
    val grey = 0xFF6F728F.toInt()
    val pale = 0xFFF4F5FB.toInt()
    val line = 0xFFE3E5F0.toInt()
    val green = 0xFF12A05A.toInt()
    val orange = 0xFFF2771A.toInt()
    val red = 0xFFE5383B.toInt()
    val white = 0xFFFFFFFF.toInt()

    fun box(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 10f) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
    }
    fun text(value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        paint.style = Paint.Style.FILL
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.color = color
        paint.textAlign = align
        canvas.drawText(value, x, y, paint)
    }
    val month = YearMonth.parse(slip.month)
    val monthName = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

    // Header band with the mark, business and status.
    paint.shader = LinearGradient(0f, 0f, 595f, 124f, indigo, violet, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 595f, 124f, paint)
    paint.shader = null
    ContextCompat.getDrawable(context, R.drawable.ic_launcher_fg)?.let {
        it.setBounds(8, 8, 116, 116)
        it.draw(canvas)
    }
    text(slip.business, 120f, 52f, 22f, white, true)
    text("SALARY SLIP", 120f, 74f, 11f, 0xCCFFFFFF.toInt(), true)
    text(monthName, 120f, 96f, 14f, white)
    val status = if (slip.net > 0 && slip.paid >= slip.net) "PAID" else if (slip.paid > 0) "PART PAID" else "NOT PAID"
    box(466f, 46f, 571f, 80f, white, 8f)
    text(status, 518.5f, 68f, 13f, if (status == "PAID") green else if (status == "PART PAID") orange else red, true, Paint.Align.CENTER)

    // Who it is for.
    box(24f, 138f, 571f, 222f, pale)
    fun detail(label: String, value: String, x: Float, y: Float) {
        text(label, x, y, 9f, grey)
        text(value, x + 90f, y, 11f, ink, true)
    }
    detail("Name", slip.name, 40f, 162f)
    detail("Worker ID", slip.worker.text("worker_code"), 40f, 184f)
    detail("Site", slip.worker.text("site_name").ifEmpty { "-" }, 40f, 206f)
    detail("Phone", slip.worker.text("phone").ifEmpty { "-" }, 320f, 162f)
    detail("Daily wage", rupees(slip.worker.long("daily_paise")), 320f, 184f)
    detail("Extra hour rate", rupees(slip.worker.long("ot_hour_paise")), 320f, 206f)

    // Attendance summary.
    val facts = listOf(Triple(slip.present.toString(), "Present days", green), Triple(slip.half.toString(), "Half days", orange), Triple(slip.absent.toString(), "Absent days", red), Triple(hours(slip.extraMinutes), "Extra hours", indigo))
    facts.forEachIndexed { i, (value, label, color) ->
        val left = 24f + i * 139f
        box(left, 234f, left + 130f, 284f, (color and 0x00FFFFFF) or 0x1A000000)
        text(value, left + 65f, 259f, 18f, color, true, Paint.Align.CENTER)
        text(label, left + 65f, 275f, 9f, grey, false, Paint.Align.CENTER)
    }

    // Calendar of the month.
    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, d -> text(d, 24f + i * 78.14f + 39f, 304f, 9f, grey, true, Paint.Align.CENTER) }
    val lead = month.atDay(1).dayOfWeek.value - 1
    for (day in 1..month.lengthOfMonth()) {
        val cell = lead + day - 1
        val left = 24f + (cell % 7) * 78.14f
        val top = 310f + (cell / 7) * 23f
        val mark = slip.marks[day]
        val color = if (mark == "present") green else if (mark == "half") orange else if (mark == "absent") red else grey
        box(left + 2f, top, left + 76f, top + 20f, if (mark == null) pale else (color and 0x00FFFFFF) or 0x22000000, 5f)
        text(day.toString(), left + 9f, top + 14f, 10f, ink, true)
        if (mark != null) text(if (mark == "present") "P" else if (mark == "half") "H" else "A", left + 68f, top + 14f, 10f, color, true, Paint.Align.RIGHT)
    }

    // Earnings and deductions side by side.
    fun table(title: String, color: Int, left: Float, rows: List<Pair<String, Long>>, total: Long) {
        box(left, 458f, left + 268f, 482f, color, 8f)
        text(title, left + 12f, 474f, 11f, white, true)
        var y = 502f
        rows.forEach { (label, amount) ->
            text(label, left + 12f, y, 10f, grey)
            text(rupees(amount), left + 256f, y, 11f, ink, false, Paint.Align.RIGHT)
            paint.color = line
            canvas.drawRect(left, y + 7f, left + 268f, y + 8f, paint)
            y += 22f
        }
        text("Total", left + 12f, 594f, 11f, ink, true)
        text(rupees(total), left + 256f, 594f, 12f, color, true, Paint.Align.RIGHT)
    }
    table("EARNINGS", green, 24f, listOf("Pay for ${slip.daysText} days" to slip.basic, "Extra hours" to slip.extraPay, "Bonus" to slip.bonus, "Expenses repaid" to slip.repaid), slip.earnings)
    table("DEDUCTIONS", red, 303f, listOf("Advance" to slip.advances, "Other cuts" to slip.cuts), slip.deductions)

    // Net pay.
    paint.shader = LinearGradient(24f, 608f, 571f, 672f, indigo, violet, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(24f, 608f, 571f, 672f, 12f, 12f, paint)
    paint.shader = null
    text("NET PAYABLE", 40f, 632f, 10f, 0xCCFFFFFF.toInt(), true)
    text(inWords(slip.net), 40f, 655f, 10f, white)
    text(rupees(slip.net), 555f, 650f, 24f, white, true, Paint.Align.RIGHT)

    // What has been given.
    text("Paid this month: " + rupees(slip.paid), 24f, 694f, 11f, ink, true)
    slip.payments.take(4).forEachIndexed { i, p ->
        val y = 712f + i * 15f
        text(LocalDate.parse(p.text("entry_date")).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) + "  ·  " + p.text("kind").replaceFirstChar { it.uppercase() } + "  ·  " + p.text("method").uppercase(), 24f, y, 9f, grey)
        text(rupees(p.long("amount_paise")), 260f, y, 9f, ink, false, Paint.Align.RIGHT)
    }

    paint.color = grey
    canvas.drawRect(40f, 790f, 200f, 791f, paint)
    canvas.drawRect(395f, 790f, 555f, 791f, paint)
    text("Contractor's signature", 120f, 804f, 9f, grey, false, Paint.Align.CENTER)
    text("Worker's signature", 475f, 804f, 9f, grey, false, Paint.Align.CENTER)
    text("Made with SiteTrack on " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)), 297f, 830f, 8f, grey, false, Paint.Align.CENTER)

    doc.finishPage(page)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val safe = slip.name.filter { it.isLetterOrDigit() }.ifEmpty { "worker" }
    val file = File(dir, "SalarySlip-$safe-${slip.month}.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}
