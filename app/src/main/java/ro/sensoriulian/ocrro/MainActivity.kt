package ro.sensoriulian.ocrro

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File

class MainActivity : ComponentActivity() {
    private val m: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) primeste(intent)
        setContent { Tema { Surface(color = MaterialTheme.colorScheme.background) { Aplicatie(m) } } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); primeste(intent) }

    override fun onStop() { super.onStop(); m.salveazaTot() }

    /** Poze sau PDF-uri trimise din altă aplicație prin „Distribuie”. */
    private fun primeste(i: Intent) {
        val uris = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }.filter { it.scheme == "content" } // nu acceptăm căi directe spre fișierele aplicației
        m.importa(uris, null)
    }
}

private val Deschis = lightColorScheme(
    primary = Color(0xFF0F5C4D), onPrimary = Color.White,
    primaryContainer = Color(0xFFCBE8DF), onPrimaryContainer = Color(0xFF05362C),
    secondaryContainer = Color(0xFFDDE8E3), onSecondaryContainer = Color(0xFF16302A),
    background = Color(0xFFF6F7F4), onBackground = Color(0xFF17201D),
    surface = Color(0xFFF6F7F4), onSurface = Color(0xFF17201D),
    surfaceVariant = Color(0xFFE3E8E4), onSurfaceVariant = Color(0xFF4A5753),
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEDF0EC), surfaceContainerHigh = Color(0xFFF1F4F0),
    surfaceContainerHighest = Color(0xFFE3E8E4), outline = Color(0xFF75827D), outlineVariant = Color(0xFFCBD3CE),
)
private val Inchis = darkColorScheme(
    primary = Color(0xFF86D3BE), onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF12493E), onPrimaryContainer = Color(0xFFCBE8DF),
    secondaryContainer = Color(0xFF2A3A35), onSecondaryContainer = Color(0xFFDDE8E3),
    background = Color(0xFF111513), onBackground = Color(0xFFE2E7E4),
    surface = Color(0xFF111513), onSurface = Color(0xFFE2E7E4),
    surfaceVariant = Color(0xFF3C4743), onSurfaceVariant = Color(0xFFB6C2BD),
    surfaceContainerLow = Color(0xFF1A201D), surfaceContainer = Color(0xFF1E2522), surfaceContainerHigh = Color(0xFF262E2A),
    surfaceContainerHighest = Color(0xFF313A36), outline = Color(0xFF87948F), outlineVariant = Color(0xFF3C4743),
)

@Composable
fun Tema(continut: @Composable () -> Unit) =
    MaterialTheme(if (isSystemInDarkTheme()) Inchis else Deschis, content = continut)

/** Cele trei feluri de a aduce pagini; [doc] nul înseamnă document nou. */
class Surse(val scaneaza: (String?) -> Unit, val galerie: (String?) -> Unit, val pdf: (String?) -> Unit)

@Composable
fun surse(m: AppModel): Surse {
    val ctx = LocalContext.current
    var tinta by rememberSaveable { mutableStateOf<String?>(null) }
    var pozaCamera by rememberSaveable { mutableStateOf<String?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) pozaCamera?.let { m.importa(listOf(Uri.parse(it)), tinta) }
    }
    val scaner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK)
            m.importa(GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages.orEmpty().map { it.imageUri }, tinta, dejaCurate = true)
    }
    val poze = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { m.importa(it, tinta) }
    val pdfuri = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { m.importa(it, tinta) }

    fun cameraSimpla() {
        val dir = File(ctx.cacheDir, "camera").apply { deleteRecursively(); mkdirs() }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fisiere", File(dir, "${System.currentTimeMillis()}.jpg"))
        pozaCamera = uri.toString()
        try { camera.launch(uri) } catch (e: ActivityNotFoundException) { m.mesaj.value = "Nu am găsit o aplicație de cameră." }
    }

    return Surse(
        scaneaza = { doc ->
            tinta = doc
            val opt = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            // Scanerul vine din Google Play Services; unde lipsește, folosim camera telefonului.
            GmsDocumentScanning.getClient(opt).getStartScanIntent(ctx as Activity)
                .addOnSuccessListener { scaner.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { cameraSimpla() }
        },
        galerie = { doc -> tinta = doc; poze.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        pdf = { doc -> tinta = doc; pdfuri.launch(arrayOf("application/pdf")) },
    )
}

fun copiaza(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("OCR RO", text))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "Text copiat", Toast.LENGTH_SHORT).show()
}

fun trimite(ctx: Context, f: File, mime: String) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fisiere", f)
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    i.clipData = ClipData.newRawUri(null, uri)
    ctx.startActivity(Intent.createChooser(i, null))
}
