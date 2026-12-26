package dev.valabhi.app

import android.app.Application
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.valabhi.core.*
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** The one store and pipeline shared by the screens and the background worker. */
class Archive(val store: Store, val pipeline: Pipeline, val exporter: Exporter)

class ValabhiApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs by lazy { getSharedPreferences("valabhi", MODE_PRIVATE) }
    lateinit var archive: Deferred<Archive> private set

    override fun onCreate() {
        super.onCreate()
        archive = scope.async(Dispatchers.IO) {
            val root = File(filesDir, "archive").apply { mkdirs() }
            if (prefs.getInt("samples", 0) < 1) {
                assets.list("samples").orEmpty().forEach { copySample(it, root) }
                prefs.edit().putInt("samples", 1).apply()
            }
            val store = Store(root)
            val device = prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
            val api = SarvamClient(BuildConfig.SERVER, viaServer = true) { device }
            store.items.value.filter { it.status != Status.READY && it.status != Status.FAILED }.forEach { enqueue(it.id) }
            Archive(store, Pipeline(store, api, cacheDir), Exporter(store))
        }
    }

    private fun copySample(id: String, root: File) {
        val target = File(root, id)
        if (target.exists()) return
        val temp = File(cacheDir, "sample-$id").apply { deleteRecursively() }
        fun copy(path: String, to: File) {
            val children = assets.list(path).orEmpty()
            if (children.isEmpty()) assets.open(path).use { i -> to.apply { parentFile!!.mkdirs() }.outputStream().use(i::copyTo) }
            else children.forEach { copy("$path/$it", File(to, it)) }
        }
        copy("samples/$id", temp)
        temp.renameTo(target)
    }

    fun enqueue(id: String, restart: Boolean = false) {
        val work = OneTimeWorkRequestBuilder<ReadWorker>()
            .setInputData(workDataOf("id" to id))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(this).enqueueUniqueWork("read-$id", if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work)
    }
}

val Context.app get() = applicationContext as ValabhiApp

class ReadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val pipeline = applicationContext.app.archive.await().pipeline
        return when (pipeline.process(id)) {
            Pipeline.Outcome.DONE -> Result.success()
            Pipeline.Outcome.FAILED -> Result.failure()
            Pipeline.Outcome.TRY_LATER -> if (runAttemptCount < 6) Result.retry() else { pipeline.giveUp(id); Result.failure() }
        }
    }
}
