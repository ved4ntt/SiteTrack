package app.sitetrack.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.BuildConfig
import app.sitetrack.data.ApiException
import app.sitetrack.data.mapObjects
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** English or Hindi, following the language chosen in the app. */
@Composable
fun L(en: String, hi: String): String = if (LocalConfiguration.current.locales[0].language == "hi") hi else en

class Loaded(val data: JSONObject?, val loading: Boolean, val error: Msg?, val retry: () -> Unit)

/** Fetches `path`, and again whenever something is saved anywhere in the app. */
@Composable
fun useLoad(vm: AppViewModel, path: String): Loaded {
    val version by vm.version.collectAsStateWithLifecycle()
    var attempt by remember { mutableIntStateOf(0) }
    var data by remember(path) { mutableStateOf<JSONObject?>(null) }
    var error by remember(path) { mutableStateOf<Msg?>(null) }
    var loading by remember(path) { mutableStateOf(true) }
    LaunchedEffect(path, version, attempt) {
        loading = true
        try {
            data = vm.get(path)
            error = null
        } catch (e: ApiException) {
            error = vm.errorMsg(e)
        }
        loading = false
    }
    return Loaded(data, loading, error) { attempt++ }
}

@Composable
fun LoadNote(l: Loaded) {
    l.error?.let { Banner(msgText(it), Tone.Kiln, onClick = l.retry) }
    if (l.data == null && l.loading) Hint(L("Loading…", "लोड हो रहा है…"))
}

fun JSONObject.list(name: String): List<JSONObject> = optJSONArray(name)?.mapObjects { it } ?: emptyList()
fun JSONObject.long(name: String): Long = if (isNull(name)) 0L else optLong(name, 0L)
fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name, "")

/** Rupees with Indian grouping: ₹1,56,250. */
fun rupees(paise: Long): String {
    var s = (kotlin.math.abs(paise) / 100).toString()
    if (s.length > 3) {
        val head = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        s = head + "," + s.takeLast(3)
    }
    return (if (paise < 0) "-₹" else "₹") + s
}

fun hours(minutes: Int): String = "%d:%02d".format(minutes / 60, minutes % 60)

@Composable
fun monthTitle(month: String): String = YearMonth.parse(month).format(DateTimeFormatter.ofPattern("MMMM yyyy", LocalConfiguration.current.locales[0]))

@Composable
fun dayTitle(date: String): String = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE, d MMM", LocalConfiguration.current.locales[0]))

@Composable
fun clock(iso: String): String = if (iso.isEmpty()) "--:--" else istTime(iso, LocalConfiguration.current.locales[0])

/** ‹ May 2026 › */
@Composable
fun MonthPicker(month: String, onChange: (String) -> Unit) {
    val ym = YearMonth.parse(month)
    Row(Modifier.fillMaxWidth().cardSurface().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icn.ChevronLeft, "Previous month", { onChange(ym.minusMonths(1).toString()) })
        Text(monthTitle(month), style = AppText.heading, color = Site.colors.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
        IconBtn(Icn.ChevronRight, "Next month", { if (ym < YearMonth.from(istToday())) onChange(ym.plusMonths(1).toString()) })
    }
}

fun thisMonth(): String = YearMonth.from(istToday()).toString()

@Composable
fun Dialog(title: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Site.colors.card,
        title = { Text(title, style = AppText.heading, color = Site.colors.ink) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content) },
        confirmButton = { TextAction(confirm, onConfirm) },
        dismissButton = { TextAction(L("Cancel", "रद्द करें"), onDismiss, tone = Tone.Muted) },
    )
}

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: Exception) {
    false
}

fun dial(context: Context, phone: String) {
    context.tryStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
}

fun openMap(context: Context, lat: Double, lng: Double, label: String) {
    context.tryStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")))
}

/** Opens the person's own UPI app with the payment filled in. The payment still has to be recorded afterwards. */
fun openUpi(context: Context, upiId: String, name: String, paise: Long): Boolean {
    val uri = Uri.parse("upi://pay").buildUpon()
        .appendQueryParameter("pa", upiId).appendQueryParameter("pn", name)
        .appendQueryParameter("am", "%d.%02d".format(java.util.Locale.US, paise / 100, paise % 100)).appendQueryParameter("cu", "INR")
        .build()
    return context.tryStart(Intent(Intent.ACTION_VIEW, uri))
}

fun shareFile(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.tryStart(Intent.createChooser(send, file.name))
}
