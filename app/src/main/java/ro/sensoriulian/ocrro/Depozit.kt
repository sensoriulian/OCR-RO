package ro.sensoriulian.ocrro

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Pagina(
    val id: String, val latime: Int, val inaltime: Int,
    val text: String, val randuri: List<Rand>, val nesigure: Set<String>,
    val versiune: Int = 0, // crește la fiecare citire nouă
)

data class Document(val id: String, val titlu: String, val creat: Long, val pagini: List<Pagina>) {
    val text get() = pagini.joinToString("\n\n") { it.text }
}

/** Fiecare document este un dosar cu doc.json și câte un JPEG pentru fiecare pagină. */
class Depozit(ctx: Context) {
    private val radacina = File(ctx.filesDir, "documente").apply { mkdirs() }

    fun poza(doc: String, pagina: String) = File(radacina, "$doc/$pagina.jpg")

    fun scriePoza(doc: String, pagina: String, b: Bitmap) {
        val f = poza(doc, pagina)
        f.parentFile!!.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        check(tmp.renameTo(f))
    }

    fun toate(): List<Document> = radacina.listFiles().orEmpty()
        .mapNotNull { d -> runCatching { citeste(File(d, "doc.json")) }.getOrNull() }
        .sortedByDescending { it.creat }

    @Synchronized
    fun salveaza(d: Document) {
        val f = File(radacina, "${d.id}/doc.json")
        f.parentFile!!.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(json(d).toString())
        check(tmp.renameTo(f))
    }

    @Synchronized fun sterge(doc: String) { File(radacina, doc).deleteRecursively() }

    private fun json(d: Document) = JSONObject()
        .put("id", d.id).put("titlu", d.titlu).put("creat", d.creat)
        .put("pagini", JSONArray(d.pagini.map { p ->
            JSONObject().put("id", p.id).put("latime", p.latime).put("inaltime", p.inaltime)
                .put("text", p.text).put("versiune", p.versiune).put("nesigure", JSONArray(p.nesigure))
                .put("randuri", JSONArray(p.randuri.map { r ->
                    JSONArray(listOf(r.text, r.cutie.st, r.cutie.sus, r.cutie.dr, r.cutie.jos))
                }))
        }))

    private fun citeste(f: File): Document {
        val o = JSONObject(f.readText())
        return Document(o.getString("id"), o.getString("titlu"), o.getLong("creat"), o.getJSONArray("pagini").obiecte().map { p ->
            val n = p.getJSONArray("nesigure"); val r = p.getJSONArray("randuri")
            Pagina(p.getString("id"), p.getInt("latime"), p.getInt("inaltime"), p.getString("text"),
                (0 until r.length()).map { i ->
                    val a = r.getJSONArray(i)
                    Rand(a.getString(0), Cutie(a.getInt(1), a.getInt(2), a.getInt(3), a.getInt(4)))
                },
                (0 until n.length()).map(n::getString).toSet(), p.getInt("versiune"))
        })
    }

    private fun JSONArray.obiecte() = (0 until length()).map(::getJSONObject)

    companion object { fun idNou() = UUID.randomUUID().toString() }
}
