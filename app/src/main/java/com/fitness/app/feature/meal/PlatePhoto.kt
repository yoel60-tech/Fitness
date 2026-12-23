package com.fitness.app.feature.meal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fitness.app.feature.terms.CONTACT_EMAIL
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Long edge of the uploaded picture: plenty to tell food apart, and about 1,500 image tokens. */
private const val MAX_EDGE = 1092
private const val JPEG_QUALITY = 80

/**
 * "Photograph the plate" and "pick a picture". Neither needs a permission: the
 * camera app takes the shot into our cache, and the system picker hands over
 * only the chosen image.
 */
@Composable
internal fun PhotoButtons(enabled: Boolean, onPhoto: (String) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saveable: the camera can push this process out of memory while it is open.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun send(uri: Uri, temporary: File?) {
        scope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching { encodeForUpload(context, uri) }.also { temporary?.delete() }
            }
            encoded.onSuccess(onPhoto).onFailure { onError("לא הצלחתי לקרוא את התמונה.") }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingPath?.let(::File) ?: return@rememberLauncherForActivityResult
        pendingPath = null
        if (taken) send(Uri.fromFile(file), file) else file.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) send(uri, null)
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Space.x2),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        OutlinedButton(
            onClick = {
                val dir = File(context.cacheDir, "photos").apply { mkdirs() }
                val file = File(dir, "plate.jpg")
                pendingPath = file.absolutePath
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                runCatching { camera.launch(uri) }.onFailure { onError("לא נמצאה אפליקציית מצלמה.") }
            },
            enabled = enabled,
            modifier = Modifier.weight(1f).height(52.dp),
            shape = FitnessShape.button,
        ) { Text("📷 צילום צלחת") }
        OutlinedButton(
            onClick = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            enabled = enabled,
            modifier = Modifier.weight(1f).height(52.dp),
            shape = FitnessShape.button,
        ) { Text("מהגלריה") }
    }
}

/** Play requires a way to report a wrong or offensive AI answer from inside the app. */
@Composable
internal fun ReportEstimateLink() {
    val context = LocalContext.current
    TextButton(
        onClick = {
            val mail = Intent(
                Intent.ACTION_SENDTO,
                Uri.parse("mailto:$CONTACT_EMAIL?subject=" + Uri.encode("דיווח על הערכת AI")),
            )
            runCatching { context.startActivity(mail) }
        },
    ) { Text("דיווח על הערכה שגויה") }
}

/** The picture upright, scaled down, as base64 JPEG. Metadata (location included) is dropped. */
private fun encodeForUpload(context: Context, uri: Uri): String {
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder applies the camera's rotation itself.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val (width, height) = fit(info.size.width, info.size.height)
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        decodeLegacy(context, uri)
    }
    val bytes = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bytes)
    bitmap.recycle()
    return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
}

private fun fit(width: Int, height: Int): Pair<Int, Int> {
    val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(width, height))
    return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
}

private fun decodeLegacy(context: Context, uri: Uri): Bitmap {
    fun open() = requireNotNull(context.contentResolver.openInputStream(uri))

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (inSampleSize * 2) >= MAX_EDGE) inSampleSize *= 2
    }
    val sampled = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })

    val degrees = open().use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }
    val (width, height) = fit(sampled.width, sampled.height)
    val matrix = Matrix().apply {
        postScale(width.toFloat() / sampled.width, height.toFloat() / sampled.height)
        postRotate(degrees)
    }
    return Bitmap.createBitmap(sampled, 0, 0, sampled.width, sampled.height, matrix, true)
}
