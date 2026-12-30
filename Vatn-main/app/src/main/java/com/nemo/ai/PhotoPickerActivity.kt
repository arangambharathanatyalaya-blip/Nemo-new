
package com.nemo.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

class PhotoPickerActivity : Activity() {

    companion object {
        private const val REQUEST_CAMERA = 4101
        private const val REQUEST_GALLERY = 4102
    }

    private var cameraUri: Uri? = null
    private var selectedUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSourceChooser()
    }

    private fun showSourceChooser() {
        AlertDialog.Builder(this)
            .setTitle("Add a photo to Nemo")
            .setItems(arrayOf("📸 Take a photo", "🖼️ Choose from Gallery")) { _, which ->
                if (which == 0) {
                    openCamera()
                } else {
                    openGallery()
                }
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun openCamera() {
        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "Nemo_${System.currentTimeMillis()}.jpg"
                )
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/Nemo"
                    )
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: throw Exception("Unable to create image")

            cameraUri = uri

            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivityForResult(intent, REQUEST_CAMERA)

        } catch (e: Exception) {
            cameraUri?.let {
                try {
                    contentResolver.delete(it, null, null)
                } catch (_: Exception) {}
            }
            cameraUri = null

            Toast.makeText(
                this,
                "Couldn't open the camera.",
                Toast.LENGTH_LONG
            ).show()

            showSourceChooser()
        }
    }

    private fun openGallery() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }

            startActivityForResult(intent, REQUEST_GALLERY)

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Couldn't open Gallery.",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }

    @Deprecated("Uses Activity result callback")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            REQUEST_CAMERA -> {
                if (resultCode == RESULT_OK) {
                    val uri = cameraUri
                    if (uri != null) {
                        selectedUri = uri
                        showPreview()
                    } else {
                        finish()
                    }
                } else {
                    cameraUri?.let {
                        try {
                            contentResolver.delete(it, null, null)
                        } catch (_: Exception) {}
                    }
                    cameraUri = null
                    showSourceChooser()
                }
            }

            REQUEST_GALLERY -> {
                if (resultCode == RESULT_OK) {
                    val uri = data?.data
                    if (uri != null) {
                        try {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: Exception) {}

                        selectedUri = uri
                        showPreview()
                    } else {
                        finish()
                    }
                } else {
                    finish()
                }
            }
        }
    }

    private fun showPreview() {
        val uri = selectedUri ?: run {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 20)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(15, 15, 20))
        }

        val heading = android.widget.TextView(this).apply {
            text = "Photo preview"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(30, 30, 38))
            setImageURI(uri)
            adjustViewBounds = true
        }

        val previewParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply {
            topMargin = 20
            bottomMargin = 20
        }

        val send = makeButton("Send to Nemo")
        val retake = makeButton("Retake / Choose another")
        val remove = makeButton("Remove photo")

        send.setOnClickListener {
            sendPhoto(uri)
        }

        retake.setOnClickListener {
            if (cameraUri != null && cameraUri == uri) {
                try {
                    contentResolver.delete(uri, null, null)
                } catch (_: Exception) {}
            }

            cameraUri = null
            selectedUri = null
            showSourceChooser()
        }

        remove.setOnClickListener {
            if (cameraUri != null && cameraUri == uri) {
                try {
                    contentResolver.delete(uri, null, null)
                } catch (_: Exception) {}
            }
            finish()
        }

        root.addView(heading)
        root.addView(preview, previewParams)
        root.addView(send)
        root.addView(retake)
        root.addView(remove)

        setContentView(root)
    }

    private fun makeButton(label: String): Button {
        return Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
        }
    }

    private fun sendPhoto(uri: Uri) {
        try {
            val serviceIntent = Intent(
                this,
                OverlayService::class.java
            ).apply {
                action = "PHOTO"
                putExtra("uri", uri.toString())
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            finish()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Couldn't send the photo to Nemo.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
