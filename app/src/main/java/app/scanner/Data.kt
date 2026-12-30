package app.scanner

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.flow.map
import org.json.*

data class Scan(val text: String, val format: String, val time: Long = System.currentTimeMillis())

private val Context.store by preferencesDataStore("history")
private val KEY = stringPreferencesKey("scans")

private fun parse(s: String?): List<Scan> = JSONArray(s ?: "[]").let { a ->
    List(a.length()) { a.getJSONObject(it).run { Scan(getString("t"), getString("f"), getLong("d")) } }
}
fun Context.history() = store.data.map { parse(it[KEY]) }
suspend fun Context.editHistory(change: (List<Scan>) -> List<Scan>) {
    store.edit { p ->
        p[KEY] = JSONArray(change(parse(p[KEY])).take(200).map {
            JSONObject().put("t", it.text).put("f", it.format).put("d", it.time)
        }).toString()
    }
}

private val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true)

private fun read(source: LuminanceSource): Scan? = runCatching {
    MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints)
}.getOrNull()?.let { Scan(it.text, it.barcodeFormat.name) }

private fun yuv(data: ByteArray, stride: Int, w: Int, h: Int) =
    PlanarYUVLuminanceSource(data, stride, h, 0, 0, w, h, false)

/** Reads the frame upright first, then sideways, so 1D codes work in either orientation. */
fun decodeFrame(image: ImageProxy): Scan? {
    val w = image.width
    val h = image.height
    val plane = image.planes[0]
    val stride = plane.rowStride
    val src = ByteArray(stride * h)
    plane.buffer.get(src, 0, minOf(src.size, plane.buffer.remaining()))
    val rot = image.imageInfo.rotationDegrees
    val ow = if (rot % 180 == 0) w else h
    val oh = if (rot % 180 == 0) h else w
    val out = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val i = when (rot) {
            90 -> x * ow + (h - 1 - y)
            180 -> (h - 1 - y) * ow + (w - 1 - x)
            270 -> (w - 1 - x) * ow + y
            else -> y * ow + x
        }
        out[i] = src[y * stride + x]
    }
    return read(yuv(out, ow, ow, oh)) ?: read(yuv(src, stride, w, h))
}

fun decodeImage(context: Context, uri: Uri): Scan? = runCatching {
    fun open() = context.contentResolver.openInputStream(uri)!!
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, opts) }
    opts.inSampleSize = 1
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 2000) opts.inSampleSize *= 2
    opts.inJustDecodeBounds = false
    val bitmap = open().use { BitmapFactory.decodeStream(it, null, opts) }!!
    listOf(0f, 90f).firstNotNullOfOrNull { angle ->
        val b = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(angle) }, true)
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        read(RGBLuminanceSource(b.width, b.height, px))
    }
}.getOrNull()
