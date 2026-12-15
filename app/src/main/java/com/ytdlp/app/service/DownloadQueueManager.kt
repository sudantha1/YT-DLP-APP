package com.ytdlp.app.service

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ytdlp.app.engine.YtdlpEngine
import com.ytdlp.app.model.DownloadStatus
import com.ytdlp.app.model.DownloadTask
import com.ytdlp.app.model.VideoFormatItem
import com.ytdlp.app.model.VideoMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

object DownloadQueueManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueChannel = Channel<String>(Channel.UNLIMITED)
    private var workerStarted = false

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val speedRegex = Regex("""at\s+([^\s]+/s)""")

    fun enqueue(context: Context, meta: VideoMeta, format: VideoFormatItem) {
        val appContext = context.applicationContext
        ensureWorker(appContext)

        val formatSpec = when {
            format.isAudioOnly || format.hasBoth -> format.formatId
            else -> "${format.formatId}+bestaudio[ext=m4a]/${format.formatId}+bestaudio/best"
        }

        val label = when {
            format.isAudioOnly -> "Audio (${format.ext})"
            format.hasBoth -> "${format.resolutionLabel} (${format.ext})"
            else -> "${format.resolutionLabel} (Auto Merge)"
        }

        val task = DownloadTask(
            id = "dl_${UUID.randomUUID().toString().take(8)}",
            url = meta.url,
            title = meta.title,
            formatSpec = formatSpec,
            formatLabel = label,
            isAudioOnly = format.isAudioOnly
        )

        _tasks.update { listOf(task) + it }
        queueChannel.trySend(task.id)

        val serviceIntent = Intent(appContext, DownloadForegroundService::class.java)
        ContextCompat.startForegroundService(appContext, serviceIntent)
    }

    fun cancelTask(taskId: String) {
        val current = _tasks.value.find { it.id == taskId } ?: return
        if (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.MERGING) {
            YtdlpEngine.cancel(taskId)
        }
        updateTask(taskId) {
            it.copy(
                status = DownloadStatus.CANCELED,
                speedOrEta = "Canceled"
            )
        }
    }

    private fun ensureWorker(appContext: Context) {
        if (workerStarted) return
        workerStarted = true
        scope.launch {
            for (taskId in queueChannel) {
                val task = _tasks.value.find { it.id == taskId } ?: continue
                if (task.status == DownloadStatus.CANCELED) continue

                processTask(appContext, task)
            }
        }
    }

    private suspend fun processTask(appContext: Context, task: DownloadTask) {
        val baseDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(appContext.filesDir, "downloads")
        val targetDir = File(baseDir, "YTDLP")

        updateTask(task.id) {
            it.copy(status = DownloadStatus.DOWNLOADING, speedOrEta = "Starting...")
        }

        var lastUiUpdateMs = 0L

        val result = YtdlpEngine.download(
            url = task.url,
            formatSpec = task.formatSpec,
            isAudioOnly = task.isAudioOnly,
            outputDir = targetDir,
            processId = task.id
        ) { progress, etaSec, line ->
            val now = SystemClock.elapsedRealtime()
            val isMerging = line.contains("[Merger]", ignoreCase = true) ||
                    line.contains("[ExtractAudio]", ignoreCase = true)

            if (now - lastUiUpdateMs < 250L && !isMerging && progress < 99.9f) {
                return@download
            }
            lastUiUpdateMs = now

            val speedMatch = speedRegex.find(line)?.groupValues?.getOrNull(1)
            val statusText = when {
                isMerging -> "Merging streams..."
                speedMatch != null && etaSec > 0 -> "$speedMatch • ETA ${etaSec}s"
                speedMatch != null -> speedMatch
                progress > 0f -> "${progress.toInt()}%"
                else -> "Downloading..."
            }

            updateTask(task.id) { current ->
                if (current.status == DownloadStatus.CANCELED) current
                else current.copy(
                    status = if (isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING,
                    progress = progress.coerceIn(0f, 100f),
                    speedOrEta = statusText
                )
            }
        }

        val latest = _tasks.value.find { it.id == task.id }
        if (latest?.status == DownloadStatus.CANCELED) {
            cleanupTempFiles(targetDir)
            return
        }

        result.onSuccess { savedFile ->
            updateTask(task.id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 100f,
                    speedOrEta = savedFile?.name ?: "Completed",
                    outputPath = savedFile?.absolutePath
                )
            }
        }.onFailure { err ->
            updateTask(task.id) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    speedOrEta = "Failed",
                    errorMessage = err.message ?: "Download failed"
                )
            }
        }
    }

    private fun cleanupTempFiles(dir: File) {
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part") || file.name.endsWith(".ytdl")) {
                runCatching { file.delete() }
            }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }
}
