package com.auraos.tahir.ui.components

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

enum class AvatarPlaybackMode(val label: String) {
    AUTO("Auto"),
    ALWAYS_PLAY("Play"),
    ALWAYS_PAUSE("Calm")
}

object AvatarVideoManager {

    private const val FEMALE_VIDEO_FILENAME = "female_avatar_live.mp4"

    private val _videoVersion = MutableStateFlow(0)
    val videoVersion: StateFlow<Int> = _videoVersion.asStateFlow()

    private val _playbackMode = MutableStateFlow(AvatarPlaybackMode.AUTO)
    val playbackMode: StateFlow<AvatarPlaybackMode> = _playbackMode.asStateFlow()

    fun setPlaybackMode(mode: AvatarPlaybackMode) {
        _playbackMode.value = mode
    }

    fun getFemaleVideoFile(context: Context): File {
        return File(context.applicationContext.filesDir, FEMALE_VIDEO_FILENAME)
    }

    fun hasFemaleVideo(context: Context): Boolean {
        val f = getFemaleVideoFile(context)
        return f.exists() && f.length() > 10_000L
    }

    fun importFemaleVideo(context: Context, uri: Uri): Boolean {
        return runCatching {
            val dest = getFemaleVideoFile(context)
            val tmp = File(context.applicationContext.filesDir, "$FEMALE_VIDEO_FILENAME.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output, bufferSize = 65536)
                }
            } ?: return false
            if (tmp.length() < 10_000L) {
                tmp.delete()
                return false
            }
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)
            _videoVersion.value = _videoVersion.value + 1
            true
        }.getOrDefault(false)
    }

    fun clearFemaleVideo(context: Context) {
        runCatching {
            val dest = getFemaleVideoFile(context)
            if (dest.exists()) dest.delete()
            _videoVersion.value = _videoVersion.value + 1
        }
    }
}
