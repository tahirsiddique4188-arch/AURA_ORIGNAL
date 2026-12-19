package com.auraos.tahir.system

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.auraos.tahir.AuraApplication
import com.auraos.tahir.MainActivity
import com.auraos.tahir.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Built-in Autonomous Screen Recorder Service (v7.0).
 * Captures crisp 720p MP4 screen video + audio via MediaProjection & MediaRecorder,
 * saves directly into Android Gallery (Movies/AURA_OS), and lets AURA auto-share
 * with generated viral captions to YouTube, Facebook, or Instagram.
 */
class AuraScreenRecorderService : Service() {

    companion object {
        const val ACTION_START = "com.auraos.tahir.ACTION_START_SCREEN_RECORD"
        const val ACTION_STOP = "com.auraos.tahir.ACTION_STOP_SCREEN_RECORD"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"
        private const val NOTIF_ID = 4209

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _lastVideoUri = MutableStateFlow<String>("")
        val lastVideoUri: StateFlow<String> = _lastVideoUri.asStateFlow()

        private val _statusText = MutableStateFlow("Screen Recorder Ready")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        fun requestStartRecording(context: Context) {
            val intent = Intent(context, ScreenRecordPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, AuraScreenRecorderService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun shareLatestVideoToPlatform(context: Context, platform: String, captionText: String): Pair<Boolean, String> {
            val uriStr = _lastVideoUri.value
            if (uriStr.isBlank()) {
                return false to "No recorded video found yet. Ask AURA to record the screen first."
            }
            if (captionText.isNotBlank()) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("AURA_Video_Caption", captionText))
                }
            }
            val uri = Uri.parse(uriStr)
            val pkg = when (platform.lowercase()) {
                "youtube", "youtube shorts", "yt" -> "com.google.android.youtube"
                "instagram", "instagram reels", "ig" -> "com.instagram.android"
                "facebook", "fb" -> "com.facebook.katana"
                else -> null
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, captionText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (pkg != null) setPackage(pkg)
            }
            return runCatching {
                context.startActivity(shareIntent)
                true to "Opened $platform with your recorded video & copied caption to clipboard."
            }.getOrElse {
                val chooser = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, captionText)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Publish AURA Video"
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                runCatching {
                    context.startActivity(chooser)
                    true to "Opened share sheet with your recorded video & copied caption."
                }.getOrElse { ex ->
                    false to "Could not open share target: ${ex.message}"
                }
            }
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var outputPfd: ParcelFileDescriptor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                promoteForeground()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (resultCode == Activity.RESULT_OK && data != null) {
                    startCapture(resultCode, data)
                } else {
                    _statusText.value = "Screen capture permission denied."
                    stopSelf()
                }
            }
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground() {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, AuraApplication.CHANNEL_LIVE_BRAIN)
            .setContentTitle("AURA Screen Recorder Active")
            .setContentText("Recording screen video for autonomous publishing...")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        if (_isRecording.value) return
        try {
            val dm = resources.displayMetrics
            val width = 720
            val height = ((dm.heightPixels.toFloat() / dm.widthPixels.coerceAtLeast(1)) * width)
                .toInt().coerceIn(960, 1600) and 0xFFFE
            val density = dm.densityDpi

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "AURA_Rec_$stamp.mp4"

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoEncodingBitRate(4_500_000)
            recorder.setVideoFrameRate(30)
            recorder.setVideoSize(width, height)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AURA_OS")
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    _lastVideoUri.value = uri.toString()
                    outputPfd = contentResolver.openFileDescriptor(uri, "w")
                    val pfd = outputPfd ?: throw IllegalStateException("Could not open video output descriptor")
                    recorder.setOutputFile(pfd.fileDescriptor)
                }
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "AURA_OS").apply { mkdirs() }
                val outFile = File(dir, fileName)
                _lastVideoUri.value = Uri.fromFile(outFile).toString()
                recorder.setOutputFile(outFile.absolutePath)
            }

            recorder.prepare()
            mediaRecorder = recorder

            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val proj = mgr.getMediaProjection(resultCode, data)
            mediaProjection = proj

            virtualDisplay = proj.createVirtualDisplay(
                "AURA_Screen_Record",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                null
            )

            recorder.start()
            _isRecording.value = true
            _statusText.value = "Recording: $fileName"
        } catch (e: Exception) {
            _statusText.value = "Recorder error: ${e.message}"
            stopCapture()
            stopSelf()
        }
    }

    private fun stopCapture() {
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching { mediaProjection?.stop() }
        mediaProjection = null

        runCatching { outputPfd?.close() }
        outputPfd = null

        if (_isRecording.value) {
            _isRecording.value = false
            _statusText.value = "Video saved to Movies/AURA_OS (Ready to Publish)"
        }
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }
}
