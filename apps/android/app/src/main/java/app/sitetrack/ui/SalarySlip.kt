package app.sitetrack.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private class Slip(val data: JSONObject) {
    val worker: JSONObject = data.getJSONObject("worker")
    val totals: JSONObject = data.getJSONObject("totals")
    val earnings = totals.long("earned_paise") + totals.long("bonus_paise") + totals.long("reimbursement_paise")
    val advances = totals.long("advance_paise")
    val deductions = totals.long("deduction_paise")
    val net = earnings - advances - deductions
    val paid = totals.long("paid_paise")
    val days = totals.optInt("present") + totals.optInt("half") * 0.5
    val daysText = if (days % 1.0 == 0.0) days.toInt().toString() else days.toString()
}

/** The month's slip on screen, with a PDF (always in English) to share or save. */
@Composable
fun SlipScreen(vm: AppViewModel, path: String, onBack: () -> Unit = { vm.back() }) {
    val load = useLoad(vm, path)
    val context = LocalContext.current
    val slip = load.data?.let { if (it.has("totals")) Slip(it) else null }
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Salary slip", "वेतन पर्ची"), onBack = onBack)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LoadNote(load)
            if (slip != null) {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(monthTitle(slip.data.text("month")), style = AppText.title, color = c.ink, modifier = Modifier.weight(1f))
                        when {
                            slip.net > 0 && slip.paid >= slip.net -> Stamp(L("Paid ✓", "भुगतान हुआ ✓"), Tone.Green)
                            slip.paid > 0 -> Stamp(L("Part paid", "कुछ दिया"), Tone.Ochre)
                            else -> Stamp(L("Not paid", "बाकी"), Tone.Muted)
                        }
                    }
                    InfoRow(L("Worker", "कामगार"), slip.worker.text("full_name"))
                    InfoRow(L("Worker ID", "कामगार ID"), slip.worker.text("worker_code"))
                    InfoRow(L("Business", "कारोबार"), slip.worker.text("org_name"))
                    if (slip.worker.text("site_name").isNotEmpty()) InfoRow(L("Site", "साइट"), slip.worker.text("site_name"))
                    InfoRow(L("Working days", "काम के दिन"), slip.daysText)
                    InfoRow(L("Normal hours", "सामान्य घंटे"), hours(slip.totals.optInt("normal_minutes")))
                    InfoRow(L("Overtime hours", "ओवरटाइम घंटे"), hours(slip.totals.optInt("ot_minutes")))
                    InfoRow(L("Daily wage", "दैनिक मज़दूरी"), rupees(slip.worker.long("daily_paise")))
                    Rule()
                    InfoRow(L("Earnings", "कमाई"), rupees(slip.earnings))
                    InfoRow(L("Advances", "एडवांस"), "- " + rupees(slip.advances))
                    InfoRow(L("Deductions", "कटौती"), "- " + rupees(slip.deductions), c.kiln)
                    Rule()
                    InfoRow(L("Net payable", "देय राशि"), rupees(slip.net), c.green, strong = true)
                    InfoRow(L("Paid this month", "इस महीने दिया"), rupees(slip.paid))
                }
                PrimaryButton(L("Share or save PDF", "PDF भेजें या सेव करें"), { shareFile(context, makePdf(context, slip), "application/pdf") }, Modifier.fillMaxWidth(), icon = Icn.Download)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun makePdf(context: Context, slip: Slip): File {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(420, 595, 1).create())
    val canvas = page.canvas
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var y = 50f

    fun text(value: String, x: Float, size: Float, bold: Boolean, color: Int, right: Boolean = false) {
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.color = color
        paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        canvas.drawText(value, x, y, paint)
    }
    val ink = 0xFF13142B.toInt()
    val grey = 0xFF6F728F.toInt()
    fun row(label: String, value: String, bold: Boolean = false) {
        y += 22f
        text(label, 32f, 12f, bold, if (bold) ink else grey)
        text(value, 388f, 12f, true, ink, right = true)
    }
    fun rule() {
        y += 10f
        paint.color = 0xFFE8E9F3.toInt()
        canvas.drawRect(32f, y, 388f, y + 1f, paint)
    }

    val month = YearMonth.parse(slip.data.text("month")).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    text(slip.worker.text("org_name"), 32f, 18f, true, 0xFF4A4DF0.toInt())
    y += 24f
    text("Salary slip – $month", 32f, 14f, true, ink)
    rule()
    row("Worker", slip.worker.text("full_name"))
    row("Worker ID", slip.worker.text("worker_code"))
    if (slip.worker.text("site_name").isNotEmpty()) row("Site", slip.worker.text("site_name"))
    row("Working days", slip.daysText)
    row("Normal hours", hours(slip.totals.optInt("normal_minutes")))
    row("Overtime hours", hours(slip.totals.optInt("ot_minutes")))
    row("Daily wage", rupees(slip.worker.long("daily_paise")))
    rule()
    row("Earnings", rupees(slip.earnings))
    row("Advances", "- " + rupees(slip.advances))
    row("Deductions", "- " + rupees(slip.deductions))
    rule()
    row("Net payable", rupees(slip.net), bold = true)
    row("Paid this month", rupees(slip.paid))
    y += 40f
    text("Made on " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) + " with SiteTrack", 32f, 9f, false, grey)

    doc.finishPage(page)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "SalarySlip-${slip.worker.text("worker_code")}-${slip.data.text("month")}.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}
