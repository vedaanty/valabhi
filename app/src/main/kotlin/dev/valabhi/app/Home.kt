package dev.valabhi.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.valabhi.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun pages(n: Int) = if (n == 1) "1 page" else "$n pages"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(archive: Archive, items: List<Item>, open: (String, Int) -> Unit, scan: () -> Unit, importPhotos: () -> Unit, importPdf: () -> Unit, about: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val hits by produceState<List<Hit>?>(null, query, items.size) {
        if (query.isBlank()) { value = null; return@produceState }
        delay(200)
        value = withContext(Dispatchers.IO) { archive.store.search(query) }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(scan, Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(min = 58.dp)) {
                    Icon(Icons.Camera, null); Spacer(Modifier.width(12.dp)); Text("Scan a record", style = MaterialTheme.typography.titleMedium)
                }
                Row {
                    TextButton(importPhotos) { Text("Import photos") }
                    TextButton(importPdf) { Text("Import a PDF") }
                }
            }
        },
    ) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(inner).imePadding(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "top") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Valabhi", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                    IconButton(about) { Icon(Icons.Info, "About Valabhi") }
                }
            }
            item(key = "search") {
                TextField(
                    query, { query = it }, Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape), singleLine = true, shape = CircleShape,
                    placeholder = { Text("Search every page") }, leadingIcon = { Icon(Icons.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Close, "Clear search") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = MaterialTheme.colorScheme.background.copy(alpha = 0f), unfocusedIndicatorColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
            val found = hits
            if (found == null || query.isBlank()) {
                item(key = "count") {
                    val n = items.sumOf { it.pages.size }
                    Text(if (items.isEmpty()) "Nothing saved yet. Scan a record to begin." else "${if (items.size == 1) "1 record" else "${items.size} records"}, ${pages(n)} saved",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(items, key = { it.id }) { RecordCard(archive, it) { open(it.id, 1) } }
            } else {
                item(key = "found") {
                    Text(if (found.isEmpty()) "No page mentions “${query.trim()}”. Try the original language or English." else "Found on ${pages(found.size)}",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(found, key = { "${it.item.id}/${it.page}" }) { HitCard(it, query.trim()) { open(it.item.id, it.page) } }
            }
        }
    }
}

@Composable
private fun RecordCard(archive: Archive, item: Item, open: () -> Unit) {
    Card(open, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow), border = CardDefaults.outlinedCardBorder()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp, 98.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                pageBitmap(archive.store.pageFile(item.id, item.pages.first()), 300)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
            }
            Column(Modifier.padding(start = 16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(item.lang.english, pages(item.pages.size), "Sample".takeIf { item.source.isNotEmpty() }).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                val (text, colour) = status(item)
                Text(text, color = colour, style = MaterialTheme.typography.labelLarge)
                progress(item)?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().padding(top = 4.dp), drawStopIndicator = {}) }
            }
        }
    }
}

@Composable
fun status(item: Item): Pair<String, androidx.compose.ui.graphics.Color> {
    val c = MaterialTheme.colorScheme
    return when (item.status) {
        Status.QUEUED -> "Waiting to be read" to c.secondary
        Status.READING -> "Reading, ${item.pagesRead} of ${item.pages.size}" to c.secondary
        Status.TRANSLATING -> (if (item.translatedPages < item.pages.size) "Translating, ${item.translatedPages} of ${item.pages.size}" else "Drafting the catalogue entry") to c.secondary
        Status.FAILED -> "Stopped. Open to see why" to c.error
        Status.READY -> if (item.catalogued) "Ready" to c.tertiary else "Check the catalogue entry" to c.primary
    }
}

fun progress(item: Item): Float? {
    val n = item.pages.size.toFloat()
    return when (item.status) {
        Status.QUEUED -> 0f
        Status.READING -> item.pagesRead / n * 0.4f
        Status.TRANSLATING -> 0.4f + item.translatedPages / n * 0.55f
        else -> null
    }
}

@Composable
private fun HitCard(hit: Hit, query: String, open: () -> Unit) {
    Card(open, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow), border = CardDefaults.outlinedCardBorder()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${hit.item.title}, page ${hit.page}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            val mark = SpanStyle(fontWeight = FontWeight.Bold, background = MaterialTheme.colorScheme.secondaryContainer, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(buildAnnotatedString {
                var at = 0
                while (true) {
                    val i = hit.snippet.indexOf(query, at, ignoreCase = true)
                    if (i < 0) { append(hit.snippet.substring(at)); break }
                    append(hit.snippet.substring(at, i)); withStyle(mark) { append(hit.snippet.substring(i, i + query.length)) }
                    at = i + query.length
                }
            }, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
