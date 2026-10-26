package com.interbus.ondaplayer

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Single coroutine consumer: SQL, provider reads and reference projection stay ordered off main. */
internal class LibraryIoWorker {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val jobs=Channel<Runnable>(Channel.UNLIMITED)
    init {
        scope.launch {
            try {
                for(job in jobs) try { job.run() }
                catch(e: CancellationException) { throw e }
                catch(e: Exception) { LibraryDiagnostics.finish(LibraryDiagnostics.Operation.WORKER, LibraryDiagnostics.start(), LibraryDiagnostics.failure(e)) }
            } finally { scope.cancel() }
        }
    }
    fun execute(job: Runnable) { jobs.trySend(job) }
    /** Drain the final database close before cancelling the scope. */
    fun shutdown() { jobs.close() }
}
