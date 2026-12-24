package com.jonatas.lume_mini

import android.app.Application
import android.app.NotificationManager
import java.io.File

/** Nasce antes de qualquer tela, serviço ou botão de mídia: ninguém lê os dados antes de [OldNames]. */
class LumeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (OldNames.move(File(applicationInfo.dataDir, "shared_prefs"))) {
            getSystemService(NotificationManager::class.java).deleteNotificationChannel("${OldNames.OLD}_playback")
        }
    }
}

/**
 * Até a 0.14, playlists, favoritas, ajustes, letras e a fila ficavam em arquivos com o nome antigo do app.
 * Só o nome muda, uma vez; o que está dentro não é tocado. Único lugar que ainda conhece o nome antigo.
 */
object OldNames {
    const val OLD = "onda"
    private val files = listOf("user", "settings", "lyrics", "resume", "folder_sort")

    /** Verdadeiro se algum arquivo mudou de nome. */
    fun move(folder: File): Boolean = files.count { name ->
        val now = File(folder, "lume_$name.xml")
        val old = File(folder, "${OLD}_$name.xml")
        // O Android só deixa um .bak quando a última gravação foi interrompida: aí ele é o que vale.
        val kept = File(folder, "${OLD}_$name.xml.bak")
        when {
            now.exists() || File(folder, "lume_$name.xml.bak").exists() -> false
            kept.exists() -> kept.renameTo(now).also { if (it) old.delete() }
            old.exists() -> old.renameTo(now)
            else -> false
        }
    } > 0
}
