package com.aniketproduction.appb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

class CommandReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_START_RECORDING = "com.aniketproduction.appb.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.aniketproduction.appb.STOP_RECORDING"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return

        Log.d("AppB", "Received command: ${intent.action}")

        when (intent.action) {
            ACTION_START_RECORDING -> {
                // Launch MainActivity first to bring app to foreground
                val mainIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("START_RECORDING", true)
                }
                context.startActivity(mainIntent)
            }

            ACTION_STOP_RECORDING -> {
                val serviceIntent = Intent(context, VideoRecordingService::class.java).apply {
                    action = VideoRecordingService.ACTION_STOP
                }
                context.startService(serviceIntent)
            }
        }
    }
}