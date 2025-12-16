package com.aniketproduction.appb

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var requestPermissionsButton: Button
    private lateinit var viewVideosButton: Button

    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        requestPermissionsButton = findViewById(R.id.requestPermissionsButton)
        viewVideosButton = findViewById(R.id.viewVideosButton)

        requestPermissionsButton.setOnClickListener {
            requestPermissions()
        }

        viewVideosButton.setOnClickListener {
            showRecordedVideos()
        }

        checkPermissions()

        // Check if started from broadcast to begin recording
        handleStartRecordingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStartRecordingIntent(intent)
    }

    private fun handleStartRecordingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("START_RECORDING", false) == true) {
            // Start the foreground service from the Activity
            val serviceIntent = Intent(this, VideoRecordingService::class.java).apply {
                action = VideoRecordingService.ACTION_START
            }
            ContextCompat.startForegroundService(this, serviceIntent)

            // Minimize the app after starting recording
            moveTaskToBack(true)
        }
    }

    private fun checkPermissions() {
        val permissions = REQUIRED_PERMISSIONS.toMutableList()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            permissions.remove(Manifest.permission.POST_NOTIFICATIONS)
        }

        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) {
            statusText.text = "Status: All permissions granted\n\nApp B is ready to receive commands from App A"
            requestPermissionsButton.isEnabled = false
        } else {
            statusText.text = "Status: Permissions required\n\nPlease grant permissions to enable recording"
            requestPermissionsButton.isEnabled = true
        }
    }

    private fun requestPermissions() {
        val permissions = REQUIRED_PERMISSIONS.toMutableList()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            permissions.remove(Manifest.permission.POST_NOTIFICATIONS)
        }

        ActivityCompat.requestPermissions(
            this,
            permissions.toTypedArray(),
            PERMISSION_REQUEST_CODE
        )
    }

    private fun showRecordedVideos() {
        val directory = getExternalFilesDir(null) ?: filesDir
        val videoFiles = directory.listFiles { file ->
            file.name.startsWith("video_") && file.name.endsWith(".mp4")
        }?.sortedByDescending { it.lastModified() }

        if (videoFiles.isNullOrEmpty()) {
            Toast.makeText(this, "No recorded videos found", Toast.LENGTH_SHORT).show()
            return
        }

        val fileNames = videoFiles.map { file ->
            val timestamp = file.name.removePrefix("video_").removeSuffix(".mp4").toLongOrNull()
            val date = if (timestamp != null) {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                    .format(java.util.Date(timestamp))
            } else {
                file.name
            }
            "$date (${file.length() / 1024 / 1024}MB)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Recorded Videos (${videoFiles.size})")
            .setItems(fileNames) { _, which ->
                playVideo(videoFiles[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun playVideo(file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(Intent.createChooser(intent, "Play Video"))
        } catch (e: Exception) {
            Toast.makeText(this, "Error playing video: ${e.message}", Toast.LENGTH_LONG).show()
            e.printStackTrace()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            checkPermissions()
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                Toast.makeText(this, "All permissions granted!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Some permissions were denied", Toast.LENGTH_SHORT).show()
            }
        }
    }
}