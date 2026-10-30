package com.interbus.ondaplayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject

/**
 * Configurações 2.0 › Widgets: theme, adaptive colors and transparency for every Onda widget, plus the
 * "A seguir" rows of the advanced widget and the playlists/folders shelf. The background is a white rounded
 * shape tinted with setColorFilter/setImageAlpha, which every launcher since Android 8 can apply.
 */
internal object OndaWidgetStyle {
    @JvmStatic fun light(context: Context, appLight: Boolean): Boolean = when (OndaSettings.choice(context, OndaSettings.WIDGET_THEME)) {
        "claro" -> true; "escuro" -> false; else -> appLight
    }

    @JvmStatic fun background(context: Context, views: RemoteViews, light: Boolean, amoled: Boolean, cover: Bitmap?) {
        val adaptive = OndaSettings.flag(context, OndaSettings.WIDGET_ADAPTIVE) && cover != null
        val color = if (adaptive) adaptiveColor(cover!!, light) else if (light) 0xF6F6F6 else if (amoled) 0x000000 else 0x1B1B1B
        val transparency = OndaSettings.number(context, OndaSettings.WIDGET_ALPHA)
        views.setInt(R.id.widget_bg, "setColorFilter", Color.BLACK or color)
        views.setInt(R.id.widget_bg, "setImageAlpha", alpha(transparency))
    }
    /** 0–80% transparency over the original 94% opaque background. */
    fun alpha(transparency: Int): Int = Math.round(240 * (1f - transparency.coerceIn(0, 80) / 100f))

    /** Average of the cover, darkened under light text or lightened under dark text. */
    fun adaptiveColor(cover: Bitmap, light: Boolean): Int {
        val small = Bitmap.createScaledBitmap(cover, 8, 8, true)
        var r = 0L; var g = 0L; var b = 0L
        for (x in 0 until 8) for (y in 0 until 8) { val p = small.getPixel(x, y); r += Color.red(p); g += Color.green(p); b += Color.blue(p) }
        if (small !== cover) small.recycle()
        return mix((r / 64).toInt(), (g / 64).toInt(), (b / 64).toInt(), light)
    }
    fun mix(r: Int, g: Int, b: Int, light: Boolean): Int {
        val lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
        return if (light) {
            fun up(c: Int) = (c + (255 - c) * .78).toInt().coerceIn(0, 255)
            Color.rgb(up(r), up(g), up(b)) and 0xFFFFFF
        } else {
            val k = if (lum > .18) .18 / lum else 1.0
            fun down(c: Int) = (c * k * .9).toInt().coerceIn(0, 255)
            Color.rgb(down(r), down(g), down(b)) and 0xFFFFFF
        }
    }

    /** Next three titles after the current track (queue order). */
    fun upNextTitles(track: JSONObject?, queue: JSONArray): List<String> {
        val items = (0 until queue.length()).mapNotNull { queue.optJSONObject(it) }
        val index = items.indexOfFirst { it.optString("id") == track?.optString("id") }
        return items.drop(index + 1).take(3).map { t -> TrackInfo.from(t).let { it.titleOr("Música") + it.artistOr("").let { a -> if (a.isBlank()) "" else " · $a" } } }
    }
    @JvmStatic fun upNext(views: RemoteViews, track: JSONObject?, queue: JSONArray, light: Boolean) {
        val titles = upNextTitles(track, queue)
        val ids = intArrayOf(R.id.widget_next1, R.id.widget_next2, R.id.widget_next3)
        views.setTextViewText(R.id.widget_upnext_label, if (titles.isEmpty()) "FIM DA FILA" else "A SEGUIR")
        views.setTextColor(R.id.widget_upnext_label, if (light) 0xff666666.toInt() else 0xffa3a3a3.toInt())
        ids.forEachIndexed { i, id ->
            views.setTextViewText(id, titles.getOrElse(i) { "" })
            views.setViewVisibility(id, if (i < titles.size) View.VISIBLE else View.GONE)
            views.setTextColor(id, if (light) 0xff111111.toInt() else 0xfff2f2f2.toInt())
        }
    }

    // ── Playlists and favorite folders (published by the app; tapping opens the app on that item) ──
    const val EXTRA_SHELF = "onda_widget_shelf"
    private fun shelfPrefs(context: Context) = context.getSharedPreferences("onda_widget_shelf", Context.MODE_PRIVATE)
    /** [{kind:"playlist"|"folder", id, name}], at most 4 kept. */
    fun saveShelf(context: Context, raw: String) {
        val items = runCatching { JSONArray(raw) }.getOrNull() ?: return
        val clean = JSONArray()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val kind = item.optString("kind"); val id = item.optString("id"); val name = item.optString("name").take(60)
            if ((kind == "playlist" || kind == "folder") && id.isNotBlank() && id.length < 512 && clean.length() < 4) clean.put(JSONObject().put("kind", kind).put("id", id).put("name", name))
        }
        val text = clean.toString()
        if (text == shelfPrefs(context).getString("items", "")) return
        shelfPrefs(context).edit().putString("items", text).apply()
        val manager = AppWidgetManager.getInstance(context)
        for (id in manager.getAppWidgetIds(android.content.ComponentName(context, OndaShelfWidgetProvider::class.java))) updateShelf(context, manager, id)
    }
    fun shelf(context: Context): List<JSONObject> = runCatching { JSONArray(shelfPrefs(context).getString("items", "[]")).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } }.getOrDefault(emptyList())

    @JvmStatic fun updateShelf(context: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_onda_shelf)
        val state = NativeSessionStore.read(context)
        val light = light(context, state.light)
        background(context, views, light, state.amoled, null)
        val ink = if (light) 0xff111111.toInt() else 0xfff2f2f2.toInt()
        views.setTextColor(R.id.widget_shelf_title, if (light) 0xff666666.toInt() else 0xffa3a3a3.toInt())
        val items = shelf(context)
        val tiles = intArrayOf(R.id.widget_shelf_1, R.id.widget_shelf_2, R.id.widget_shelf_3, R.id.widget_shelf_4)
        tiles.forEachIndexed { i, tile ->
            val item = items.getOrNull(i)
            views.setTextColor(tile, ink)
            if (item == null) {
                views.setTextViewText(tile, if (i == 0 && items.isEmpty()) "Abra o Onda para mostrar suas playlists" else "")
                views.setOnClickPendingIntent(tile, OndaWidgets.openApp(context))
            } else {
                views.setTextViewText(tile, item.optString("name"))
                views.setContentDescription(tile, (if (item.optString("kind") == "playlist") "Abrir a playlist " else "Abrir a pasta ") + item.optString("name"))
                val intent = Intent(context, MainActivity::class.java).setAction(OndaWidgets.ACTION_PREFIX + "SHELF").setData(Uri.parse("onda://shelf/$id/$i"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_SHELF, item.toString())
                views.setOnClickPendingIntent(tile, PendingIntent.getActivity(context, 800 + i, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
        }
        views.setOnClickPendingIntent(R.id.widget_root, OndaWidgets.openApp(context))
        runCatching { manager.updateAppWidget(id, views) }
    }
}

class OndaSmallWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { for (id in ids) OndaWidgets.update(context, manager, id, "small") }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = OndaWidgets.update(context, manager, id, "small")
}
class OndaQueueWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { for (id in ids) OndaWidgets.update(context, manager, id, "queue") }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = OndaWidgets.update(context, manager, id, "queue")
}
class OndaShelfWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { for (id in ids) OndaWidgetStyle.updateShelf(context, manager, id) }
}
