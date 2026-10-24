package com.interbus.ondaplayer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast

/** Java/WebView boundary. A true return acknowledges scheduling, not Activity completion. */
internal object DeviceInfoNavigator {
    @JvmStatic
    fun open(activity: Activity, theme: String?, trackCount: Int, snapshot: String?): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val intent = Intent(activity, OndaDeviceInfoActivity::class.java)
            .putExtra("theme", OndaTheme.clean(theme))
            .putExtra("track_count", trackCount.coerceAtLeast(0))
            .putExtra("device_info", snapshot ?: "{}")
        activity.runOnUiThread {
            if (!activity.isFinishing && !activity.isDestroyed) {
                try { activity.startActivity(intent) }
                catch (_: ActivityNotFoundException) { showFailure(activity) }
                catch (_: SecurityException) { showFailure(activity) }
            }
        }
        return true
    }

    private fun showFailure(activity: Activity) {
        Toast.makeText(activity, R.string.device_info_open_failed, Toast.LENGTH_SHORT).show()
    }
}
