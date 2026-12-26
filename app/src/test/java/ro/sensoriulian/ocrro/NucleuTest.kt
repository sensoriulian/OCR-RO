package ro.sensoriulian.ocrro

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class NucleuTest {
    private fun l(t: String, x: Int, y: Int, bloc: Int = 0, sig: Float = 1f) =
        Linie(t.split(" ").mapIndexed { i, c -> Cuvant(c, sig, Cutie(x + i * 50, y, x + i * 50 + 45, y + 20)) }, bloc)

    @Test fun paragrafe() {
        val c = aseaza(listOf(l("Unu doi", 0, 0), l("trei", 0, 30), l("Patru", 0, 90, 1)), Asezare.PARAGRAFE)
        assertEquals("Unu doi\ntrei\n\nPatru", c.text)
        assertEquals(3, c.randuri.size)
    }

    @Test fun randuriDeBon() {
        val c = aseaza(listOf(l("Pâine", 0, 0), l("Lapte", 0, 30), l("5,50", 300, 3, 1), l("8,20", 300, 32, 1)), Asezare.RANDURI)
        assertEquals("Pâine    5,50\nLapte    8,20", c.text)
    }

    @Test fun sedilaSiNesigure() {
        val c = aseaza(listOf(l("ştiinţă", 0, 0, 0, 0.3f)), Asezare.PARAGRAFE)
        assertEquals("știință", c.text)
        assertEquals(setOf("știință"), c.nesigure)
    }

    @Test fun hocr() {
        val h = """<div class='ocr_page' title='image "x"; bbox 0 0 9 9'><p class='ocr_par' id='p1' lang='ron' title="bbox 0 0 90 20">
            <span class='ocr_line' id='l1' title="bbox 0 0 90 20; baseline 0 0"><span class='ocrx_word' id='w1' title='bbox 1 2 30 20; x_wconf 95'>Preț</span>
            <span class='ocrx_word' id='w2' title='bbox 40 2 90 20; x_wconf 41'><strong>A&amp;B</strong></span></span></p></div>"""
        val r = dinHocr(h)
        assertEquals(1, r.size)
        assertEquals("Preț A&B", r[0].text)
        assertEquals(Cutie(40, 2, 90, 20), r[0].cuvinte[1].cutie)
        assertEquals(0.41f, r[0].cuvinte[1].siguranta, 0.001f)
    }

    @Test fun potrivireDupaCorectura() {
        val r = listOf(Rand("a", Cutie(0, 0, 9, 9)), Rand("b", Cutie(0, 10, 9, 19)))
        assertEquals(listOf(Rand("A", r[0].cutie), Rand("B", r[1].cutie)), potriveste("A\n\nB", r))
        assertEquals(4, potriveste("1\n2\n3\n4", r).size)
        assertEquals(1, potriveste("doar unul", r).size)
    }

    @Test fun cifreVerificate() {
        val r = verificaCifre(listOf(l("Pret 3,50 lei", 0, 0), l("0721", 0, 30)), listOf(l("Pret 5,50 lei", 0, 0), l("0721", 0, 30)))
        assertEquals(setOf("3,50"), aseaza(r, Asezare.PARAGRAFE).nesigure)
    }

    @Test fun nume() {
        assertEquals("Factura 12 2026", numeFisier("Factura 12/2026"))
        assertEquals("Document", numeFisier("///"))
        assertTrue("masina" in faraDiacritice("Mașină"))
    }

    @Test fun fisiere() {
        val dir = File("build/probe").apply { mkdirs() }
        val jpeg = javaClass.getResourceAsStream("/pagina.jpg")!!.readBytes()
        val randuri = listOf(Rand("Știință și țară, împreună", Cutie(100, 100, 800, 140)), Rand("Total: 125,50 lei", Cutie(100, 200, 600, 240)))
        File(dir, "proba.pdf").outputStream().use { scriePdf("Probă ș", listOf(PaginaPdf(jpeg, 1000, 1400, randuri), PaginaPdf(jpeg, 1000, 1400, randuri)), it) }
        File(dir, "proba.docx").outputStream().use { scrieDocx("Probă <1>", listOf("Știință & <țară>\n\nrând", "Pagina doi"), it) }
        ZipFile(File(dir, "proba.docx")).use { z ->
            for (e in z.entries()) javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(z.getInputStream(e))
        }
    }
}
