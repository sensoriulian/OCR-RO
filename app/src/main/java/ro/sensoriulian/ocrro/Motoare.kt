package ro.sensoriulian.ocrro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

enum class Motor { PRECIS, RAPID }

object Motoare {
    fun citeste(ctx: Context, b: Bitmap, motor: Motor): List<Linie> =
        if (motor == Motor.PRECIS) verificaCifre(tesseract(ctx, b), mlkit(b)) else mlkit(b)

    private fun mlkit(b: Bitmap): List<Linie> {
        fun Rect?.cutie() = this?.let { Cutie(it.left, it.top, it.right, it.bottom) } ?: Cutie(0, 0, 1, 1)
        return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { c ->
            Tasks.await(c.process(InputImage.fromBitmap(b, 0))).textBlocks.flatMapIndexed { i, bloc ->
                bloc.lines.map { l -> Linie(l.elements.map { Cuvant(it.text, it.confidence, it.boundingBox.cutie()) }, i) }
            }
        }
    }

    private fun tesseract(ctx: Context, b: Bitmap): List<Linie> {
        val api = TessBaseAPI()
        try {
            check(api.init(modele(ctx).path, "ron", TessBaseAPI.OEM_LSTM_ONLY)) { "Modelul pentru română nu a pornit" }
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            api.setImage(b)
            return dinHocr(api.getHOCRText(0) ?: "")
        } finally { api.recycle() }
    }

    /** Tesseract citește modelul de pe disc, nu din APK. */
    @Synchronized
    private fun modele(ctx: Context): File {
        val radacina = File(ctx.noBackupFilesDir, "tess1")
        val f = File(radacina, "tessdata/ron.traineddata")
        if (!f.exists()) {
            f.parentFile!!.mkdirs()
            val tmp = File(f.path + ".tmp")
            ctx.assets.open("tessdata/ron.traineddata").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            check(tmp.renameTo(f))
        }
        return radacina
    }
}
