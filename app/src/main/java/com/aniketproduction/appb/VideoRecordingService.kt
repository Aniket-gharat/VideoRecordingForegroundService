package com.aniketproduction.appb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.view.Surface
import androidx.core.app.NotificationCompat
import java.io.File

class VideoRecordingService : Service() {

    private val CHANNEL_ID = "VideoRecordingChannel"
    private val NOTIFICATION_ID = 1

    private var mediaRecorder: MediaRecorder? = null
    private var cameraDevice: CameraDevice? = null
    private var cameraCaptureSession: CameraCaptureSession? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var isRecording = false
    private var currentVideoPath: String? = null

    companion object {
        const val ACTION_START = "START"
        const val ACTION_STOP = "STOP"
        const val STATUS_UPDATE_ACTION = "com.aniketproduction.appb.STATUS_UPDATE"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startBackgroundThread()
        Log.d("AppB", "Service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!isRecording) {
                    startRecording()
                }
            }
            ACTION_STOP -> {
                if (isRecording) {
                    stopRecording()
                } else {
                    Log.d("AppB", "Stop called but not recording")
                    sendStatusUpdate("IDLE", "Not currently recording")
                }
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startBackgroundThread() {
        backgroundThread = HandlerThread("CameraBackground").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            e.printStackTrace()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Video Recording Service",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Shows recording status"
                setShowBadge(true)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(title: String, text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun startRecording() {
        try {
            val notification = createNotification(
                "Recording Video",
                "App B is recording video"
            )
            startForeground(NOTIFICATION_ID, notification)

            currentVideoPath = getOutputFilePath()
            setupMediaRecorder()
            openCamera()

        } catch (e: Exception) {
            Log.e("AppB", "Failed to start recording", e)
            sendStatusUpdate("ERROR", "Failed to start recording: ${e.message}")
            stopSelf()
        }
    }

    private fun setupMediaRecorder() {
        mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        mediaRecorder?.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(currentVideoPath)
            setVideoEncodingBitRate(10000000)
            setVideoFrameRate(30)
            setVideoSize(1920, 1080)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128000)
            setAudioSamplingRate(44100)
            prepare()
        }
    }

    private fun openCamera() {
        try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList[0]

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    startRecordingSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    Log.e("AppB", "Camera error: $error")
                    sendStatusUpdate("ERROR", "Camera error: $error")
                }
            }, backgroundHandler)
        } catch (e: SecurityException) {
            Log.e("AppB", "Camera permission not granted", e)
            sendStatusUpdate("ERROR", "Camera permission not granted")
        } catch (e: Exception) {
            Log.e("AppB", "Failed to open camera", e)
            sendStatusUpdate("ERROR", "Failed to open camera: ${e.message}")
        }
    }

    private fun startRecordingSession() {
        try {
            val surface = mediaRecorder?.surface
            val previewSurface = Surface(SurfaceTexture(0))

            val captureRequestBuilder = cameraDevice?.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            captureRequestBuilder?.addTarget(surface!!)
            captureRequestBuilder?.addTarget(previewSurface)

            cameraDevice?.createCaptureSession(
                listOf(surface, previewSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        cameraCaptureSession = session
                        try {
                            session.setRepeatingRequest(
                                captureRequestBuilder?.build()!!,
                                null,
                                backgroundHandler
                            )
                            mediaRecorder?.start()
                            isRecording = true
                            sendStatusUpdate("RECORDING", "Recording started successfully")
                            Log.d("AppB", "Recording started")
                        } catch (e: Exception) {
                            Log.e("AppB", "Failed to start recording", e)
                            sendStatusUpdate("ERROR", "Failed to start recording: ${e.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.e("AppB", "Failed to configure camera session")
                        sendStatusUpdate("ERROR", "Failed to configure camera")
                    }
                },
                backgroundHandler
            )
        } catch (e: Exception) {
            Log.e("AppB", "Failed to start recording session", e)
            sendStatusUpdate("ERROR", "Failed to start recording: ${e.message}")
        }
    }

    private fun stopRecording() {
        Log.d("AppB", "stopRecording called, isRecording: $isRecording")

        try {
            // Stop capture session first
            if (cameraCaptureSession != null) {
                try {
                    cameraCaptureSession?.stopRepeating()
                    cameraCaptureSession?.abortCaptures()
                    cameraCaptureSession?.close()
                    Log.d("AppB", "Camera capture session stopped")
                } catch (e: Exception) {
                    Log.e("AppB", "Error stopping capture session", e)
                }
                cameraCaptureSession = null
            }

            // Stop MediaRecorder
            if (mediaRecorder != null && isRecording) {
                try {
                    mediaRecorder?.stop()
                    Log.d("AppB", "MediaRecorder stopped successfully")
                } catch (e: Exception) {
                    Log.e("AppB", "Error stopping MediaRecorder (this is sometimes normal)", e)
                }

                try {
                    mediaRecorder?.reset()
                    mediaRecorder?.release()
                    Log.d("AppB", "MediaRecorder released")
                } catch (e: Exception) {
                    Log.e("AppB", "Error releasing MediaRecorder", e)
                }
                mediaRecorder = null
            }

            // Close camera
            if (cameraDevice != null) {
                try {
                    cameraDevice?.close()
                    Log.d("AppB", "Camera closed")
                } catch (e: Exception) {
                    Log.e("AppB", "Error closing camera", e)
                }
                cameraDevice = null
            }

            if (isRecording) {
                isRecording = false
                val file = File(currentVideoPath ?: "")
                if (file.exists() && file.length() > 0) {
                    sendStatusUpdate("STOPPED", "Recording stopped. Video saved (${file.length() / 1024}KB)")
                    Log.d("AppB", "Recording stopped successfully, file: ${file.absolutePath}, size: ${file.length()}")
                } else {
                    sendStatusUpdate("ERROR", "Recording stopped but file may be corrupted")
                    Log.e("AppB", "Video file is missing or empty")
                }
            }

        } catch (e: Exception) {
            Log.e("AppB", "Failed to stop recording", e)
            sendStatusUpdate("ERROR", "Failed to stop recording: ${e.message}")
            // Ensure cleanup even if there's an error
            isRecording = false
            mediaRecorder = null
            cameraDevice = null
            cameraCaptureSession = null
        }
    }

    private fun getOutputFilePath(): String {
        val directory = getExternalFilesDir(null) ?: filesDir
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val timestamp = System.currentTimeMillis()
        val file = File(directory, "video_$timestamp.mp4")
        Log.d("AppB", "Output file: ${file.absolutePath}")
        return file.absolutePath
    }

    private fun sendStatusUpdate(status: String, message: String) {
        Log.d("AppB", "Sending status update: $status - $message")
        val intent = Intent(STATUS_UPDATE_ACTION).apply {
            putExtra("status", status)
            putExtra("message", message)
            setPackage("com.aniketproduction.appa")
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("AppB", "Service onDestroy called")
        if (isRecording) {
            stopRecording()
        }
        stopBackgroundThread()
        Log.d("AppB", "Service destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}