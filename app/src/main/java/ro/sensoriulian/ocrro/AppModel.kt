package ro.sensoriulian.ocrro

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Setari(val motor: Motor, val asezare: Asezare, val curata: Boolean)

enum class Format(val nume: String, val ext: String, val mime: String) {
    PDF("PDF cu text căutabil", "pdf", "application/pdf"),
    WORD("Word", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("Text simplu", "txt", "text/plain"),
}

class AppModel(app: Application) : AndroidViewModel(app) {
    val depozit = Depozit(app)
    private val prefs = app.getSharedPreferences("setari", Context.MODE_PRIVATE)
    private val coada = Mutex()
    private val deSalvat = HashMap<String, Job>()

    val documente = MutableStateFlow<List<Document>?>(null)
    val progres = MutableStateFlow<String?>(null)
    val mesaj = MutableStateFlow<String?>(null)
    val deschis = MutableStateFlow<String?>(null)
    val setari = MutableStateFlow(Setari(
        runCatching { Motor.valueOf(prefs.getString("motor", null)!!) }.getOrDefault(Motor.PRECIS),
        runCatching { Asezare.valueOf(prefs.getString("asezare", null)!!) }.getOrDefault(Asezare.PARAGRAFE),
        prefs.getBoolean("curata", true)))
    private var lucru: Job? = null

    init { viewModelScope.launch(Dispatchers.IO) { val d = depozit.toate(); documente.value = d } }

    fun schimbaSetari(s: Setari) {
        setari.value = s
        prefs.edit().putString("motor", s.motor.name).putString("asezare", s.asezare.name).putBoolean("curata", s.curata).apply()
    }

    fun document(id: String) = documente.value?.find { it.id == id }

    private fun schimba(id: String, f: (Document) -> Document) {
        documente.update { l -> l?.map { if (it.id == id) f(it) else it } }
    }

    private fun lucreaza(eroare: String, f: suspend () -> Unit) {
        lucru = viewModelScope.launch(Dispatchers.IO) {
            coada.withLock {
                try { f() } catch (e: CancellationException) { throw e
                } catch (e: OutOfMemoryError) { Log.e("OCR", eroare, e); mesaj.value = "Poza este prea mare pentru memoria telefonului."
                } catch (e: Exception) { Log.e("OCR", eroare, e); mesaj.value = eroare
                } finally { progres.value = null }
            }
        }
    }

    fun opreste() { lucru?.cancel() }

    /** Adaugă poze sau PDF-uri într-un document nou ori, cu [inDocument], la unul existent. */
    fun importa(uris: List<Uri>, inDocument: String?, dejaCurate: Boolean = false) {
        if (uris.isEmpty()) return
        lucreaza("Nu am putut citi fișierul. Poate este deteriorat sau protejat cu parolă.") {
            val ctx = getApplication<Application>()
            var doc = inDocument
            for ((k, uri) in uris.withIndex()) {
                val nr = if (uris.size > 1) " ${k + 1} din ${uris.size}" else ""
                progres.value = "Pregătesc pagina$nr…"
                if (ctx.contentResolver.getType(uri) == "application/pdf") {
                    Imagine.paginiPdf(ctx, uri) { b, i, n ->
                        kotlin.coroutines.coroutineContext.ensureActive()
                        progres.value = "Citesc pagina ${i + 1} din $n…"
                        doc = adauga(doc, b)
                    }
                } else {
                    val b = Imagine.decodeaza(ImageDecoder.createSource(ctx.contentResolver, uri))
                    if (setari.value.curata && !dejaCurate) Imagine.curata(b)
                    progres.value = "Citesc pagina$nr…"
                    doc = adauga(doc, b)
                }
                kotlin.coroutines.coroutineContext.ensureActive()
            }
            if (inDocument == null) deschis.value = doc
        }
    }

    private fun citeste(b: Bitmap): Citire =
        aseaza(Motoare.citeste(getApplication(), b, setari.value.motor), setari.value.asezare)

