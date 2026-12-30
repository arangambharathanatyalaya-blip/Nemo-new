
package com.nemo.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var apiKeyInput: EditText

    companion object {
        private const val PERMISSION_REQUEST = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (24 * dp).toInt(),
                (32 * dp).toInt(),
                (24 * dp).toInt(),
                (24 * dp).toInt()
            )
        }

        setContentView(
            ScrollView(this).apply {
                addView(root)
            }
        )

        root.addView(TextView(this).apply {
            text = "Nemo"
            textSize = 30f
        })

        root.addView(TextView(this).apply {
            text = """
                Your floating AI assistant.

                Complete the setup below and press Start Nemo.

                Long-press the floating ball to open its options.
                Ask Nemo about your calendar directly in chat.
            """.trimIndent()

            textSize = 15f
            setPadding(0, (12 * dp).toInt(), 0, (20 * dp).toInt())
        })

        apiKeyInput = EditText(this).apply {
            hint = "Gemini API key"
            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD

            setText(
                Cfg.p(this@MainActivity)
                    .getString("apiKey", "")
            )
        }

        root.addView(apiKeyInput)

        root.addView(makeButton("1. Allow display over other apps") {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                toast("Please enable display over other apps in Android settings.")
            }
        })

        root.addView(makeButton("2. Allow microphone, calendar and notifications") {
            requestNemoPermissions()
        })

        root.addView(makeButton("3. Start Nemo") {
            startNemo()
        })

        root.addView(makeButton("Stop Nemo") {
            val intent = Intent(this, OverlayService::class.java)
                .setAction("STOP")

            startService(intent)
            toast("Nemo stopped.")
        })
    }

    private fun makeButton(
        title: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = title
            setOnClickListener { action() }
        }
    }

    private fun requestNemoPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CALENDAR
        )

        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        val missing = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            toast("Microphone, calendar and notification permissions are ready.")
            return
        }

        requestPermissions(
            missing.toTypedArray(),
            PERMISSION_REQUEST
        )
    }

    private fun startNemo() {

        Cfg.p(this)
            .edit()
            .putString(
                "apiKey",
                apiKeyInput.text.toString().trim()
            )
            .apply()

        if (!Settings.canDrawOverlays(this)) {
            toast("Please allow display over other apps first.")
            return
        }

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            toast("Please allow microphone permission first.")
            requestNemoPermissions()
            return
        }

        try {
            val serviceIntent = Intent(
                this,
                OverlayService::class.java
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            toast("Nemo started successfully.")
            moveTaskToBack(true)

        } catch (e: Exception) {
            toast("Could not start Nemo: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == PERMISSION_REQUEST) {

            val microphoneGranted =
                checkSelfPermission(
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

            val calendarGranted =
                checkSelfPermission(
                    Manifest.permission.READ_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED

            val notificationGranted =
                Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

            if (microphoneGranted && calendarGranted && notificationGranted) {
                toast("All Nemo permissions granted.")
            } else {
                val missing = mutableListOf<String>()

                if (!microphoneGranted) missing.add("microphone")
                if (!calendarGranted) missing.add("calendar")
                if (!notificationGranted) missing.add("notifications")

                toast("Not granted: ${missing.joinToString()}. Calendar and notification features may be limited.")
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
