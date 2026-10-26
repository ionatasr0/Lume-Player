package com.interbus.ondaplayer

import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.InterruptedIOException

/** Local, bounded diagnostics. Never accepts a URI, filename, exception message or track ID. */
internal class LibraryDiagnosticsRecorder(
    private val now: () -> Long,
    private val warn: (String) -> Unit
) {
    private data class Key(val operation: LibraryDiagnostics.Operation, val outcome: LibraryDiagnostics.Outcome)
    private data class Sample(val key: Key, val duration: Long)
    private val totals = linkedMapOf<Key, Long>()
    private val recent = ArrayDeque<Sample>()
    private val lastWarning = mutableMapOf<Key, Long>()

    @Synchronized fun record(operation: LibraryDiagnostics.Operation, outcome: LibraryDiagnostics.Outcome, duration: Long) {
        val key = Key(operation, outcome)
        totals[key] = (totals[key] ?: 0L) + 1
        val sample = Sample(key, duration.coerceIn(0, 86_400_000))
        recent.addLast(sample)
        if (recent.size > 48) recent.removeFirst()
        val slow = outcome == LibraryDiagnostics.Outcome.OK && sample.duration >= 500
        if (!outcome.failure && !slow) return
        val at = now()
        val previous = lastWarning[key]
        if (previous != null && at - previous < 10_000) return
        lastWarning[key] = at
        warn("operation=${operation.name} outcome=${outcome.name} durationMs=${sample.duration} slow=$slow")
    }

    @Synchronized fun snapshot(): JSONObject {
        val counts = JSONArray()
        for ((key, count) in totals) counts.put(JSONObject().put("operation", key.operation.name).put("outcome", key.outcome.name).put("count", count))
        val events = JSONArray()
        for (sample in recent) events.put(JSONObject().put("operation", sample.key.operation.name).put("outcome", sample.key.outcome.name).put("durationMs", sample.duration))
        return JSONObject().put("scope", "local-process").put("capacity", 48).put("counts", counts).put("recent", events)
    }
}

internal object LibraryDiagnostics {
    enum class Operation { WORKER, SYNC, MEDIASTORE, SAF_QUERY, METADATA, ART_SYSTEM, ART_EMBEDDED, ART_WRITE, EXPLORER_IMPORT }
    enum class Outcome(val failure: Boolean = false) {
        OK, SKIPPED, CANCELLED, NO_ART, NOT_AVAILABLE,
        PERMISSION(true), IO_ERROR(true), INVALID_IMAGE(true), RESOURCE_LIMIT(true), FAILURE(true)
    }
    private val recorder = LibraryDiagnosticsRecorder({ SystemClock.elapsedRealtime() }) { Log.w("OndaLibrary", it) }
    @JvmStatic fun start(): Long = SystemClock.elapsedRealtime()
    @JvmStatic fun finish(operation: Operation, started: Long, outcome: Outcome) = recorder.record(operation, outcome, (start() - started).coerceAtLeast(0))
    @JvmStatic fun failure(error: Throwable): Outcome = when (error) {
        is SecurityException -> Outcome.PERMISSION
        is InterruptedIOException, is InterruptedException, is android.os.OperationCanceledException, is java.util.concurrent.CancellationException -> Outcome.CANCELLED
        is OutOfMemoryError -> Outcome.RESOURCE_LIMIT
        is java.io.IOException -> Outcome.IO_ERROR
        else -> Outcome.FAILURE
    }
    /** A missing system thumbnail is normal; the embedded reader still gets its existing fallback. */
    @JvmStatic fun thumbnailFailure(error: Exception): Outcome = if (error is FileNotFoundException) Outcome.NOT_AVAILABLE else failure(error)
    @JvmStatic fun snapshot(): JSONObject = recorder.snapshot()
    @JvmStatic fun publicError(error: Exception): String = when (failure(error)) {
        Outcome.PERMISSION -> "Acesso negado pelo Android. Confira a permissão da pasta."
        Outcome.CANCELLED -> "Operação interrompida."
        Outcome.IO_ERROR -> "Não foi possível ler ou gravar o arquivo. Confira o armazenamento."
        else -> "Não foi possível concluir esta operação. Tente novamente."
    }
}