    private fun adauga(docId: String?, b: Bitmap): String {
        val c = citeste(b)
        val p = Pagina(Depozit.idNou(), b.width, b.height, c.text, c.randuri, c.nesigure)
        val existent = docId?.let(::document)
        val id = existent?.id ?: Depozit.idNou()
        depozit.scriePoza(id, p.id, b)
        b.recycle()
        if (existent == null) {
            val acum = System.currentTimeMillis()
            val d = Document(id, titluDin(c.text) ?: "Document ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(Date(acum))}", acum, listOf(p))
            documente.update { listOf(d) + it.orEmpty() }
        } else schimba(id) { it.copy(pagini = it.pagini + p) }
        document(id)?.let(depozit::salveaza)
        return id
    }

    fun reciteste(docId: String, pagina: String, roteste: Boolean) =
        lucreaza("Nu am putut citi pagina.") {
            progres.value = "Citesc din nou…"
            var b = Imagine.decodeaza(ImageDecoder.createSource(depozit.poza(docId, pagina)))
            if (roteste) b = Imagine.roteste(b)
            val c = citeste(b)
            if (roteste) depozit.scriePoza(docId, pagina, b)
            schimba(docId) { d -> d.copy(pagini = d.pagini.map {
                if (it.id != pagina) it
                else it.copy(latime = b.width, inaltime = b.height, text = c.text, randuri = c.randuri, nesigure = c.nesigure, versiune = it.versiune + 1)
            }) }
            document(docId)?.let(depozit::salveaza)
        }

    fun corecteaza(docId: String, pagina: String, text: String) {
        schimba(docId) { d -> d.copy(pagini = d.pagini.map { if (it.id == pagina) it.copy(text = text) else it }) }
        deSalvat[docId]?.cancel()
        deSalvat[docId] = viewModelScope.launch(Dispatchers.IO) { delay(400); document(docId)?.let(depozit::salveaza) }
    }

    /** Scrie imediat corecturile care așteaptă (la ieșirea din aplicație). */
    fun salveazaTot() {
        val ids = deSalvat.filterValues { it.isActive }.keys.toList()
        deSalvat.clear()
        ids.forEach { id -> document(id)?.let(depozit::salveaza) }
    }

    fun redenumeste(docId: String, titlu: String) {
        if (titlu.isBlank()) return
        schimba(docId) { it.copy(titlu = titlu.trim()) }
        viewModelScope.launch(Dispatchers.IO) { document(docId)?.let(depozit::salveaza) }
    }

    fun stergePagina(docId: String, pagina: String) {
        if ((document(docId)?.pagini?.size ?: 0) <= 1) return sterge(docId)
        schimba(docId) { d -> d.copy(pagini = d.pagini.filter { it.id != pagina }) }
        viewModelScope.launch(Dispatchers.IO) {
            document(docId)?.let(depozit::salveaza)
            depozit.poza(docId, pagina).delete()
        }
    }

    fun sterge(docId: String) {
        deschis.value = null
        deSalvat.remove(docId)?.cancel()
        documente.update { l -> l?.filter { it.id != docId } }
        viewModelScope.launch(Dispatchers.IO) { depozit.sterge(docId) }
    }

    fun scrie(d: Document, f: Format, out: OutputStream) = when (f) {
        Format.TXT -> out.write(d.text.toByteArray())
        Format.WORD -> scrieDocx(d.titlu, d.pagini.map { it.text }, out)
        Format.PDF -> scriePdf(d.titlu, d.pagini.map {
            PaginaPdf(depozit.poza(d.id, it.id).readBytes(), it.latime, it.inaltime, potriveste(it.text, it.randuri))
        }, out)
    }

    fun pregatesteTrimitere(docId: String, f: Format, gata: (File) -> Unit) = lucreaza("Nu am putut crea fișierul.") {
        val d = document(docId) ?: return@lucreaza
        progres.value = "Creez fișierul…"
        val dir = File(getApplication<Application>().cacheDir, "export").apply { deleteRecursively(); mkdirs() }
        val fis = File(dir, "${numeFisier(d.titlu)}.${f.ext}")
        fis.outputStream().buffered().use { scrie(d, f, it) }
        viewModelScope.launch(Dispatchers.Main) { gata(fis) }
    }

    fun salveazaIn(docId: String, f: Format, uri: Uri) = lucreaza("Nu am putut salva fișierul.") {
        val d = document(docId) ?: return@lucreaza
        progres.value = "Salvez fișierul…"
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.buffered().use { scrie(d, f, it) }
        mesaj.value = "Fișierul a fost salvat."
    }
}
