package com.ytdlp.app

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface EngineState {
    data object Initializing : EngineState
    data class Ready(val ytdlpVersion: String, val ffmpegReady: Boolean) : EngineState
    data class Error(val message: String) : EngineState
}

class YtdlpApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        initEngine()
    }

    private fun initEngine() {
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@YtdlpApp)
                val ffmpegOk = runCatching {
                    FFmpeg.getInstance().init(this@YtdlpApp)
                    true
                }.getOrDefault(false)

                val version = runCatching {
                    YoutubeDL.getInstance().version(this@YtdlpApp)
                }.getOrNull() ?: "unknown"

                _engineState.value = EngineState.Ready(
                    ytdlpVersion = version,
                    ffmpegReady = ffmpegOk
                )
            } catch (e: Exception) {
                _engineState.value = EngineState.Error(
                    e.message ?: "Failed to initialize yt-dlp engine"
                )
            }
        }
    }

    companion object {
        private val _engineState = MutableStateFlow<EngineState>(EngineState.Initializing)
        val engineState: StateFlow<EngineState> = _engineState.asStateFlow()
    }
}
