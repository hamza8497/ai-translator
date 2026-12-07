package com.garments.magictranslate

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val langNames = arrayOf("English", "Russian", "Spanish", "French", "German", "Italian", "Portuguese", "Dutch", "Polish", "Turkish", "Arabic", "Chinese (Simplified)", "Japanese", "Korean", "Hindi", "Urdu", "Indonesian", "Malay", "Vietnamese", "Thai", "Swedish", "Danish", "Norwegian", "Greek", "Czech", "Ukrainian", "Romanian")
    private val langCodes = arrayOf("en", "ru", "es", "fr", "de", "it", "pt", "nl", "pl", "tr", "ar", "zh-CN", "ja", "ko", "hi", "ur", "id", "ms", "vi", "th", "sv", "da", "no", "el", "cs", "uk", "ro")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val spinner = findViewById<Spinner>(R.id.langSpinner)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, langNames)
        val savedCode = prefs.getString("buyer_lang", "en")
        val idx = langCodes.indexOf(savedCode)
        if (idx >= 0) spinner.setSelection(idx)

        val apiInput = findViewById<EditText>(R.id.apiKeyInput)
        apiInput.setText(prefs.getString("gemini_key", ""))

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "Overlay Permission is already ON", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnAccessPerm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnStartBubble).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Please turn ON Overlay Permission (Step 1) first!", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val selectedCode = langCodes[spinner.selectedItemPosition]
            prefs.edit()
                .putString("gemini_key", apiInput.text.toString().trim())
                .putString("buyer_lang", selectedCode)
                .apply()

            val svc = Intent(this, FloatingTranslateService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
            Toast.makeText(this, "Magic Buttons Started!", Toast.LENGTH_SHORT).show()
        }
    }
}
