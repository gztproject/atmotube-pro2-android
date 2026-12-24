package com.gztproject.airlibre.ble

import android.content.Context
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.HistoryParser
import com.gztproject.airlibre.core.keptHistoryFileName
import com.gztproject.airlibre.core.parseHistoryFileList
import com.gztproject.airlibre.data.SampleStore
import com.gztproject.airlibre.data.toRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import no.nordicsemi.android.mcumgr.McuMgrTransport
import no.nordicsemi.android.mcumgr.exception.McuMgrException
import no.nordicsemi.android.mcumgr.managers.FsManager
import no.nordicsemi.android.mcumgr.transfer.StreamDownloadCallback
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HistoryProgress(val file: Int, val files: Int, val bytes: Int, val totalBytes: Int)

sealed interface HistoryResult {
    /** [kept] counts files saved raw on the phone because some of their records were rejected. */
    data class Done(val files: Int, val records: Int, val rejected: Int, val kept: Int = 0) : HistoryResult
    data object NothingNew : HistoryResult
    data class Failed(val message: String) : HistoryResult
}

/**
 * Downloads the device's history files into [SampleStore].
 *
 * Each `/h_new/` file is acknowledged with `history sync` only after its records are stored,
 * so the device never drops data the phone has not kept. `/h_active/` is still being written
 * and is read but not acknowledged. Records with a bad CRC or a timestamp from before the clock
 * was set are left out of the store. A file with such records is still acknowledged, since
 * downloading it again gives the same bytes and the device memory would fill up, but only after
 * the raw file is saved under `files/history_kept/`, so nothing is lost and it can be parsed
 * again later. If saving fails, the file is not acknowledged.
 */
class HistorySync(
    private val context: Context,
    private val ble: AtmotubeBleManager,
    private val store: SampleStore,
) {
    suspend fun sync(onProgress: (HistoryProgress) -> Unit = {}): HistoryResult {
        val transport = ble.transport() ?: return HistoryResult.Failed(context.getString(R.string.ble_not_connected))
        val listing = ble.execShell("history", arrayOf("get"), quiet = true)
        if (!listing.ok) return HistoryResult.Failed(context.getString(R.string.history_error_list, listing.output))
        val files = parseHistoryFileList(listing.output)
        if (files.isEmpty()) return HistoryResult.NothingNew

        ble.setFastLink(true)
        var stored = 0
        var rejected = 0
        var kept = 0
        var done = 0
        var lastError: String? = null
        try {
            files.forEachIndexed { index, name ->
                val local = File(context.cacheDir, "history_${System.nanoTime()}.bin")
                try {
                    download(transport, name, local) { current, total ->
                        onProgress(HistoryProgress(index + 1, files.size, current, total))
                    }
                    val records = withContext(Dispatchers.IO) {
                        local.inputStream().buffered().use { HistoryParser.parseStream(it, isNewPmFormat = true) }
                    }
                    val good = records.filter { it.crcValid && it.timestamp > MIN_PLAUSIBLE_EPOCH_S }
                    val fileRejected = records.size - good.size
                    rejected += fileRejected
                    store.insert(good.map { it.toRow() })
                    stored += good.size
                    done++
                    if (name.contains("h_new")) {
                        val safeToConfirm = if (fileRejected == 0) {
                            true
                        } else {
                            val saved = keepRaw(local, name)
                            if (saved) {
                                kept++
                                ble.addLog(context.getString(R.string.history_log_rejected_kept, name, fileRejected, records.size))
                            } else {
                                ble.addLog(context.getString(R.string.history_log_rejected_lost, name, fileRejected), LogLine.Kind.ERROR)
                            }
                            saved
                        }
                        if (safeToConfirm) {
                            val ack = ble.execShell("history", arrayOf("sync", name), quiet = true)
                            if (!ack.ok) ble.addLog(context.getString(R.string.history_log_confirm_failed, name, ack.output), LogLine.Kind.ERROR)
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    lastError = e.message ?: e.javaClass.simpleName
                    ble.addLog(context.getString(R.string.history_log_failed, name, lastError), LogLine.Kind.ERROR)
                } finally {
                    local.delete()
                }
            }
        } finally {
            ble.setFastLink(false)
        }
        if (done == 0 && lastError != null) return HistoryResult.Failed(lastError)
        ble.addLog(
            if (rejected > 0) {
                context.getString(R.string.history_log_done_rejected, stored, done, rejected)
            } else {
                context.getString(R.string.history_log_done, stored, done)
            },
        )
        return HistoryResult.Done(done, stored, rejected, kept)
    }

    /** Copies a downloaded file to app storage, dropping the oldest kept files past the cap. */
    private suspend fun keepRaw(file: File, remote: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, KEPT_DIR).apply { mkdirs() }
            val target = File(dir, keptHistoryFileName(remote, System.currentTimeMillis()))
            file.copyTo(target, overwrite = true)
            check(target.length() == file.length()) { "short copy" }
            val all = dir.listFiles()?.sortedBy { it.name }.orEmpty()
            var total = all.sumOf { it.length() }
            for (old in all) {
                if (total <= KEPT_MAX_BYTES || old == target) break
                total -= old.length()
                old.delete()
            }
            true
        }.getOrElse { false }
    }

    private suspend fun download(
        transport: McuMgrTransport,
        remote: String,
        target: File,
        progress: (Int, Int) -> Unit,
    ) = suspendCancellableCoroutine { cont ->
        val output = FileOutputStream(target)
        fun closeQuietly() = runCatching { output.close() }
        val controller = FsManager(transport).fileDownload(remote, output, object : StreamDownloadCallback {
            override fun onDownloadProgressChanged(current: Int, total: Int, timestamp: Long) = progress(current, total)

            override fun onDownloadFailed(error: McuMgrException) {
                closeQuietly()
                if (cont.isActive) cont.resumeWithException(error)
            }

            override fun onDownloadCanceled() {
                closeQuietly()
                if (cont.isActive) cont.resumeWithException(java.io.IOException(context.getString(R.string.history_error_canceled)))
            }

            override fun onDownloadCompleted() {
                closeQuietly()
                if (cont.isActive) cont.resume(Unit)
            }
        })
        cont.invokeOnCancellation {
            controller.cancel()
            closeQuietly()
        }
    }

    companion object {
        /** Records stamped before 2020 come from a device whose clock was never set. */
        private const val MIN_PLAUSIBLE_EPOCH_S = 1_577_836_800L
        private const val KEPT_DIR = "history_kept"
        private const val KEPT_MAX_BYTES = 20L * 1024 * 1024
    }
}
