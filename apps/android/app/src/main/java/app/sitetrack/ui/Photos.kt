package app.sitetrack.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.BuildConfig
import app.sitetrack.data.WorkLink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** Shrinks a photo so it is quick to send on a weak signal, and turns it the right way up. */
private fun shrink(context: Context, uri: Uri): Bitmap? = try {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    if (bytes == null) {
        null
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
        val full = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        val turn = when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = minOf(1f, 900f / maxOf(full.width, full.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(turn)
        }
        Bitmap.createBitmap(full, 0, 0, full.width, full.height, matrix, true)
    }
} catch (_: Exception) {
    null
}

private fun encode(bitmap: Bitmap): String {
    var quality = 70
    while (true) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val text = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        if (text.length <= 180_000 || quality <= 25) return text
        quality -= 15
    }
}

@Composable
fun MyPhotos(vm: AppViewModel, link: WorkLink, back: () -> Unit) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var caption by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    val file = remember { File(File(context.cacheDir, "share").apply { mkdirs() }, "camera.jpg") }
    val uri = remember { FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".files", file) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            bitmap = shrink(context, uri)
            sent = false
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            bitmap = shrink(context, picked)
            sent = false
        }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Work photo", "काम की फ़ोटो"), onBack = back)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(L("Take a photo", "फ़ोटो खींचें"), { camera.launch(uri) }, Modifier.fillMaxWidth(), icon = Icn.ImagePlus)
            GhostButton(L("Choose from gallery", "गैलरी से चुनें"), { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
            val photo = bitmap
            if (photo != null) {
                Image(bitmap = photo.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(CardShape))
                Field(L("Say what it shows (optional)", "क्या दिखाया है (वैकल्पिक)"), caption, { caption = it.take(120) })
                PrimaryButton(L("Send to contractor", "ठेकेदार को भेजें"), {
                    val body = JSONObject().put("org_id", link.orgId).put("data", encode(photo))
                    if (caption.isNotBlank()) body.put("caption", caption.trim())
                    vm.act("POST", "/v1/me/photos", body) {
                        bitmap = null
                        caption = ""
                        sent = true
                    }
                }, Modifier.fillMaxWidth(), busy = busy)
            }
            if (sent) Banner(L("Photo sent.", "फ़ोटो भेज दी गई।"), Tone.Green)
        }
    }
}
