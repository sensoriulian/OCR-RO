@file:OptIn(ExperimentalMaterial3Api::class)

package ro.sensoriulian.ocrro

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun Aplicatie(m: AppModel) {
    val documente by m.documente.collectAsState()
    val deschis by m.deschis.collectAsState()
    val progres by m.progres.collectAsState()
    val mesaj by m.mesaj.collectAsState()
    val surse = surse(m)
    val bara = remember { SnackbarHostState() }
    LaunchedEffect(mesaj) { mesaj?.let { bara.showSnackbar(it, withDismissAction = true); m.mesaj.value = null } }

    val doc = documente?.find { it.id == deschis }
    Box(Modifier.fillMaxSize()) {
        if (doc == null) Arhiva(m, documente, surse) else EcranDocument(m, doc, surse)
        progres?.let { Progres(it, m::opreste, Modifier.align(Alignment.BottomCenter)) }
        SnackbarHost(bara, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}

@Composable
private fun Progres(text: String, opreste: () -> Unit, modifier: Modifier) {
    Surface(modifier.safeDrawingPadding().padding(16.dp).fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            Text(text, Modifier.weight(1f).padding(horizontal = 16.dp))
            TextButton(opreste) { Text("Oprește") }
        }
    }
}

@Composable
private fun Arhiva(m: AppModel, documente: List<Document>?, surse: Surse) {
    var cauta by rememberSaveable { mutableStateOf("") }
    var setari by rememberSaveable { mutableStateOf(false) }
    val gasite = remember(documente, cauta) {
        val c = faraDiacritice(cauta.trim())
        documente.orEmpty().filter { c.isEmpty() || c in faraDiacritice(it.titlu + "\n" + it.text) }
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("OCR RO") }, actions = {
                IconButton({ surse.galerie(null) }) { Icon(Icons.Outlined.PhotoLibrary, "Poze din galerie") }
                IconButton({ surse.pdf(null) }) { Icon(Icons.Outlined.PictureAsPdf, "Deschide PDF") }
                IconButton({ setari = true }) { Icon(Icons.Outlined.Tune, "Setări") }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton({ surse.scaneaza(null) }, containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Outlined.DocumentScanner, null); Spacer(Modifier.width(12.dp)); Text("Scanează")
            }
        },
    ) { margini ->
        Column(Modifier.padding(margini).fillMaxSize()) {
            if (!documente.isNullOrEmpty()) OutlinedTextField(cauta, { cauta = it },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
                placeholder = { Text("Caută în documente") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (cauta.isNotEmpty()) IconButton({ cauta = "" }) { Icon(Icons.Outlined.Close, "Șterge căutarea") } },
                shape = RoundedCornerShape(14.dp))
            when {
                documente == null -> {}
                documente.isEmpty() -> Gol("Niciun document încă", "Apasă Scanează și îndreaptă camera spre o foaie cu text. Poți alege și poze din galerie sau un PDF, cu butoanele de sus.")
                gasite.isEmpty() -> Gol("Nimic găsit", "Niciun document nu conține „${cauta.trim()}”.")
                else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(gasite, key = { it.id }) { d -> RandDocument(m, d, cauta) { m.deschis.value = d.id } }
                }
            }
        }
    }
    if (setari) DialogSetari(m) { setari = false }
}

@Composable
private fun Gol(titlu: String, text: String) {
    Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(titlu, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(72.dp))
    }
}

/** Bucata de text din jurul primei potriviri, sau începutul documentului. */
private fun fragment(d: Document, cauta: String): String {
    val t = d.text.replace(Regex("\\s+"), " ")
    val c = faraDiacritice(cauta.trim())
    val i = if (c.isEmpty()) 0 else faraDiacritice(t).indexOf(c).coerceAtLeast(0)
    val de = (i - 30).coerceIn(0, t.length)
    return (if (de > 0) "…" else "") + t.substring(de).take(160)
}

