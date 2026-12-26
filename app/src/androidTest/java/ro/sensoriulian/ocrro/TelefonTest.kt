package ro.sensoriulian.ocrro

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Log
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Citește poze desenate, cu umbră și zgomot, apoi trece prin aplicația reală și face capturi. */
@RunWith(AndroidJUnit4::class)
class TelefonTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext

    private val scrisoare = listOf(
        "CONTRACT DE ÎNCHIRIERE", "Încheiat astăzi, 26 decembrie 2026, în București,", "între proprietar și chiriaș, în două exemplare.",
        "Chiria lunară este de 1.850 lei și se plătește", "până la data de 5 a fiecărei luni. Garanția se", "întoarce după predarea locuinței, dacă aceasta",
        "nu are stricăciuni. Știința și înțelepciunea țării", "aparțin tuturor cetățenilor săi. Șoseaua Ștefan", "cel Mare nr. 24, sector 2, telefon 0721 555 013.")
    private val bon = listOf("Pâine albă" to "5,50", "Lapte proaspăt" to "8,20", "Brânză de vaci" to "19,75", "Roșii românești" to "12,40", "TOTAL LEI" to "45,85")

    private fun foaie(umbra: Boolean, deseneaza: (Canvas, Paint) -> Unit): Bitmap {
        val b = Bitmap.createBitmap(1700, 1300, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(238, 234, 224))
        deseneaza(c, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(35, 35, 45); textSize = 58f; typeface = Typeface.SERIF })
        if (umbra) c.drawRect(0f, 0f, 1700f, 1300f, Paint().apply {
            shader = LinearGradient(200f, 0f, 1700f, 1300f, Color.argb(0, 0, 0, 0), Color.argb(170, 0, 0, 0), Shader.TileMode.CLAMP) })
        val r = java.util.Random(1); val px = IntArray(1700)
        for (y in 0 until 1300) {
            b.getPixels(px, 0, 1700, 0, y, 1700, 1)
            for (x in px.indices) { val z = r.nextInt(17) - 8; val p = px[x]
                px[x] = Color.rgb((Color.red(p) + z).coerceIn(0, 255), (Color.green(p) + z).coerceIn(0, 255), (Color.blue(p) + z).coerceIn(0, 255)) }
            b.setPixels(px, 0, 1700, 0, y, 1700, 1)
        }
        return b
    }

    private fun pozaScrisoare(umbra: Boolean) = foaie(umbra) { c, p -> scrisoare.forEachIndexed { i, s -> c.drawText(s, 150f, 180f + i * 105f, p) } }
    private fun pozaBon() = foaie(false) { c, p -> bon.forEachIndexed { i, (a, b) -> c.drawText(a, 150f, 180f + i * 105f, p); c.drawText(b, 1250f, 180f + i * 105f, p) } }

    /** Procentul de litere corecte, prin distanța Levenshtein. */
    private fun potrivire(a: String, b: String): Double {
        val x = a.replace(Regex("\\s+"), " ").trim(); val y = b.replace(Regex("\\s+"), " ").trim()
        var v = IntArray(y.length + 1) { it }
        for (i in 1..x.length) { val n = IntArray(y.length + 1); n[0] = i
            for (j in 1..y.length) n[j] = minOf(n[j - 1] + 1, v[j] + 1, v[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
            v = n }
        return 100.0 * (1 - v[y.length].toDouble() / x.length)
    }

    @Test fun motoare() {
        val asteptat = scrisoare.joinToString("\n")
        for (motor in Motor.entries) for (caz in listOf("curat", "umbra", "umbra-curatata")) {
            val b = pozaScrisoare(caz != "curat")
            if (caz == "umbra-curatata") Imagine.curata(b)
            val t0 = System.currentTimeMillis()
            val c = aseaza(Motoare.citeste(ctx, b, motor), Asezare.PARAGRAFE)
            val scor = potrivire(asteptat, c.text)
            Log.i("PROBA", "$motor $caz: ${"%.1f".format(scor)}% în ${System.currentTimeMillis() - t0} ms, nesigure ${c.nesigure}\n${c.text}")
            if (caz != "umbra") assertTrue("$motor $caz $scor", scor > if (motor == Motor.PRECIS) 97 else 90)
        }
        for (motor in Motor.entries) {
            val c = aseaza(Motoare.citeste(ctx, pozaBon(), motor), Asezare.RANDURI)
            Log.i("PROBA", "$motor bon, nesigure ${c.nesigure}:\n${c.text}")
            for (pret in bon.map { it.second }) assertTrue("$motor $pret greșit și nemarcat", pret in c.text || c.nesigure.any { it.any(Char::isDigit) })
            assertTrue(c.text.lines().any { it.startsWith("TOTAL") && it.endsWith("45,85") })
        }
    }

    private fun captura(nume: String) {
        Thread.sleep(1500)
        ins.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/$nume.png").use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
    }

    @Test fun aplicatie() {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val uris = ArrayList(listOf(pozaScrisoare(true), pozaBon()).mapIndexed { i, b ->
            val f = File(dir, "p$i.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fisiere", f)
        })
        val i = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        ActivityScenario.launch<MainActivity>(i).use { s ->
            var m: AppModel? = null
            s.onActivity { m = androidx.lifecycle.ViewModelProvider(it)[AppModel::class.java] }
            val limita = System.currentTimeMillis() + 90_000
            while (m!!.deschis.value == null && System.currentTimeMillis() < limita) Thread.sleep(200)
            val d = m!!.document(m!!.deschis.value!!)!!
            assertTrue(d.pagini.size == 2 && "TOTAL" in d.pagini[1].text)
            captura("document")
            for (f in Format.entries) {
                val o = java.io.ByteArrayOutputStream(); m!!.scrie(d, f, o)
                File(ctx.cacheDir, "proba.${f.ext}").writeBytes(o.toByteArray())
                assertTrue(o.size() > 100)
            }
            // Corectura și ștergerea textului ajung pe disc.
            s.onActivity { m!!.corecteaza(d.id, d.pagini[0].id, "Text corectat"); m!!.salveazaTot() }
            assertTrue(Depozit(ctx).toate().first { it.id == d.id }.pagini[0].text == "Text corectat")
            // PDF-ul făcut de aplicație se poate deschide înapoi.
            val pdf = File(dir, "p.pdf"); File(ctx.cacheDir, "proba.pdf").copyTo(pdf, true)
            var n = 0
            Imagine.paginiPdf(ctx, FileProvider.getUriForFile(ctx, "${ctx.packageName}.fisiere", pdf)) { b, _, _ -> n++; b.recycle() }
            assertTrue(n == 2)
            s.onActivity { m!!.deschis.value = null }
            captura("arhiva")
        }
    }
}
