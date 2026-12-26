package dev.valabhi.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.valabhi.core.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) = Scaffold(
    containerColor = MaterialTheme.colorScheme.background, bottomBar = bottom, content = content,
    topBar = {
        TopAppBar({ Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, navigationIcon = { IconButton(back) { Icon(Icons.Back, "Back") } }, actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background))
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePicker(language: Language, pick: (Language) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField("${language.english}  ${if (language == Language.ENGLISH) "" else language.native}".trim(), {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable), readOnly = true,
            label = { Text("Language on the page") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) {
            Language.entries.forEach { DropdownMenuItem({ Text(if (it == Language.ENGLISH) it.english else "${it.english}  ${it.native}") }, { pick(it); open = false }) }
        }
    }
}

@Composable
fun <T> Choice(label: String, options: List<Pair<T, String>>, chosen: T, pick: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, name) -> SegmentedButton(value == chosen, { pick(value) }, SegmentedButtonDefaults.itemShape(i, options.size)) { Text(name, maxLines = 1) } }
    }
}

val pageKinds = listOf(ContentType.PRINTED to "Printed", ContentType.HANDWRITTEN to "Handwritten", ContentType.MIXED to "Both")
val styles = listOf(TranslationStyle.FAITHFUL to "Faithful", TranslationStyle.EVERYDAY to "Everyday")