@Composable
private fun RandDocument(m: AppModel, d: Document, cauta: String, deschide: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = deschide), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(12.dp)) {
            val p = d.pagini.first()
            val mica = pozaDin(m.depozit.poza(d.id, p.id), 220, p.versiune)
            Box(Modifier.size(60.dp, 78.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                mica?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(d.titlu, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val data = remember(d.creat) { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(Date(d.creat)) }
                Text(if (d.pagini.size == 1) data else "$data, ${numarPagini(d.pagini.size)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(remember(d, cauta) { fragment(d, cauta) }.ifBlank { "Fără text" }, Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun numarPagini(n: Int) = if (n % 100 in 1..19) "$n pagini" else "$n de pagini"

@Composable
private fun pozaDin(f: File, latura: Int, versiune: Int): Bitmap? {
    val b by produceState<Bitmap?>(null, f, versiune) { value = withContext(Dispatchers.IO) { Imagine.mica(f, latura) } }
    return b
}

@Composable
private fun EcranDocument(m: AppModel, d: Document, surse: Surse) {
    val ctx = LocalContext.current
    var index by rememberSaveable(d.id) { mutableIntStateOf(0) }
    val i = index.coerceIn(0, d.pagini.size - 1)
    val p = d.pagini[i]
    var meniu by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val ocupat = m.progres.collectAsState().value != null
    BackHandler { m.deschis.value = null }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(d.titlu, Modifier.clickable { dialog = "nume" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton({ m.deschis.value = null }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Înapoi") } },
                actions = {
                    IconButton({ dialog = "export" }) { Icon(Icons.Outlined.Share, "Trimite sau salvează") }
                    IconButton({ meniu = true }) { Icon(Icons.Outlined.MoreVert, "Mai multe") }
                    DropdownMenu(meniu, { meniu = false }) {
                        @Composable
                        fun optiune(text: String, ic: ImageVector, f: () -> Unit) =
                            DropdownMenuItem({ Text(text) }, { meniu = false; f() }, leadingIcon = { Icon(ic, null) })
                        optiune("Scanează încă o pagină", Icons.Outlined.DocumentScanner) { surse.scaneaza(d.id) }
                        optiune("Adaugă poze", Icons.Outlined.AddPhotoAlternate) { surse.galerie(d.id) }
                        optiune("Adaugă PDF", Icons.Outlined.PictureAsPdf) { surse.pdf(d.id) }
                        HorizontalDivider()
                        optiune("Redenumește", Icons.Outlined.Edit) { dialog = "nume" }
                        if (d.pagini.size > 1) {
                            optiune("Copiază tot documentul", Icons.Outlined.CopyAll) { copiaza(ctx, d.text) }
                            optiune("Șterge pagina ${i + 1}", Icons.Outlined.DeleteOutline) { dialog = "pagina" }
                        }
                        optiune("Șterge documentul", Icons.Outlined.DeleteForever) { dialog = "document" }
                    }
                })
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (d.pagini.size > 1) {
                        IconButton({ index = i - 1 }, enabled = i > 0) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Pagina anterioară") }
                        Text("${i + 1} / ${d.pagini.size}")
                        IconButton({ index = i + 1 }, enabled = i < d.pagini.size - 1) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Pagina următoare") }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton({ dialog = "roteste" }, enabled = !ocupat) { Icon(Icons.Outlined.Rotate90DegreesCw, "Rotește poza") }
                    IconButton({ dialog = "citeste" }, enabled = !ocupat) { Icon(Icons.Outlined.Refresh, "Citește din nou") }
                    Button({ copiaza(ctx, p.text) }, Modifier.padding(start = 8.dp)) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Copiază")
                    }
                }
            }
        },
    ) { margini ->
        Column(Modifier.padding(margini).consumeWindowInsets(margini).fillMaxSize()) {
            PozaMarita(m.depozit.poza(d.id, p.id), p, Modifier.fillMaxWidth().weight(0.42f))
            if (p.nesigure.isNotEmpty()) Text("Verifică pe poză cuvintele marcate: citirea lor e nesigură.",
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            key(p.id, p.versiune) {
                var text by rememberSaveable { mutableStateOf(p.text) }
                val marcaj = if (MaterialTheme.colorScheme.background.red < 0.5f) Color(0xFF6B4E10) else Color(0xFFFFE2A0)
                BasicTextField(text, { text = it; m.corecteaza(d.id, p.id, it) },
                    Modifier.fillMaxWidth().weight(0.58f).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 25.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    visualTransformation = remember(p.nesigure, marcaj) { Marcheaza(p.nesigure, marcaj) },
                    decorationBox = { camp ->
                        if (text.isEmpty()) Text("Nu am găsit text în poză. Dacă scrisul e culcat, rotește poza. Poți scrie și de mână aici.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        camp()
                    })
            }
        }
    }

    val inchide = { dialog = null }
    when (dialog) {
        "nume" -> DialogNume(d.titlu, inchide) { m.redenumeste(d.id, it) }
        "export" -> DialogExport(m, d, inchide)
        "pagina" -> Intreaba("Ștergi pagina ${i + 1}?", "Poza și textul ei nu mai pot fi recuperate.", "Șterge", inchide) { m.stergePagina(d.id, p.id) }
        "document" -> Intreaba("Ștergi documentul?", "Pozele și textul nu mai pot fi recuperate.", "Șterge", inchide) { m.sterge(d.id) }
        "roteste" -> Intreaba("Rotești poza?", "Poza se întoarce spre dreapta și textul se citește din nou. Corecturile de pe această pagină se pierd.", "Rotește", inchide) { m.reciteste(d.id, p.id, true) }
        "citeste" -> DialogSetari(m, "Citește din nou", "Corecturile de pe această pagină se pierd.", { m.reciteste(d.id, p.id, false) }, inchide)
    }
}

private class Marcheaza(val cuvinte: Set<String>, val culoare: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (cuvinte.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val b = AnnotatedString.Builder(text)
        for (r in CUVANT.findAll(text.text)) if (r.value in cuvinte) b.addStyle(SpanStyle(background = culoare), r.range.first, r.range.last + 1)
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
    private companion object { val CUVANT = Regex("\\S+") }
}

/** Poza paginii: se mărește cu două degete, dublă atingere revine la întreg. */
@Composable
private fun PozaMarita(f: File, p: Pagina, modifier: Modifier) {
    val b = pozaDin(f, 1800, p.versiune)
    var scara by remember(p.id, p.versiune) { mutableFloatStateOf(1f) }
    var mutare by remember(p.id, p.versiune) { mutableStateOf(Offset.Zero) }
    Box(modifier.clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant)
        .pointerInput(p.id, p.versiune) {
            detectTransformGestures { centru, pan, zoom, _ ->
                val noua = (scara * zoom).coerceIn(1f, 8f)
                val c = centru - Offset(size.width / 2f, size.height / 2f)
                val t = c - (c - mutare) * (noua / scara) + pan
                val mx = size.width * (noua - 1) / 2; val my = size.height * (noua - 1) / 2
                mutare = Offset(t.x.coerceIn(-mx, mx), t.y.coerceIn(-my, my))
                scara = noua
            }
        }
        .pointerInput(p.id, p.versiune) {
            detectTapGestures(onDoubleTap = { o ->
                if (scara > 1f) { scara = 1f; mutare = Offset.Zero }
                else { scara = 3f; mutare = (o - Offset(size.width / 2f, size.height / 2f)) * -2f }
            })
        }) {
        b?.let {
            Image(it.asImageBitmap(), "Poza paginii", Modifier.fillMaxSize().graphicsLayer {
                scaleX = scara; scaleY = scara; translationX = mutare.x; translationY = mutare.y
            })
        }
    }
}

@Composable
private fun Intreaba(titlu: String, text: String, da: String, inchide: () -> Unit, f: () -> Unit) =
    AlertDialog(inchide, { TextButton({ inchide(); f() }) { Text(da) } }, dismissButton = { TextButton(inchide) { Text("Renunță") } },
        title = { Text(titlu) }, text = { Text(text) })

@Composable
private fun DialogNume(vechi: String, inchide: () -> Unit, f: (String) -> Unit) {
    var nume by rememberSaveable { mutableStateOf(vechi) }
    AlertDialog(inchide, { TextButton({ inchide(); f(nume) }, enabled = nume.isNotBlank()) { Text("Salvează") } },
        dismissButton = { TextButton(inchide) { Text("Renunță") } }, title = { Text("Numele documentului") },
        text = { OutlinedTextField(nume, { nume = it }, singleLine = true) })
}

@Composable
private fun <T> Alegere(titlu: String, valori: List<Triple<T, String, String?>>, ales: T, f: (T) -> Unit) {
    Text(titlu, Modifier.padding(top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall)
    for ((v, nume, detaliu) in valori)
        Row(Modifier.fillMaxWidth().selectable(v == ales, role = Role.RadioButton) { f(v) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(v == ales, null)
            Column(Modifier.padding(start = 12.dp)) {
                Text(nume, style = MaterialTheme.typography.bodyLarge)
                detaliu?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
}

@Composable
private fun DialogSetari(m: AppModel, titlu: String = "Setări", nota: String? = null, citeste: (() -> Unit)? = null, inchide: () -> Unit) {
    val s by m.setari.collectAsState()
    AlertDialog(inchide,
        { TextButton({ inchide(); citeste?.invoke() }) { Text(if (citeste == null) "Gata" else "Citește") } },
        dismissButton = citeste?.let { { TextButton(inchide) { Text("Renunță") } } },
        title = { Text(titlu) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                nota?.let { Text(it) }
                Alegere("Cum citește", listOf(
                    Triple(Motor.PRECIS, "Precis", "Model pentru română, cu cifrele verificate de două ori. Mai lent."),
                    Triple(Motor.RAPID, "Rapid", "Pentru texte scurte și alte limbi cu litere latine."),
                ), s.motor) { m.schimbaSetari(s.copy(motor = it)) }
                Alegere("Cum așază textul", listOf(
                    Triple(Asezare.PARAGRAFE, "Pe paragrafe", "Pentru scrisori, contracte, cărți."),
                    Triple(Asezare.RANDURI, "Pe rânduri", "Pentru bonuri, facturi și tabele."),
                ), s.asezare) { m.schimbaSetari(s.copy(asezare = it)) }
                if (citeste == null) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Curăță umbrele", style = MaterialTheme.typography.bodyLarge)
                        Text("La pozele din galerie și din alte aplicații.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(s.curata, { m.schimbaSetari(s.copy(curata = it)) })
                }
            }
        })
}

@Composable
private fun DialogExport(m: AppModel, d: Document, inchide: () -> Unit) {
    val ctx = LocalContext.current
    var format by rememberSaveable { mutableStateOf(Format.PDF) }
    val salveaza = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) m.salveazaIn(d.id, format, uri)
        inchide()
    }
    AlertDialog(inchide,
        { TextButton({ inchide(); m.pregatesteTrimitere(d.id, format) { trimite(ctx, it, format.mime) } }) { Text("Trimite") } },
        dismissButton = {
            TextButton({
                salveaza.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(format.mime).putExtra(Intent.EXTRA_TITLE, "${numeFisier(d.titlu)}.${format.ext}"))
            }) { Text("Salvează în telefon") }
        },
        title = { Text("Trimite sau salvează") },
        text = { Column { Alegere("Format", Format.entries.map { Triple(it, it.nume, null) }, format) { format = it } } })
}
