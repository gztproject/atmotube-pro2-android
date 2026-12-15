package com.gztproject.atmotube.ble

import android.content.Context
import com.gztproject.atmotube.core.HistoryParser
import com.gztproject.atmotube.core.parseHistoryFileList
import com.gztproject.atmotube.data.SampleStore
import com.gztproject.atmotube.data.toRow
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
    data class Done(val files: Int, val records: Int, val rejected: Int) : HistoryResult
    data object NothingNew : HistoryResult
    data class Failed(val message: String) : HistoryResult
}

/**
 * Downloads the device's history files into [SampleStore].
 *
 * Each `/h_new/` file is acknowledged with `history sync` only after its records are stored,
 * so the device never drops data the phone has not kept. `/h_active/` is still being written
 * and is read but not acknowledged. Records with a bad CRC are left out.
 */
class HistorySync(
    private val context: Context,
    private val ble: AtmotubeBleManager,
    private val store: SampleStore,
) {
    suspend fun sync(onProgress: (HistoryProgress) -> Unit = {}): HistoryResult {
        val transport = ble.transport() ?: return HistoryResult.Failed("Not connected")
        val listing = ble.execShell("history", arrayOf("get"), quiet = true)
        if (!listing.ok) return HistoryResult.Failed("Could not list history: ${listing.output}")
        val files = parseHistoryFileList(listing.output)
        if (files.isEmpty()) return HistoryResult.NothingNew

        ble.setFastLink(true)
        var stored = 0
        var rejected = 0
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
                    rejected += records.size - good.size
                    store.insert(good.map { it.toRow() })
                    stored += good.size
                    done++
                    if (name.contains("h_new")) {
                        val ack = ble.execShell("history", arrayOf("sync", name), quiet = true)
                        if (!ack.ok) ble.addLog("Could not confirm $name: ${ack.output}", LogLine.Kind.ERROR)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    lastError = e.message ?: e.javaClass.simpleName
                    ble.addLog("History $name failed: $lastError", LogLine.Kind.ERROR)
                } finally {
                    local.delete()
                }
            }
        } finally {
            ble.setFastLink(false)
        }
        if (done == 0 && lastError != null) return HistoryResult.Failed(lastError)
        ble.addLog("History: $stored records from $done files" + if (rejected > 0) ", $rejected rejected" else "")
        return HistoryResult.Done(done, stored, rejected)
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
                if (cont.isActive) cont.resumeWithException(java.io.IOException("Download canceled"))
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
    }
}
