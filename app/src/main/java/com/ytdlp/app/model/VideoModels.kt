package com.ytdlp.app.model

data class VideoFormatItem(
    val formatId: String,
    val ext: String,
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
