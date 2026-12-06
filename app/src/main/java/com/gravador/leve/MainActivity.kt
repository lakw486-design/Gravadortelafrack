package com.gravador.leve

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout

class MainActivity : Activity() {
    private lateinit var btn: Button
    private lateinit var mic: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        mic = CheckBox(this).apply { text = "Gravar microfone" }
        btn = Button(this)
        btn.setOnClickListener {
            if (RecorderService.gravando) {
                startService(Intent(this, RecorderService::class.java).setAction("PARAR"))
                btn.postDelayed({ atualizar() }, 600)
            } else {
                pedirPermissoes()
            }
        }
        layout.addView(mic)
        layout.addView(btn)
        setContentView(layout)
    }

    override fun onResume() {
        super.onResume()
        atualizar()
    }

    private fun atualizar() {
        btn.text = if (RecorderService.gravando) "■ Parar gravação" else "● Iniciar gravação"
    }

    private fun pedirPermissoes() {
        val faltam = mutableListOf<String>()
        if (mic.isChecked &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) faltam.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) faltam.add(Manifest.permission.POST_NOTIFICATIONS)

        if (faltam.isEmpty()) capturar() else requestPermissions(faltam.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        capturar()
    }

    @Suppress("DEPRECATION")
    private fun capturar() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), 2)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 2 && resultCode == RESULT_OK && data != null) {
            val comMic = mic.isChecked &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val i = Intent(this, RecorderService::class.java)
                .setAction("INICIAR")
                .putExtra("code", resultCode)
                .putExtra("data", data)
                .putExtra("mic", comMic)
            startForegroundService(i)
            btn.postDelayed({ atualizar() }, 600)
        }
    }
}
