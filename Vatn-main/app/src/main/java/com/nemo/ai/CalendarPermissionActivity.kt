
package com.nemo.ai

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast

class CalendarPermissionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (NemoCalendar.hasPermission(this)) {
            Toast.makeText(
                this,
                "Nemo can now read your synced calendar. Return to chat and ask again.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        requestPermissions(
            arrayOf(Manifest.permission.READ_CALENDAR),
            741
        )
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

        if (requestCode == 741) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED

            Toast.makeText(
                this,
                if (granted) {
                    "Calendar access granted. Return to Nemo and ask again."
                } else {
                    "Calendar access was not granted."
                },
                Toast.LENGTH_LONG
            ).show()

            finish()
        }
    }
}
