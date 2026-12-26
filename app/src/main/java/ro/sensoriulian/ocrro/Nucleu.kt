package ro.sensoriulian.ocrro

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Partea fără Android: rezultatul OCR, așezarea rândurilor și potrivirile de text. */

data class Cutie(val st: Int, val sus: Int, val dr: Int, val jos: Int) {
    val inaltime get() = jos - sus
    val mijloc get() = (sus + jos) / 2f
    fun cu(c: Cutie) = Cutie(min(st, c.st), min(sus, c.sus), max(dr, c.dr), max(jos, c.jos))
}

/** [siguranta] este între 0 și 1. */
data class Cuvant(val text: String, val siguranta: Float, val cutie: Cutie)

data class Linie(val cuvinte: List<Cuvant>, val bloc: Int) {
    val text get() = cuvinte.joinToString(" ") { it.text }
    val cutie get() = cuvinte.map { it.cutie }.reduce(Cutie::cu)
}

data class Rand(val text: String, val cutie: Cutie)

data class Citire(val text: String, val randuri: List<Rand>, val nesigure: Set<String>)

enum class Asezare { PARAGRAFE, RANDURI }

const val PRAG_NESIGUR = 0.6f

/** ş/ţ cu sedilă devin ș/ț cu virgulă, forma corectă în română. */
fun corecteazaLitere(s: String) =
    s.replace('ş', 'ș').replace('Ş', 'Ș').replace('ţ', 'ț').replace('Ţ', 'Ț')

fun aseaza(brute: List<Linie>, mod: Asezare): Citire {
    val linii = brute.mapNotNull { l ->
        val c = l.cuvinte.filter { it.text.isNotBlank() }.map { it.copy(text = corecteazaLitere(it.text.trim())) }
        if (c.isEmpty()) null else Linie(c, l.bloc)
    }
    val nesigure = linii.flatMap { it.cuvinte }
        .filter { it.siguranta < PRAG_NESIGUR && it.text.any(Char::isLetterOrDigit) }
        .map { it.text }.toSet()
    val text = StringBuilder()
    val randuri = ArrayList<Rand>()
    if (mod == Asezare.PARAGRAFE) {
        linii.forEachIndexed { i, l ->
            if (i > 0) text.append(if (l.bloc != linii[i - 1].bloc) "\n\n" else "\n")
            text.append(l.text)
            randuri += Rand(l.text, l.cutie)
        }
    } else {
        val grupuri = ArrayList<MutableList<Linie>>()
        for (l in linii.sortedBy { it.cutie.mijloc }) {
            val g = grupuri.lastOrNull()
            val mijloc = g?.map { it.cutie.mijloc }?.average()?.toFloat()
            val prag = g?.let { min(it.minOf { x -> x.cutie.inaltime }, l.cutie.inaltime) * 0.5f }
            if (g != null && abs(mijloc!! - l.cutie.mijloc) < prag!!) g += l else grupuri += mutableListOf(l)
        }
        for (g in grupuri) {
            g.sortBy { it.cutie.st }
            val r = StringBuilder(g[0].text)
            for (i in 1 until g.size) {
                val gol = g[i].cutie.st - g[i - 1].cutie.dr
                r.append(if (gol > g[i].cutie.inaltime * 1.5f) "    " else " ").append(g[i].text)
            }
            randuri += Rand(r.toString(), g.map { it.cutie }.reduce(Cutie::cu))
        }
        text.append(randuri.joinToString("\n") { it.text })
    }
    return Citire(text.toString(), randuri, nesigure)
}

private val ETICHETA = Regex("""<(p|span)\b[^>]*?class=['"](ocr_par|ocr_line|ocr_header|ocr_caption|ocr_textfloat|ocrx_word)['"][^>]*>""")
private val BBOX = Regex("""bbox (-?\d+) (-?\d+) (-?\d+) (-?\d+)""")
private val WCONF = Regex("""x_wconf (\d+)""")

/** Citește formatul hOCR scos de Tesseract. */
fun dinHocr(hocr: String): List<Linie> {
    val linii = ArrayList<Linie>()
    var cuvinte = ArrayList<Cuvant>()
    var bloc = 0
    fun inchide() { if (cuvinte.isNotEmpty()) { linii += Linie(cuvinte, bloc); cuvinte = ArrayList() } }
    for (m in ETICHETA.findAll(hocr)) {
        when (m.groupValues[2]) {
            "ocr_par" -> { inchide(); bloc++ }
            "ocrx_word" -> {
                val b = BBOX.find(m.value) ?: continue
                val sf = hocr.indexOf("</span>", m.range.last).takeIf { it > 0 } ?: continue
                val t = hocr.substring(m.range.last + 1, sf).replace(Regex("<[^>]+>"), "")
                    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                    .replace("&#39;", "'").replace("&amp;", "&").trim()
                val (a, s, d, j) = b.destructured
                val sig = (WCONF.find(m.value)?.groupValues?.get(1)?.toFloat() ?: 100f) / 100f
                if (t.isNotEmpty()) cuvinte += Cuvant(t, sig, Cutie(a.toInt(), s.toInt(), d.toInt(), j.toInt()))
            }
            else -> inchide()
        }
    }
    inchide()
    return linii
}

/**
 * Marchează ca nesigure cuvintele cu cifre pe care al doilea motor le-a citit altfel în același loc.
 * O cifră greșită într-un preț nu se vede din context, iar motorul care greșește se crede adesea sigur.
 */
fun verificaCifre(linii: List<Linie>, altele: List<Linie>): List<Linie> {
    fun cifre(s: String) = s.filter(Char::isDigit)
    val martori = altele.flatMap { it.cuvinte }
    return linii.map { l ->
        l.copy(cuvinte = l.cuvinte.map { c ->
            val n = cifre(c.text)
            val confirmat = n.isEmpty() || martori
                .filter { m -> m.cutie.sus < c.cutie.mijloc && m.cutie.jos > c.cutie.mijloc && m.cutie.st < c.cutie.dr && m.cutie.dr > c.cutie.st }
                .sortedBy { it.cutie.st }.joinToString("") { cifre(it.text) }.contains(n)
            if (confirmat) c else c.copy(siguranta = 0f)
        })
    }
}

/**
 * Leagă textul (poate corectat de om) de locurile din poză, pentru stratul ascuns din PDF.
 * Cu același număr de rânduri legătura e exactă, altfel rândurile se împart proporțional.
 */
fun potriveste(text: String, randuri: List<Rand>): List<Rand> {
    val t = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (t.isEmpty()) return emptyList()
    if (randuri.isEmpty()) return emptyList()
    return t.mapIndexed { i, s ->
        val k = if (t.size == randuri.size) i else i * randuri.size / t.size
        Rand(s, randuri[k].cutie)
    }
}

private val SEMNE = Regex("\\p{Mn}+")
fun faraDiacritice(s: String) = SEMNE.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

fun titluDin(text: String): String? =
    text.lines().map { it.trim() }.firstOrNull { r -> r.count(Char::isLetter) >= 3 }
        ?.let { if (it.length <= 40) it else it.take(40).substringBeforeLast(' ') + "…" }

fun numeFisier(titlu: String) =
    titlu.map { if (it.isLetterOrDigit() || it in " ._-") it else ' ' }.joinToString("")
        .replace(Regex("\\s+"), " ").trim(' ', '.').take(60).ifEmpty { "Document" }
