package ro.sensoriulian.ocrro

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Pagină pentru PDF: poza JPEG (RGB) și rândurile de text de sub ea, în pixeli. */
class PaginaPdf(val jpeg: ByteArray, val latime: Int, val inaltime: Int, val randuri: List<Rand>)

/**
 * PDF cu poza paginii și text invizibil deasupra, deci se poate căuta și copia.
 * Fontul fără desene (pdf.ttf) vine din Tesseract, licență Apache 2.0.
 */
fun scriePdf(titlu: String, pagini: List<PaginaPdf>, out: OutputStream) {
    val font = PaginaPdf::class.java.getResourceAsStream("/pdf.ttf")!!.use { it.readBytes() }
    var pozitie = 0L
    val locuri = ArrayList<Long>()
    fun scrie(b: ByteArray) { out.write(b); pozitie += b.size }
    fun scrie(s: String) = scrie(s.toByteArray(Charsets.ISO_8859_1))
    fun obiect(corp: String, flux: ByteArray? = null) {
        locuri += pozitie
        scrie("${locuri.size} 0 obj\n")
        if (flux == null) scrie("$corp\n") else {
            scrie("<< $corp /Length ${flux.size} >>\nstream\n"); scrie(flux); scrie("\nendstream\n")
        }
        scrie("endobj\n")
    }
    fun hex(s: String) = s.filter { !it.isSurrogate() }.map { String.format(Locale.ROOT, "%04X", it.code) }.joinToString("")
    fun n(v: Float) = String.format(Locale.ROOT, "%.3f", v)

    scrie("%PDF-1.5\n%"); scrie(byteArrayOf(-30, -29, -49, -45)); scrie("\n")
    val prima = 10
    obiect("<< /Type /Catalog /Pages 2 0 R >>")
    obiect("<< /Type /Pages /Count ${pagini.size} /Kids [${pagini.indices.joinToString(" ") { "${prima + it * 3} 0 R" }}] >>")
    obiect("<< /Type /Font /Subtype /Type0 /BaseFont /GlyphLessFont /Encoding /Identity-H /DescendantFonts [4 0 R] /ToUnicode 5 0 R >>")
    obiect("<< /Type /Font /Subtype /CIDFontType2 /BaseFont /GlyphLessFont /CIDToGIDMap 8 0 R /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor 6 0 R /DW 500 >>")
    obiect("", ("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n" +
        "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n" +
        "1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n1 beginbfrange\n<0000> <FFFF> <0000>\nendbfrange\n" +
        "endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend").toByteArray())
    obiect("<< /Type /FontDescriptor /FontName /GlyphLessFont /FontBBox [0 0 500 1000] /Ascent 1000 /Descent -1 /CapHeight 1000 /Flags 5 /ItalicAngle 0 /StemV 80 /FontFile2 7 0 R >>")
    obiect("/Length1 ${font.size}", font)
    obiect("/Filter /FlateDecode", comprima(ByteArray(131072) { (it and 1).toByte() }))
    obiect("<< /Title <FEFF${hex(titlu)}> /Producer (OCR RO) >>")
    pagini.forEachIndexed { i, p ->
        val id = prima + i * 3
        val lat = if (p.latime <= p.inaltime) 595f else 842f
        val sc = lat / p.latime
        val inalt = p.inaltime * sc
        obiect("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(lat)} ${n(inalt)}] /Resources << /XObject << /Im ${id + 1} 0 R >> /Font << /F 3 0 R >> >> /Contents ${id + 2} 0 R >>")
        obiect("/Type /XObject /Subtype /Image /Width ${p.latime} /Height ${p.inaltime} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode", p.jpeg)
        val c = StringBuilder("q ${n(lat)} 0 0 ${n(inalt)} 0 0 cm /Im Do Q\nBT 3 Tr\n")
        for (r in p.randuri) {
            val h = hex(r.text)
            val litere = h.length / 4
            if (litere == 0) continue
            val marime = (r.cutie.inaltime * sc).coerceAtLeast(1f)
            val intindere = (r.cutie.dr - r.cutie.st) * sc / (litere * 0.5f * marime) * 100
            c.append("/F ${n(marime)} Tf ${n(intindere.coerceAtLeast(1f))} Tz 1 0 0 1 ${n(r.cutie.st * sc)} ${n(inalt - r.cutie.jos * sc)} Tm <$h> Tj\n")
        }
        c.append("ET")
        obiect("/Filter /FlateDecode", comprima(c.toString().toByteArray()))
    }
    val xref = pozitie
    scrie("xref\n0 ${locuri.size + 1}\n0000000000 65535 f \n")
    locuri.forEach { scrie(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
    scrie("trailer\n<< /Size ${locuri.size + 1} /Root 1 0 R /Info 9 0 R >>\nstartxref\n$xref\n%%EOF\n")
}

private fun comprima(b: ByteArray): ByteArray {
    val o = ByteArrayOutputStream()
    val d = Deflater(Deflater.BEST_COMPRESSION)
    DeflaterOutputStream(o, d).use { it.write(b) }
    d.end()
    return o.toByteArray()
}

/** Document Word simplu: un paragraf pe rând, pagină nouă între pagini. */
fun scrieDocx(titlu: String, pagini: List<String>, out: OutputStream) {
    fun x(s: String) = s.filter { it >= ' ' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    val cap = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
    val corp = StringBuilder()
    pagini.forEachIndexed { i, p ->
        if (i > 0) corp.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        p.lines().forEach { corp.append("<w:p><w:r><w:t xml:space=\"preserve\">${x(it)}</w:t></w:r></w:p>") }
    }
    val ooxml = "application/vnd.openxmlformats-officedocument.wordprocessingml"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val parti = linkedMapOf(
        "[Content_Types].xml" to "$cap<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"$ooxml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"$ooxml.styles+xml\"/><Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/></Types>",
        "_rels/.rels" to "$cap<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"word/document.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/></Relationships>",
        "docProps/core.xml" to "$cap<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${x(titlu)}</dc:title></cp:coreProperties>",
        "word/_rels/document.xml.rels" to "$cap<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>",
        "word/styles.xml" to "$cap<w:styles $w><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"22\"/><w:lang w:val=\"ro-RO\"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>",
        "word/document.xml" to "$cap<w:document $w><w:body>$corp<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"709\" w:footer=\"709\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>",
    )
    val zip = ZipOutputStream(out)
    parti.forEach { (nume, continut) ->
        zip.putNextEntry(ZipEntry(nume)); zip.write(continut.toByteArray()); zip.closeEntry()
    }
    zip.finish()
}
