package com.gravador.leve

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast

class RecorderService : Service() {
    companion object {
        @Volatile var gravando = false
    }

    private var projecao: MediaProjection? = null
    private var tela: VirtualDisplay? = null
    private var rec: MediaRecorder? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null) {
            when (intent.action) {
                "INICIAR" -> iniciar(intent)
                "PARAR" -> parar()
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun iniciar(i: Intent) {
        if (gravando) return
        val comMic = i.getBooleanExtra("mic", false)

        val canal = "gravador"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(canal, "Gravação", NotificationManager.IMPORTANCE_LOW)
        )
        val pararIntent = PendingIntent.getService(
            this, 0,
            Intent(this, RecorderService::class.java).setAction("PARAR"),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, canal)
            .setContentTitle("Gravando a tela")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .addAction(android.R.drawable.ic_media_pause, "Parar", pararIntent)
            .setOngoing(true)
            .build()

        var tipo = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (comMic) tipo = tipo or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        startForeground(1, notif, tipo)

        val code = i.getIntExtra("code", 0)
        val data = i.getParcelableExtra<Intent>("data")
        if (data == null) {
            stopSelf()
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data)
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { parar() }
        }, null)
        projecao = proj

        // Tamanho reduzido (720 de largura) para ficar leve
        val dm = resources.displayMetrics
        val escala = if (dm.widthPixels > 720) 720f / dm.widthPixels else 1f
        val w = (dm.widthPixels * escala).toInt() / 2 * 2
        val h = (dm.heightPixels * escala).toInt() / 2 * 2

        // Arquivo em Filmes/GravadorLeve
        val valores = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "gravacao_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GravadorLeve")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores)
        pfd = contentResolver.openFileDescriptor(uri!!, "w")

        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        if (comMic) r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if (comMic) {
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96000)
            r.setAudioSamplingRate(44100)
        }
        r.setVideoSize(w, h)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(2_000_000)
        r.setOutputFile(pfd!!.fileDescriptor)
        r.prepare()
        rec = r

        tela = proj.createVirtualDisplay(
            "gravador", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, null
        )
        r.start()
        gravando = true
    }

    private fun parar() {
        if (!gravando) {
            stopSelf()
            return
        }
        gravando = false
        try { rec?.stop() } catch (e: Exception) { }
        rec?.release(); rec = null
        tela?.release(); tela = null
        projecao?.stop(); projecao = null
        pfd?.close(); pfd = null
        uri?.let {
            val v = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            contentResolver.update(it, v, null, null)
        }
        Toast.makeText(this, "Salvo em Filmes/GravadorLeve", Toast.LENGTH_LONG).show()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
