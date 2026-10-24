package com.interbus.ondaplayer

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import org.json.JSONException
import org.json.JSONObject

/** Data supplied to the existing Settings/Compose information surfaces. Same fields and output priority. */
internal object DeviceInfoSnapshot {
    @JvmStatic fun read(context: Context): String {
        val info = JSONObject()
        try {
            info.put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL)
                .put("release", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
            try {
                val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
                info.put("versionName", pkg.versionName)
                info.put("versionCode", if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong())
            } catch (_: PackageManager.NameNotFoundException) {}
            info.put("output", outputLabel(context))
        } catch (_: JSONException) {}
        return info.toString()
    }
    private fun outputLabel(context: Context): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return ""
        var bluetooth = false; var wired = false; var usb = false
        for (device in audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> bluetooth = true
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> wired = true
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> usb = true
        }
        return if (bluetooth) "Bluetooth" else if (wired) "Fone com fio" else if (usb) "USB" else "Alto-falante"
    }
}
