package dev.valabhi.app

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ValabhiTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val archive by produceState<Archive?>(null) { value = app.archive.await() }
                    archive?.let { Screens(it) }
                }
            }
        }
    }
}

@Composable
private fun Screens(archive: Archive) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val items by archive.store.items.collectAsStateWithLifecycle()
    var incoming by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var opening by remember { mutableStateOf(false) }

    fun take(load: suspend () -> List<File>) = scope.launch {
        opening = true
        try {
            incoming = load().map { it.path }
            if (incoming.isNotEmpty()) nav.navigate("new")
        } catch (e: IOException) { snack.showSnackbar(e.message ?: "Those pages could not be opened.")
        } catch (_: OutOfMemoryError) { snack.showSnackbar("Those pages are too large for this phone.") }
        finally { opening = false }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PAGES)) { uris -> if (uris.isNotEmpty()) take { Pages.images(context, uris) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) take { Pages.pdf(context, uri) } }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uris = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty().map { it.imageUri }
            if (uris.isNotEmpty()) take { Pages.images(context, uris) }
        }
    }
    fun noScanner() { scope.launch { snack.showSnackbar("This phone cannot open the scanner. Import photos instead.") } }
    fun scan() = try {
        // BASE mode crops and straightens only: no filters, nothing erased (adr-0003).
        val options = GmsDocumentScannerOptions.Builder().setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .setGalleryImportAllowed(true).setPageLimit(MAX_PAGES).setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(context as Activity)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { noScanner() }
        Unit
    } catch (_: RuntimeException) { noScanner() }

    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = "home") {
            composable("home") {
                HomeScreen(archive, items, open = { id, page -> nav.navigate("record/$id?page=$page") { launchSingleTop = true } }, scan = ::scan,
                    importPhotos = { photos.launch(PickVisualMediaRequest(ImageOnly)) }, importPdf = { pdf.launch(arrayOf("application/pdf")) }, about = { nav.navigate("about") })
            }
            composable("new") {
                NewRecordScreen(incoming.map(::File), back = { nav.popBackStack() }) { title, language, type, style ->
                    val item = withContext(Dispatchers.IO) { archive.store.create(title, language, type, style, Pages.newPages(incoming.map(::File))) }
                    context.app.enqueue(item.id)
                    nav.navigate("record/${item.id}?page=1") { popUpTo("home") }
                }
            }
            composable("record/{id}?page={page}", listOf(navArgument("page") { type = NavType.IntType; defaultValue = 1 })) { entry ->
                val item = items.firstOrNull { it.id == entry.arguments?.getString("id") }
                if (item == null) LaunchedEffect(Unit) { nav.popBackStack("home", false) }
                else RecordScreen(archive, item, entry.arguments?.getInt("page") ?: 1, snack, back = { nav.popBackStack() }, catalogue = { nav.navigate("catalogue/${item.id}") })
            }
            composable("catalogue/{id}") { entry ->
                items.firstOrNull { it.id == entry.arguments?.getString("id") }?.let { CatalogueScreen(archive, it, back = { nav.popBackStack() }) }
            }
            composable("about") { AboutScreen { nav.popBackStack() } }
        }
        if (opening) Surface(Modifier.align(Alignment.Center), shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 6.dp) {
            Text("Opening pages…", Modifier.padding(horizontal = 28.dp, vertical = 20.dp))
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }
}
