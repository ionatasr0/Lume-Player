package com.interbus.ondaplayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews

/** RemoteViews for the launcher; transport goes directly to PlaybackService. (Migrado de Java.) */
internal object OndaWidgets {
    const val ACTION_PREFIX = "com.interbus.ondaplayer.widget."
    const val EXTRA_OPEN_PLAYER = "onda_open_player"
    private var artworkKey = ""
    private var artwork: Bitmap? = null

    @JvmStatic fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction(ACTION_PREFIX + "OPEN")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_OPEN_PLAYER, true)
        return PendingIntent.getActivity(context, 700, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private fun transport(context: Context, id: Int, request: String, available: Boolean): PendingIntent {
        if (!available) return openApp(context)
        val intent = PlaybackIntents.command(context, ACTION_PREFIX + request).setData(Uri.parse("onda://widget/$id/$request"))
        return PendingIntent.getForegroundService(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @JvmStatic fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        fun ids(provider: Class<*>) = manager.getAppWidgetIds(ComponentName(context, provider))
        // Bateria: no widget on the home screen means no session read and no artwork decode at all.
        val large = ids(OndaWidgetProvider::class.java); val compact = ids(OndaCompactWidgetProvider::class.java)
        val small = ids(OndaSmallWidgetProvider::class.java); val queue = ids(OndaQueueWidgetProvider::class.java); val shelf = ids(OndaShelfWidgetProvider::class.java)
        if (large.isEmpty() && compact.isEmpty() && small.isEmpty() && queue.isEmpty() && shelf.isEmpty()) return
        val state = NativeSessionStore.read(context)
        for (id in large) update(context, manager, id, "large", state)
        for (id in compact) update(context, manager, id, "compact", state)
        // Configurações 2.0: pequeno, avançado (próximas faixas) e playlists/pastas.
        for (id in small) update(context, manager, id, "small", state)
        for (id in queue) update(context, manager, id, "queue", state)
        for (id in shelf) OndaWidgetStyle.updateShelf(context, manager, id)
    }

    @JvmStatic fun update(context: Context, manager: AppWidgetManager, id: Int, compactProvider: Boolean) = update(context, manager, id, if (compactProvider) "compact" else "large")
    @JvmStatic fun update(context: Context, manager: AppWidgetManager, id: Int, kind: String) = update(context, manager, id, kind, NativeSessionStore.read(context))

    private fun update(context: Context, manager: AppWidgetManager, id: Int, kind: String, state: NativeSessionStore.State) {
        val active = state.playing || state.buffering
        val available = NativeSessionStore.available(context, state.track) || active
        val options: Bundle = manager.getAppWidgetOptions(id)
        val small = kind == "small"; val queue = kind == "queue"
        val compact = !small && !queue && WidgetPlaybackPolicy.compact(kind == "compact", options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0))
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
        val views = RemoteViews(context.packageName, when { small -> R.layout.widget_onda_small; queue -> R.layout.widget_onda_queue; compact -> R.layout.widget_onda_compact; else -> R.layout.widget_onda_large })
        val light = OndaWidgetStyle.light(context, state.light)
        val info = state.track?.let { TrackInfo.from(it) }
        val title = info?.titleOr("Sua música") ?: "Seu próximo play"
        var artist = info?.artistOr("") ?: "Toque para escolher suas músicas"
        var status = if (state.buffering) "PREPARANDO" else if (state.playing) "TOCANDO AGORA" else "PAUSADO"
        if (state.error.isNotEmpty()) { status = "ABRA O ONDA"; artist = state.error }
        if (!available) { status = "ONDA PLAYER"; artist = if (state.track?.optBoolean("video") == true) "Abra o ONDA para assistir" else "Abra o ONDA e escolha uma música" }
        views.setTextViewText(R.id.widget_title, title); views.setTextViewText(R.id.widget_artist, artist); views.setTextViewText(R.id.widget_status, status)
        // 0.200.22: identidade neutra (cinza); o verde fica na marca.
        views.setTextColor(R.id.widget_title, if (light) 0xff111111.toInt() else 0xfff2f2f2.toInt()); views.setTextColor(R.id.widget_artist, if (light) 0xff666666.toInt() else 0xffa3a3a3.toInt())
        views.setTextColor(R.id.widget_status, if (light) 0xff436525.toInt() else 0xffd0e89d.toInt()) // a marca continua verde
        views.setImageViewResource(R.id.widget_previous, if (light) R.drawable.widget_previous_light else R.drawable.widget_previous_dark)
        views.setImageViewResource(R.id.widget_next, if (light) R.drawable.widget_next_light else R.drawable.widget_next_dark)
        views.setImageViewResource(R.id.widget_play, if (active) R.drawable.widget_pause else R.drawable.widget_play)
        views.setContentDescription(R.id.widget_play, if (available) (if (active) "Pausar música" else "Reproduzir música") else "Abrir o Onda Player")
        views.setContentDescription(R.id.widget_cover, "Abrir o player completo")
        views.setProgressBar(R.id.widget_progress, 1000, WidgetPlaybackPolicy.progress(state.position, state.duration), false)
        views.setViewVisibility(R.id.widget_cover, if (compact && width < 285) View.GONE else View.VISIBLE)
        val cover = cover(context, state.track?.optString("id").orEmpty())
        OndaWidgetStyle.background(context, views, light, state.amoled, cover)
        if (queue) OndaWidgetStyle.upNext(views, state.track, state.queue, light)
        if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover) else views.setImageViewResource(R.id.widget_cover, R.drawable.ic_launcher)
        val open = openApp(context)
        for (target in intArrayOf(R.id.widget_root, R.id.widget_cover, R.id.widget_information)) views.setOnClickPendingIntent(target, open)
        views.setOnClickPendingIntent(R.id.widget_previous, transport(context, id, "previous", available))
        views.setOnClickPendingIntent(R.id.widget_play, transport(context, id, "toggle", available))
        views.setOnClickPendingIntent(R.id.widget_next, transport(context, id, "next", available))
        try { manager.updateAppWidget(id, views) } catch (_: IllegalArgumentException) {}
    }

    @Synchronized private fun cover(context: Context, id: String): Bitmap? {
        val file = if (MainActivity.validId(id)) MainActivity.artFile(context, id) else null
        val key = id + ":" + (file?.lastModified() ?: 0)
        if (key == artworkKey && artwork != null) return artwork
        artworkKey = key; artwork = null
        // Songs linked to the device (MediaStore, folders) and Pastas › No aparelho have no copied art file: their
        // cover comes from the file itself, the same way the app reads it.
        if (file == null || !file.isFile) { artwork = linkedCover(context, id); return artwork }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        options.inSampleSize = 1
        while (options.outWidth / options.inSampleSize > 160 || options.outHeight / options.inSampleSize > 160) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        artwork = BitmapFactory.decodeFile(file.absolutePath, options); return artwork
    }
    private fun linkedCover(context: Context, id: String): Bitmap? {
        if (!MainActivity.validId(id)) return null
        return try {
            val record = NativeMusicFiles.record(context, id)
            val source = ExternalOpen.uri(id) ?: record?.let { NativeMusicFiles.checkedUri(context, it) } ?: return null
            val revision = if (record == null) "" else record.optLong("fileSize").toString() + "|" + record.optLong("lastModified")
            val bytes = AudioArt.thumb(context, source, 160, revision) ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: RuntimeException) { null }
    }
}

open class OndaWidgetProvider : AppWidgetProvider() {
    protected open fun compact(): Boolean = false
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { for (id in ids) OndaWidgets.update(context, manager, id, compact()) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = OndaWidgets.update(context, manager, id, compact())
    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) = onUpdate(context, AppWidgetManager.getInstance(context), newIds)
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (Intent.ACTION_MY_PACKAGE_REPLACED == intent.action) OndaWidgets.updateAll(context)
    }
}

class OndaCompactWidgetProvider : OndaWidgetProvider() { override fun compact(): Boolean = true }