@Composable
fun NewRecordScreen(files: List<File>, back: () -> Unit, save: suspend (String, Language, ContentType, TranslationStyle) -> Unit) {
    val prefs = LocalContext.current.app.prefs
    var title by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf(Language.of(prefs.getString("language", "hi-IN")!!)) }
    var type by rememberSaveable { mutableStateOf(ContentType.PRINTED) }
    var style by rememberSaveable { mutableStateOf(TranslationStyle.FAITHFUL) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Page("New record", back, bottom = {
        Column(Modifier.navigationBarsPadding().imePadding().padding(20.dp, 10.dp)) {
            Text("The pages go to Sarvam in India to be read and translated. Sarvam's documents say it keeps them for up to 45 days. Your archive itself stays on this phone.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({
                saving = true; error = null
                scope.launch {
                    try {
                        prefs.edit().putString("language", language.code).apply()
                        withContext(Dispatchers.IO) { files.forEach { if (!it.exists()) throw IOException("The pages are no longer here. Scan them again.") } }
                        save(title, language, type, style)
                    } catch (e: IOException) { error = e.message ?: "The record could not be saved. The phone may be full."; saving = false }
                }
            }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 54.dp), enabled = !saving && files.isNotEmpty()) { Text(if (saving) "Saving…" else "Save and read ${pages(files.size)}") }
        }
    }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(files) { i, f ->
                    Box(Modifier.size(104.dp, 142.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        pageBitmap(f, 400)?.let { Image(it, "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Title, if you know it") }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
            LanguagePicker(language) { language = it }
            Choice("What is on the page?", pageKinds, type) { type = it }
            if (language.mayura) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice("English translation", styles, style) { style = it }
                Text(if (style == TranslationStyle.FAITHFUL) "Stays close to the original wording. Best for records." else "Plain, modern English. Easier to follow, less exact.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Shows the machine's draft beside the words it rests on. Nothing is approved until a person saves it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogueScreen(archive: Archive, item: Item, back: () -> Unit) {
    val draft = item.draft.takeUnless { item.catalogued }
    val given = item.title.takeUnless { it == "Untitled" }.orEmpty()
    var title by rememberSaveable { mutableStateOf(given.ifEmpty { draft?.title?.value.orEmpty() }) }
    var creator by rememberSaveable { mutableStateOf(item.creator.ifEmpty { draft?.creator?.value.orEmpty() }) }
    var date by rememberSaveable { mutableStateOf(item.date.ifEmpty { draft?.date?.value.orEmpty() }) }
    var kind by rememberSaveable { mutableStateOf(item.kind.ifEmpty { draft?.kind.orEmpty() }) }
    var subjects by rememberSaveable { mutableStateOf(item.subjects.ifEmpty { draft?.subjects.orEmpty() }.joinToString(", ")) }
    var notes by rememberSaveable { mutableStateOf(item.notes.ifEmpty { draft?.summary.orEmpty() }) }
    var rights by rememberSaveable { mutableStateOf(item.rights) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Page("Catalogue entry", back, bottom = {
        Button({
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        archive.store.update(item.id, "Catalogue entry checked by a person") {
                            it.copy(title = title.trim().ifEmpty { "Untitled" }, creator = creator.trim(), date = date.trim(), kind = kind.trim(), notes = notes.trim(), rights = rights.trim(),
                                subjects = subjects.split(',').map(String::trim).filter(String::isNotEmpty), catalogued = true)
                        }
                    }
                    back()
                } catch (_: IOException) { error = true }
            }
        }, Modifier.navigationBarsPadding().imePadding().padding(20.dp, 10.dp).fillMaxWidth().heightIn(min = 54.dp)) {
            Icon(Icons.Check, null); Spacer(Modifier.width(10.dp)); Text(if (item.catalogued) "Save changes" else "I have checked this")
        }
    }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (error) Text("The entry could not be saved. The phone may be full.", color = MaterialTheme.colorScheme.error)
            if (draft != null) Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                Text("Drafted by Sarvam 105B from the scanned text. Old print is easy to misread, so compare each line with the page before you approve it.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Entry("Title", title, { title = it }, draft?.title)
            Entry("Creator", creator, { creator = it }, draft?.creator)
            Entry("Date", date, { date = it }, draft?.date, isDate = true)
            Entry("Type", kind, { kind = it })
            Entry("Subjects, separated by commas", subjects, { subjects = it })
            Entry("Notes", notes, { notes = it }, lines = 3)
            Entry("Rights", rights, { rights = it })
            if (rights.isBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Public domain", "Rights not known", "Permission given by the owner").forEach { SuggestionChip({ rights = it }, { Text(it) }) }
            }
            if (item.source.isNotEmpty()) Text("Source: ${item.source}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Entry(label: String, value: String, change: (String) -> Unit, from: Suggestion? = null, isDate: Boolean = false, lines: Int = 1) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
    if (from == null || from.value.isEmpty()) return@Column
    if (from.found) Text("Page ${from.page} reads: “${from.quote}”", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val warning = when {
        !from.found -> "The quoted words were not found on any page. Check the scan."
        isDate && Text.oddYear(from.quote) && from.differs -> "The text reads ${Text.latinDigits(from.quote)}, which is an unlikely year. The draft changed it. Check the scan."
        from.differs -> "The draft differs from the number on the page. Check the scan."
        isDate && Text.oddYear(from.quote) -> "That is an unlikely year. A digit may have been misread. Check the scan."
        else -> null
    }
    if (warning != null) Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
        Text(warning, Modifier.padding(12.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
fun AboutScreen(back: () -> Unit) = Page("About", back) { inner ->
    Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable fun head(s: String) = Text(s, Modifier.padding(top = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        @Composable fun body(s: String) = Text(s, style = MaterialTheme.typography.bodyLarge)
        body("Valabhi keeps India's paper records and makes them readable. It is named after a city in Gujarat where, around the 5th or 6th century, monks met to write down texts that had been passed on by memory.")
        head("What is kept")
        body("Scans are never retouched. Text, English and audio are made by machine and kept apart from the scan. Machines make mistakes, so check the scan before you quote anything.")
        head("Where your records live")
        body("Your archive is on this phone only. If the app is removed, the archive goes with it. Export each finished record and keep the copy somewhere safe.")
        head("What is sent")
        body("Pages, text to translate and passages to read aloud go through Valabhi's server to Sarvam. The server does not store them. Sarvam's documents say it keeps pages for up to 45 days. Do not scan anything you are not allowed to share.")
        head("Shared limit")
        body("Reading and translation cost money, so each phone has a daily limit while Valabhi is on trial.")
        head("Made with")
        body("Sarvam Document AI reads the pages. Sarvam Translate and Mayura write the English. Sarvam 105B drafts catalogue entries. Bulbul reads aloud.")
        head("Samples")
        body("The three sample records are old publications from the Internet Archive. Each one's source and rights are in its catalogue entry.")
    }
}
