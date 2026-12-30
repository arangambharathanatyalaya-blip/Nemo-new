package com.nemo.ai

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class PhotoPickerActivity : Activity() {

    companion object {
        private const val REQUEST_CAMERA = 4101
        private const val REQUEST_GALLERY = 4102
    }

    private var selectedUri: Uri? = null
    private var cameraUri: Uri? = null

    private lateinit var root: LinearLayout
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var actionArea: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        selectedUri = savedInstanceState?.getString("selected_uri")?.let {
            Uri.parse(it)
        }

        cameraUri = savedInstanceState?.getString("camera_uri")?.let {
            Uri.parse(it)
        }

        buildScreen()

        if (selectedUri != null) {
            showPreview(selectedUri!!)
        } else if (savedInstanceState == null) {
            when (intent.getStringExtra("source")?.lowercase()) {
                "camera" -> openCamera()
                "gallery" -> openGallery()
                else -> showChooser()
            }
        } else {
            showChooser()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selected_uri", selectedUri?.toString())
        outState.putString("camera_uri", cameraUri?.toString())
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            setBackgroundColor(Color.rgb(12, 13, 18))
        }

        val heading = TextView(this).apply {
            text = "Nemo Photos"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
        }

        status = TextView(this).apply {
            text = "Choose a photo for Nemo"
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(18))
        }

        preview = ImageView(this).apply {
            visibility = View.GONE
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            setBackgroundColor(Color.rgb(25, 27, 35))
        }

        actionArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }

        root.addView(
            heading,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            status,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            actionArea,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }

        setContentView(scroll)
    }

    private fun makeButton(
        label: String,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(55, 91, 190))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
    }

    private fun showChooser() {
        selectedUri = null
        preview.visibility = View.GONE
        status.text = "Choose how you want to add a photo"

        actionArea.removeAllViews()

        actionArea.addView(
            makeButton("📸  Take a photo") {
                openCamera()
            }
        )

        actionArea.addView(
            makeButton("🖼️  Choose from gallery") {
                openGallery()
            }
        )

        actionArea.addView(
            makeButton("Cancel") {
                finish()
            }
        )
    }

    private fun openCamera() {
        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "Nemo_${System.currentTimeMillis()}.jpg"
                )
                put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/jpeg"
                )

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
            )

            if (uri == null) {
                toast("Couldn't prepare the camera.")
                showChooser()
                return
            }

            cameraUri = uri

            val cameraIntent = Intent(
                MediaStore.ACTION_IMAGE_CAPTURE
            ).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)

                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                clipData = android.content.ClipData.newUri(
                    contentResolver,
                    "Nemo camera photo",
                    uri
                )
            }

            if (cameraIntent.resolveActivity(packageManager) == null) {
                deleteCameraPhoto()
                toast("No camera app is available.")
                showChooser()
                return
            }

            startActivityForResult(
                cameraIntent,
                REQUEST_CAMERA
            )

        } catch (e: Exception) {
            deleteCameraPhoto()
            toast("Couldn't open the camera.")
            showChooser()
        }
    }

    private fun openGallery() {
        try {
            val galleryIntent = Intent(
                Intent.ACTION_OPEN_DOCUMENT
            ).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }

            startActivityForResult(
                galleryIntent,
                REQUEST_GALLERY
            )

        } catch (e: Exception) {
            toast("Couldn't open the gallery.")
            showChooser()
        }
    }

    @Deprecated("Uses the Activity result callback")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {

            REQUEST_CAMERA -> {
                if (resultCode == RESULT_OK && cameraUri != null) {
                    selectedUri = cameraUri
                    showPreview(cameraUri!!)
                } else {
                    deleteCameraPhoto()
                    showChooser()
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
                        } catch (_: Exception) {
                            // Temporary read permission may still be available.
                        }

                        selectedUri = uri
                        showPreview(uri)
                    } else {
                        showChooser()
                    }
                } else {
                    showChooser()
                }
            }
        }
    }

    private fun showPreview(uri: Uri) {
        try {
            preview.setImageURI(null)
            preview.setImageURI(uri)
            preview.visibility = View.VISIBLE

            status.text = "Preview your photo before sending it to Nemo"

            actionArea.removeAllViews()

            actionArea.addView(
                makeButton("➤  Send to Nemo") {
                    sendPhoto()
                }
            )

            actionArea.addView(
                makeButton("📸  Retake photo") {
                    selectedUri = null
                    openCamera()
                }
            )

            actionArea.addView(
                makeButton("🖼️  Choose another photo") {
                    selectedUri = null
                    openGallery()
                }
            )

            actionArea.addView(
                makeButton("✕  Remove photo") {
                    removePhoto()
                }
            )

        } catch (e: Exception) {
            toast("Couldn't display this photo.")
            showChooser()
        }
    }

    private fun sendPhoto() {
        val uri = selectedUri

        if (uri == null) {
            toast("Choose a photo first.")
            return
        }

        try {
            val serviceIntent = Intent(
                this,
                OverlayService::class.java
            ).apply {
                action = "PHOTO"
                putExtra("uri", uri.toString())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            toast("Sending photo to Nemo…")
            finish()

        } catch (e: Exception) {
            toast("Couldn't send the photo. Please try again.")
        }
    }

    private fun removePhoto() {
        selectedUri = null
        preview.setImageDrawable(null)
        preview.visibility = View.GONE
        deleteCameraPhoto()
        showChooser()
    }

    private fun deleteCameraPhoto() {
        try {
            cameraUri?.let {
                contentResolver.delete(it, null, null)
            }
        } catch (_: Exception) {
        }

        cameraUri = null
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}
