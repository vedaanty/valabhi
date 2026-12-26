package dev.valabhi.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import dev.valabhi.core.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RecordScreen(archive: Archive, item: Item, startPage: Int, snack: SnackbarHostState, back: () -> Unit, catalogue: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var number by rememberSaveable { mutableIntStateOf(startPage.coerceIn(1, item.pages.size)) }
    var track by rememberSaveable { mutableStateOf(if (item.needsEnglish) Track.ENGLISH else Track.ORIGINAL) }
    var chosen by remember(number) { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var exporting by remember { mutableStateOf<Float?>(null) }
    val listener = remember { Listener(archive, scope, context) }
    DisposableEffect(Unit) { onDispose { listener.stop() } }
    LaunchedEffect(listener.error) { listener.error?.let { snack.showSnackbar(it); listener.error = null } }

    val ref = item.pages[number - 1]
    val text by produceState<PageText?>(null, item.id, number, item.pagesRead, item.translatedPages, item.run, item.status) {
        value = withContext(Dispatchers.IO) { archive.store.text(item.id, number) }
    }
    val current = text?.takeIf { it.number == number }
    val now = listener.now?.takeIf { it.page == number }
    val lit = now?.block ?: chosen

    fun turn(to: Int) { if (to in 1..item.pages.size) { listener.stop(); number = to } }
    fun export(uri: Uri?, write: (java.io.OutputStream) -> Unit) {
        if (uri == null) return
        exporting = 0f
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) { (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use(write) }
                "Saved. Keep this copy somewhere safe."
            } catch (_: IOException) {
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                "The copy could not be saved. There may not be enough room."
            }
            exporting = null
            snack.showSnackbar(message)
        }
    }
    val saveBag = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> export(uri) { out -> archive.exporter.bag(item, out) { exporting = it } } }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> export(uri) { archive.exporter.pdf(item, it) } }

    Page(item.title, { listener.stop(); back() }, actions = {
        IconButton({ menu = true }) { Icon(Icons.More, "More") }
        DropdownMenu(menu, { menu = false }) {
            @Composable fun entry(label: String, enabled: Boolean = true, act: () -> Unit) = DropdownMenuItem({ Text(label) }, { menu = false; act() }, enabled = enabled)
            entry("Catalogue entry", item.status == Status.READY) { catalogue() }
            entry("Export archive folder", item.status == Status.READY && exporting == null) { saveBag.launch("${Text.fileName(item.title)}.zip") }
            entry("Export searchable PDF", item.status == Status.READY && exporting == null) { savePdf.launch("${Text.fileName(item.title)}.pdf") }
            entry("Read again", item.status == Status.READY || item.status == Status.FAILED) { dialog = "again" }
            entry("Delete") { dialog = "delete" }
        }
    }, bottom = {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 8.dp) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val language = if (track == Track.ENGLISH) Language.ENGLISH else item.lang
                if (language.voice == null) Text("No voice for ${language.english} yet", Modifier.weight(1f).padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (now != null) FilledTonalButton({ listener.stop() }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Stop, null); Spacer(Modifier.width(8.dp)); Text(if (now.preparing) "Preparing… tap to stop" else "Stop")
                } else Button({ listener.play(item, number, chosen ?: 0, track) }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = current?.blocks?.any { archive.pipeline.spoken(it, track) != null } == true) {
                    Icon(Icons.Play, null); Spacer(Modifier.width(8.dp)); Text(if (chosen == null) "Listen" else "Listen from here")
                }
                IconButton({ turn(number - 1) }, enabled = number > 1) { Icon(Icons.Previous, "Previous page") }
                Text("$number of ${item.pages.size}", style = MaterialTheme.typography.labelLarge)
                IconButton({ turn(number + 1) }, enabled = number < item.pages.size) { Icon(Icons.Next, "Next page") }
            }
        }
    }) { inner ->
        BoxWithConstraints(Modifier.padding(inner).fillMaxSize()) {
            val wide = maxWidth > maxHeight || maxWidth > 700.dp
            val list = rememberLazyListState()
            // The two items above the passages are the notice and the language switch.
            LaunchedEffect(lit) { lit?.let { list.animateScrollToItem(it + 2) } }
            LaunchedEffect(number) { list.scrollToItem(0) }
            val scan = @Composable { m: Modifier ->
                Scan(archive.store.pageFile(item.id, ref), ref, current?.blocks.orEmpty(), lit, m) { chosen = if (chosen == it) null else it; if (listener.now != null) listener.stop() }
            }
            val words = @Composable { m: Modifier ->
                LazyColumn(m, list, contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "notice") { Notice(item, exporting, catalogue) { context.app.enqueue(item.id, restart = true) } }
                    item(key = "track") {
                        if (item.needsEnglish) Choice("", listOf(Track.ORIGINAL to item.lang.native, Track.ENGLISH to "English"), track) { listener.stop(); track = it }
                    }
                    if (current != null) itemsIndexed(current.blocks, key = { i, _ -> i }) { i, b ->
                        Passage(b, track, item, lit == i) { chosen = if (chosen == i) null else i; if (listener.now != null) listener.stop() }
                    }
                    item(key = "end") {
                        val c = MaterialTheme.colorScheme.onSurfaceVariant
                        when {
                            current == null -> Text(if (item.status == Status.FAILED) "This page has not been read." else "The text will appear here once the page is read. The scan is already safe.", color = c)
                            current.failed -> Text("This page could not be read. The scan is safe.", color = c)
                            current.blocks.isEmpty() -> Text("No text found on this page.", color = c)
                            track == Track.ENGLISH -> Text("Translated by machine. Check the original before you quote it.", Modifier.padding(top = 12.dp), color = c, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize()) { scan(Modifier.weight(1f).fillMaxHeight()); words(Modifier.weight(1f).fillMaxHeight()) }
            else Column(Modifier.fillMaxSize()) { scan(Modifier.fillMaxWidth().fillMaxHeight(0.42f)); words(Modifier.weight(1f)) }
        }
    }

    when (dialog) {
        "delete" -> AlertDialog({ dialog = "" }, title = { Text("Delete this record?") }, text = { Text("The scans, text and audio will be removed from this phone. This cannot be undone.") },
            confirmButton = { TextButton({ dialog = ""; listener.stop(); scope.launch(Dispatchers.IO) { archive.store.delete(item.id) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ dialog = "" }) { Text("Keep") } })
        "again" -> ReadAgain(item, { dialog = "" }) { language, type, style ->
            dialog = ""; listener.stop()
            scope.launch { withContext(Dispatchers.IO) { archive.store.reprocess(item.id, language, type, style) }; context.app.enqueue(item.id, restart = true) }
        }
    }
}

@Composable
private fun ReadAgain(item: Item, dismiss: () -> Unit, start: (Language, ContentType, TranslationStyle) -> Unit) {
    var language by rememberSaveable { mutableStateOf(item.lang) }
    var type by rememberSaveable { mutableStateOf(item.contentType) }
    var style by rememberSaveable { mutableStateOf(item.style) }
    AlertDialog(dismiss, title = { Text("Read again") }, confirmButton = { TextButton({ start(language, type, style) }) { Text("Read again") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Use this if the language was wrong or the text came out badly. The scans and your catalogue entry stay. The text and audio are made afresh.")
            LanguagePicker(language) { language = it }
            Choice("What is on the page?", pageKinds, type) { type = it }
            if (language.mayura) Choice("English translation", styles, style) { style = it }
        }
    })
}

@Composable
private fun Notice(item: Item, exporting: Float?, catalogue: () -> Unit, retry: () -> Unit) = Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (exporting != null) { Text("Saving a copy…"); LinearProgressIndicator({ exporting }, Modifier.fillMaxWidth()) }
    val busy = progress(item)
    if (busy != null) { Text(status(item).first, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge); LinearProgressIndicator({ busy }, Modifier.fillMaxWidth(), drawStopIndicator = {}) }
    if (item.status == Status.FAILED) Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(item.error ?: "Reading stopped.", Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer); TextButton(retry) { Text("Try again") }
        }
    }
    if (item.status == Status.READY && !item.catalogued) Surface(catalogue, color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (item.draft != null) "A catalogue entry is drafted. Check it." else "Add a catalogue entry.", Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer); Icon(Icons.Next, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** The page itself. Pinch or double tap to zoom; tap a passage to find it in the text. */
@Composable
private fun Scan(file: File, ref: PageRef, blocks: List<Block>, lit: Int?, modifier: Modifier, tap: (Int) -> Unit) {
    var zoom by remember(file) { mutableFloatStateOf(1f) }
    var shift by remember(file) { mutableStateOf(Offset.Zero) }
    val colour = MaterialTheme.colorScheme.primary
    val tapped by rememberUpdatedState(tap)
    BoxWithConstraints(modifier.clipToBounds().background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val ratio = ref.width.toFloat() / ref.height
        // The page fills the width and opens at the top, so its print is legible; short frames show it whole.
        val pageW = if (w / ratio < h) w else minOf(w, h * ratio * 1.0f); val pageH = pageW / ratio
        val left = (w - pageW) / 2; val top = (h - pageH) / 2
        fun held(z: Float, o: Offset) = Offset(o.x.coerceIn(-w * (z - 1), 0f), o.y.coerceIn(-h * (z - 1), 0f))
        LaunchedEffect(lit, file) {
            val b = lit?.let { blocks.getOrNull(it) }?.box?.takeIf { it.size == 4 } ?: return@LaunchedEffect
            // Bring the passage up close enough to compare with its text.
            val z = (w * 0.92f / ((b[2] - b[0]) * pageW)).coerceIn(1f, 3f)
            val cx = left + (b[0] + b[2]) / 2 * pageW
            val bh = (b[3] - b[1]) * pageH * z
            val y = top + b[1] * pageH
            zoom = z; shift = held(z, Offset(w / 2 - cx * z, (if (bh < h * 0.9f) (h - bh) / 2 else h * 0.05f) - y * z))
        }
        Box(Modifier.fillMaxSize()
            .pointerInput(file) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        val z = (zoom * e.calculateZoom()).coerceIn(1f, 6f)
                        if (e.changes.size > 1 || zoom > 1f) {
                            val c = e.changes.map { it.position }.reduce { a, b -> a + b } / e.changes.size.toFloat()
                            shift = held(z, c - (c - shift) * (z / zoom) + e.calculatePan()); zoom = z
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
            .pointerInput(file, blocks) {
                detectTapGestures(onDoubleTap = { p -> if (zoom > 1.1f) { zoom = 1f; shift = Offset.Zero } else { zoom = 2.5f; shift = held(2.5f, p - p * 2.5f) } }) { p ->
                    val x = ((p.x - shift.x) / zoom - left) / pageW; val y = ((p.y - shift.y) / zoom - top) / pageH
                    blocks.indices.filter { i -> blocks[i].box.let { it.size == 4 && x in it[0]..it[2] && y in it[1]..it[3] } }
                        .minByOrNull { i -> blocks[i].box.let { (it[2] - it[0]) * (it[3] - it[1]) } }?.let(tapped)
                }
            }) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }) {
                pageBitmap(file, 2000)?.let { Image(it, "Scan of page ${ref.number}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                Canvas(Modifier.fillMaxSize()) {
                    lit?.let { blocks.getOrNull(it) }?.box?.takeIf { it.size == 4 }?.let { b ->
                        val at = Offset(left + b[0] * pageW, top + b[1] * pageH); val size = Size((b[2] - b[0]) * pageW, (b[3] - b[1]) * pageH)
                        drawRoundRect(colour.copy(alpha = 0.14f), at, size, CornerRadius(6f)); drawRoundRect(colour, at, size, CornerRadius(6f), Stroke(3f / zoom))
                    }
                }
            }
        }
    }
}

@Composable
private fun Passage(block: Block, track: Track, item: Item, lit: Boolean, tap: () -> Unit) {
    val language = if (track == Track.ENGLISH) Language.ENGLISH else item.lang
    val type = MaterialTheme.typography
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val words = block.on(track)
    if (block.text.none { it.isLetterOrDigit() }) return // printer's ornaments
    // Naming the language lets a screen reader choose the right voice.
    fun tagged(s: String, tag: String = language.htmlTag) = AnnotatedString(s, SpanStyle(localeList = LocaleList(tag)))
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (lit) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
        .clickable(onClickLabel = if (lit) "Clear" else "Find on the scan", onClick = tap).padding(10.dp, 7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (words == null) {
            Text(if (block.translationFailed) "This passage could not be translated. The original reads:" else "Not translated yet. The original reads:", style = type.bodyMedium, color = quiet)
            Text(tagged(Text.plain(block.text), item.lang.htmlTag), style = type.bodyLarge)
            return@Column
        }
        when (block.kind) {
            BlockKind.PICTURE -> { Text("Picture, described by machine", style = type.labelMedium, color = quiet); Text(tagged(Text.plain(words)), style = type.bodyMedium.copy(fontStyle = FontStyle.Italic), color = quiet) }
            BlockKind.FURNITURE -> Text(tagged(Text.plain(words)), style = type.bodyMedium, color = quiet)
            BlockKind.TITLE -> Text(tagged(Text.plain(words)), Modifier.semantics { heading() }, style = type.headlineSmall)
            BlockKind.HEADING -> Text(tagged(Text.plain(words)), Modifier.semantics { heading() }, style = type.titleLarge)
            BlockKind.BODY, BlockKind.TABLE -> Text.segments(words).forEach { seg ->
                when (seg) {
                    is Text.Prose -> Text(tagged(Text.flow(seg.text)), style = type.bodyLarge.copy(fontFamily = FontFamily.Serif, textDirection = TextDirection.Content))
                    is Text.Table -> Table(seg.rows) { tagged(it) }
                }
            }
        }
    }
}

@Composable
private fun Table(rows: List<List<String>>, tagged: (String) -> AnnotatedString) {
    val columns = rows.maxOf { it.size }
    val widths = (0 until columns).map { c -> (rows.maxOf { it.getOrElse(c) { "" }.length } * 9 + 24).coerceIn(48, 190).dp }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        rows.forEachIndexed { r, row ->
            Row(Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {}) {
                widths.forEachIndexed { c, w -> Text(tagged(row.getOrElse(c) { "" }), Modifier.width(w).padding(6.dp, 7.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = if (r == 0) FontWeight.SemiBold else null, textAlign = TextAlign.Start) }
            }
            HorizontalDivider(Modifier.width(widths.fold(0.dp) { a, b -> a + b }))
        }
    }
}
