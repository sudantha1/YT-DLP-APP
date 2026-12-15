package com.ytdlp.app.model

data class VideoFormatItem(
    val formatId: String,
    val ext: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val vcodec: String,
    val acodec: String,
    val fileSizeBytes: Long,
    val note: String
) {
    val isVideo: Boolean get() = vcodec != "none" && vcodec.isNotBlank()
    val isAudioOnly: Boolean get() = !isVideo && acodec != "none" && acodec.isNotBlank()
    val hasBoth: Boolean get() = isVideo && acodec != "none" && acodec.isNotBlank()

    val resolutionLabel: String
        get() {
            val shortSide = when {
                width > 0 && height > 0 -> minOf(width, height)
                height > 0 -> height
                else -> 0
            }
            return if (shortSide > 0) "${shortSide}p" else "Video"
        }

    fun readableSize(): String {
        if (fileSizeBytes <= 0L) return "Unknown size"
        val mb = fileSizeBytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.2f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb)
        }
    }
}

data class VideoMeta(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnail: String,
    val formats: List<VideoFormatItem>
) {
    fun formattedDuration(): String {
        if (durationSec <= 0L) return "--:--"
        val hours = durationSec / 3600
        val mins = (durationSec % 3600) / 60
        val secs = durationSec % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELED
}

data class DownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val formatSpec: String,
    val formatLabel: String,
    val isAudioOnly: Boolean,
    val progress: Float = 0f,
    val speedOrEta: String = "Queued",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val outputPath: String? = null,
    val errorMessage: String? = null
) {
    val isActive: Boolean
        get() = status == DownloadStatus.QUEUED ||
                status == DownloadStatus.DOWNLOADING ||
                status == DownloadStatus.MERGING
}
