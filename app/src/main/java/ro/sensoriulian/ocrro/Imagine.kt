package ro.sensoriulian.ocrro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.math.max
import kotlin.math.min

object Imagine {
    private const val LATURA_MAX = 3000

    /** Decodează poza întoarsă corect (EXIF) și micșorată la cel mult [LATURA_MAX]. */
    fun decodeaza(sursa: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(sursa) { d, info, _ ->
        val m = max(info.size.width, info.size.height)
        if (m > LATURA_MAX) {
            val f = LATURA_MAX.toFloat() / m
            d.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
        }
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        d.isMutableRequired = true
    }

    fun mica(f: File, latura: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (max(o.outWidth, o.outHeight) / (s * 2) >= latura) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    fun roteste(b: Bitmap): Bitmap =
        Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)

    /** Trece prin toate paginile unui PDF, desenate ca poze. */
    inline fun paginiPdf(ctx: Context, uri: Uri, pagina: (Bitmap, Int, Int) -> Unit) {
        val tmp = File.createTempFile("import", ".pdf", ctx.cacheDir)
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            PdfRenderer(ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
                for (i in 0 until r.pageCount) {
                    val bmp = r.openPage(i).use { p ->
                        val f = 2600f / max(p.width, p.height)
                        val b = Bitmap.createBitmap((p.width * f).toInt().coerceAtLeast(1), (p.height * f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        b.eraseColor(Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        b
                    }
                    pagina(bmp, i, r.pageCount)
                }
            }
        } finally { tmp.delete() }
    }

    /** Scoate umbrele: află luminozitatea hârtiei pe zone și o aduce peste tot la alb. Modifică poza primită. */
    fun curata(b: Bitmap) {
        val w = b.width; val h = b.height
        val zona = max(12, max(w, h) / 80)
        val zw = (w + zona - 1) / zona; val zh = (h + zona - 1) / zona
        val maxime = IntArray(zw * zh)
        val rand = IntArray(w)
        fun lum(p: Int) = (Color.red(p) * 77 + Color.green(p) * 151 + Color.blue(p) * 28) shr 8
        for (y in 0 until h) {
            b.getPixels(rand, 0, w, 0, y, w, 1)
            val o = (y / zona) * zw
            for (x in 0 until w) { val l = lum(rand[x]); val k = o + x / zona; if (l > maxime[k]) maxime[k] = l }
        }
        val hartie = FloatArray(zw * zh)
        for (y in 0 until zh) for (x in 0 until zw) {
            var s = 0; var n = 0
            for (j in max(0, y - 2)..min(zh - 1, y + 2)) for (i in max(0, x - 2)..min(zw - 1, x + 2)) { s += maxime[j * zw + i]; n++ }
            hartie[y * zw + x] = max(90f, s.toFloat() / n)
        }
        for (y in 0 until h) {
            b.getPixels(rand, 0, w, 0, y, w, 1)
            val fy = ((y + 0.5f) / zona - 0.5f).coerceIn(0f, zh - 1f)
            val y0 = fy.toInt(); val y1 = min(zh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / zona - 0.5f).coerceIn(0f, zw - 1f)
                val x0 = fx.toInt(); val x1 = min(zw - 1, x0 + 1); val tx = fx - x0
                val a = hartie[y0 * zw + x0] * (1 - tx) + hartie[y0 * zw + x1] * tx
                val c = hartie[y1 * zw + x0] * (1 - tx) + hartie[y1 * zw + x1] * tx
                val g = 250f / (a * (1 - ty) + c * ty)
                val p = rand[x]
                rand[x] = Color.rgb(
                    min(255, (Color.red(p) * g).toInt()), min(255, (Color.green(p) * g).toInt()), min(255, (Color.blue(p) * g).toInt()))
            }
            b.setPixels(rand, 0, w, 0, y, w, 1)
        }
    }
}
