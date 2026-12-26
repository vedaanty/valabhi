package dev.valabhi.core

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*
import kotlinx.coroutines.runBlocking

/**
 * Makes the sample records with the real Sarvam service. It spends credits, so it runs only when asked:
 * `SARVAM_API_KEY=... ./gradlew :core:test --tests '*LiveSamples*' -PsamplesIn=DIR -PsamplesOut=DIR`
 * Each folder in DIR holds page images and about.properties. Finished records are left alone.
 */
class LiveSamples {
    @Test fun make() = runBlocking {
        val input = File(System.getProperty("samples.in") ?: return@runBlocking)
        val store = Store(File(System.getProperty("samples.out")))
        val pipe = Pipeline(store, SarvamClient { System.getenv("SARVAM_API_KEY").orEmpty() }, tempDir())
        for (dir in input.listFiles()!!.filter { it.isDirectory }.sorted()) {
            val about = java.util.Properties().apply { File(dir, "about.properties").reader().use(::load) }
            val source = about.getProperty("source")
            val item = store.items.value.firstOrNull { it.source == source } ?: store.create(about.getProperty("title"), Language.of(about.getProperty("language")),
                ContentType.PRINTED, TranslationStyle.FAITHFUL, dir.listFiles { f -> f.extension == "jpg" }!!.sorted().map { f ->
                    val i = ImageIO.read(f); NewPage(i.width, i.height) { f.inputStream() } })
                .let { store.update(it.id) { i -> i.copy(source = source, rights = about.getProperty("rights")) }!! }
            val t = System.currentTimeMillis()
            assertEquals(Pipeline.Outcome.DONE, pipe.process(item.id), store.get(item.id)?.error)
            val done = store.get(item.id)!!
            about.getProperty("speak", "").split(',').filter { it.isNotBlank() }.forEach { p ->
                val page = p.trim().toInt()
                store.text(item.id, page)!!.blocks.indices.forEach { b -> Track.entries.forEach { pipe.speak(done, page, b, it) } }
            }
            File(input, "${about.getProperty("slug")}.zip").outputStream().use { Exporter(store).bag(store.get(item.id)!!, it) }
            println("SAMPLE ${done.title}: ${done.pages.size} pages in ${(System.currentTimeMillis() - t) / 1000}s\nDRAFT ${done.draft}")
        }
    }
}
