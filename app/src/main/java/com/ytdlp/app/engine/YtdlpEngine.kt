package com.ytdlp.app.engine

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.ytdlp.app.model.VideoFormatItem
import com.ytdlp.app.model.VideoMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

object YtdlpEngine {

    suspend fun fetchInfo(
        url: String,
        processId: String = "fetch_info"
    ): Result<VideoMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val request = YoutubeDLRequest(url.trim()).apply {
                addOption("--dump-single-json")
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--skip-download")
            }

            val response = YoutubeDL.getInstance().execute(request, processId)
            val rawOut = response.out.trim()
            val jsonStart = rawOut.indexOf('{')
            if (jsonStart == -1) {
                error(response.err.ifBlank { "No metadata returned by yt-dlp" })
            }

            val json = JSONObject(rawOut.substring(jsonStart))
            val formatsArray = json.optJSONArray("formats")
            val parsedFormats = mutableListOf<VideoFormatItem>()

            if (formatsArray != null) {
                for (i in 0 until formatsArray.length()) {
                    val obj = formatsArray.optJSONObject(i) ?: continue
                    val formatId = obj.optString("format_id", "")
                    val ext = obj.optString("ext", "")
                    if (formatId.isBlank() || ext == "mhtml") continue

                    val vcodec = obj.optString("vcodec", "none")
                    val acodec = obj.optString("acodec", "none")
                    if (vcodec == "none" && acodec == "none") continue

                    val size = obj.optLong("filesize", 0L).let { exact ->
                        if (exact > 0L) exact else obj.optLong("filesize_approx", 0L)
                    }

                    parsedFormats.add(
                        VideoFormatItem(
                            formatId = formatId,
                            ext = ext,
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            fps = obj.optInt("fps", 0),
                            vcodec = vcodec,
                            acodec = acodec,
                            fileSizeBytes = size,
                            note = obj.optString("format_note", "")
                        )
                    )
                }
            }

            val sortedFormats = parsedFormats
                .sortedWith(
                    compareByDescending<VideoFormatItem> { it.isVideo }
                        .thenByDescending { minOf(it.width.takeIf { w -> w > 0 } ?: it.height, it.height) }
                        .thenByDescending { it.fileSizeBytes }
                )

            VideoMeta(
                url = url.trim(),
                title = json.optString("title", "Untitled"),
                uploader = json.optString("uploader", json.optString("channel", "Unknown")),
                durationSec = json.optLong("duration", 0L),
                thumbnail = json.optString("thumbnail", ""),
                formats = sortedFormats
            )
        }
    }

    suspend fun download(
        url: String,
        formatSpec: String,
        isAudioOnly: Boolean,
        outputDir: File,
        processId: String,
        onProgress: (progress: Float, etaInSeconds: Long, line: String) -> Unit
    ): Result<File?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!outputDir.exists()) outputDir.mkdirs()

            val outputTemplate = File(outputDir, "%(title).80B [%(id)s].%(ext)s").absolutePath
            val request = YoutubeDLRequest(url.trim()).apply {
                addOption("-f", formatSpec)
                addOption("-o", outputTemplate)
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--newline")
                addOption("--print", "after_move:filepath")
                if (!isAudioOnly) {
                    addOption("--merge-output-format", "mp4")
                    addOption("--postprocessor-args", "ffmpeg:-c copy")
                }
            }

            val response = YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
                onProgress(progress, eta, line)
            }

            val finalPath = response.out
                .lineSequence()
                .map { it.trim() }
                .lastOrNull { it.isNotBlank() && File(it).exists() }

            finalPath?.let { File(it) }
        }
    }

    fun cancel(processId: String): Boolean {
        return runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.getOrDefault(false)
    }
}
