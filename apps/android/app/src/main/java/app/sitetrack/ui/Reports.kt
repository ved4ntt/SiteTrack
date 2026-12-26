package app.sitetrack.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File

/** The month for every worker: days, pay, money given and what is still due. */
@Composable
fun ReportsScreen(vm: AppViewModel) {
    var month by rememberSaveable { mutableStateOf(thisMonth()) }
    val load = useLoad(vm, "${vm.orgPath}/report?month=$month")
    val context = LocalContext.current
    val rows = load.data?.list("rows") ?: emptyList()
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Reports", "रिपोर्ट"), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthPicker(month) { month = it }
            LoadNote(load)
            Card {
                InfoRow(L("Labour cost", "मज़दूरी खर्च"), rupees(rows.sumOf { it.long("earned_paise") }))
                InfoRow(L("Advances", "एडवांस"), rupees(rows.sumOf { it.long("advance_paise") }), c.ochre)
                InfoRow(L("Paid", "दिया"), rupees(rows.sumOf { it.long("paid_paise") }), c.green)
                InfoRow(L("Still to pay (all time)", "कुल बाकी"), rupees(rows.sumOf { it.long("balance_paise").coerceAtLeast(0L) }), c.kiln)
            }
            if (rows.isNotEmpty()) {
                PrimaryButton(L("Export for Excel (CSV)", "Excel के लिए निकालें (CSV)"), { shareFile(context, makeCsv(context, month, rows), "text/csv") }, Modifier.fillMaxWidth(), icon = Icn.Download)
            }
            rows.forEach { r ->
                Card(onClick = { vm.go(Route.Profile(r.text("id"))) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.text("full_name"))
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(r.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                            Text("P ${r.optInt("present")} · H ${r.optInt("half")} · A ${r.optInt("absent")} · +${hours(r.optInt("ot_minutes"))} h", style = AppText.small, color = c.muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rupees(r.long("earned_paise")), style = AppText.bodyStrong, color = c.ink)
                            Text(L("Due ", "बाकी ") + rupees(r.long("balance_paise")), style = AppText.small, color = c.muted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A name is quoted, and can never start a spreadsheet formula. */
private fun cell(value: String): String {
    val first = value.firstOrNull()
    val safe = if (first != null && first in "=+-@") "'$value" else value
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

private fun makeCsv(context: Context, month: String, rows: List<JSONObject>): File {
    fun amount(paise: Long) = "%.2f".format(java.util.Locale.US, paise / 100.0)
    val text = StringBuilder("\uFEFFCode,Name,Present,Half,Absent,Extra hours,Earned,Advance,Paid,Balance\n")
    rows.forEach { r ->
        val line = listOf(
            cell(r.text("worker_code")), cell(r.text("full_name")), r.optInt("present").toString(), r.optInt("half").toString(), r.optInt("absent").toString(),
            hours(r.optInt("ot_minutes")), amount(r.long("earned_paise")), amount(r.long("advance_paise")), amount(r.long("paid_paise")), amount(r.long("balance_paise")),
        )
        text.append(line.joinToString(",")).append('\n')
    }
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    return File(dir, "SiteTrack-report-$month.csv").apply { writeText(text.toString()) }
}
