package com.jonatas.lume_mini

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Descobre por que o app fechou: o que o próprio Android registrou e a última falha do lado Kotlin/Java. */
object BlackBox {
    private var installed = false

    private fun crashFile(context: Context) = File(context.filesDir, "ultima_falha.txt")

    fun install(context: Context) {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { crashFile(context).writeText("${stamp(System.currentTimeMillis())} em ${thread.name}\n${error.stackTraceToString().take(4000)}") }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun stamp(time: Long) = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(Date(time))

    fun report(context: Context): String = buildString {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        appendLine("Lume Player $version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        appendLine("Memória livre: ${memory.availMem shr 20} de ${memory.totalMem shr 20} MB${if (memory.lowMemory) " (no limite)" else ""}")
        appendLine()
        appendLine("FECHAMENTOS")
        if (Build.VERSION.SDK_INT >= 30) {
            val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
            if (exits.isEmpty()) appendLine("Nenhum registrado pelo Android.")
            exits.forEach { exit ->
                appendLine("${stamp(exit.timestamp)}: ${reason(exit)}, ${exit.pss shr 10} MB")
                exit.description?.let { appendLine("  ${it.take(300)}") }
                if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                    runCatching {
                        exit.traceInputStream?.bufferedReader()?.useLines { lines ->
                            lines.dropWhile { !it.startsWith("\"main\"") }.take(25).forEach { appendLine("  $it") }
                        }
                    }
                }
            }
        } else {
            appendLine("O Android deste aparelho não guarda esse registro.")
        }
        val crash = crashFile(context)
        if (crash.exists()) {
            appendLine()
            appendLine("ÚLTIMA FALHA")
            appendLine(crash.readText())
        }
    }

    private fun reason(exit: ApplicationExitInfo): String = when (exit.reason) {
        ApplicationExitInfo.REASON_CRASH -> "falha no código Kotlin/Java"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "falha nativa (motor do Flutter ou vídeo), sinal ${exit.status}"
        ApplicationExitInfo.REASON_ANR -> "app travou e não respondeu"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android fechou por falta de memória"
        ApplicationExitInfo.REASON_SIGNALED -> "encerrado pelo sistema, sinal ${exit.status}"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android fechou por uso excessivo"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "fechado por você ou por atualização"
        ApplicationExitInfo.REASON_USER_STOPPED -> "usuário do aparelho encerrado"
        ApplicationExitInfo.REASON_EXIT_SELF -> "o app se encerrou"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permissão mudou"
        else -> "outro motivo (${exit.reason})"
    }
}
