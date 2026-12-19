package com.auraos.tahir.system

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle

/**
 * Invisible 1-tap bridge activity that requests Android MediaProjection screen-record consent
 * and starts AuraScreenRecorderService immediately.
 */
class ScreenRecordPermissionActivity : Activity() {

    companion object {
        private const val REQ_CODE = 7741
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_CODE)
    }

    @Deprecated("Standard activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CODE && resultCode == RESULT_OK && data != null) {
            val svc = Intent(this, AuraScreenRecorderService::class.java).apply {
                action = AuraScreenRecorderService.ACTION_START
                putExtra(AuraScreenRecorderService.EXTRA_RESULT_CODE, resultCode)
                putExtra(AuraScreenRecorderService.EXTRA_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        }
        finish()
    }
}
