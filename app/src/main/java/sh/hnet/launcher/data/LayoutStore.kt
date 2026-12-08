package sh.hnet.launcher.data

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.layout.LayoutFormat
import sh.hnet.launcher.layout.UnreadableLayout

/** What reading `layout.json` gave: a layout, none yet (first start), or a file that can't be read (kept aside). */
sealed interface LayoutRead {
    data class Found(val layout: Layout) : LayoutRead
    data object Missing : LayoutRead
    /** [keptAside]: the file was renamed, so a new layout may be written; false when it couldn't be (then nothing is written). */
    data class Broken(val error: UnreadableLayout, val keptAside: Boolean) : LayoutRead
}

/**
 * `layout.json` (LOGIKA §4): read once, written whole and atomically by one writer, [SAVE_DELAY_MS] after the last
 * change or at once on [flush]. A file that can't be read is renamed to `layout.json.broken`, never overwritten.
 */
class LayoutStore(private val file: File, private val scope: CoroutineScope) {
    private val atomic = AtomicFile(file)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private var pending: Layout? = null
    private var saving: Job? = null

    suspend fun read(): LayoutRead = withContext(io) {
        val text = try {
            atomic.readFully().decodeToString()
        } catch (_: FileNotFoundException) {
            return@withContext LayoutRead.Missing
        } catch (e: IOException) {
            return@withContext LayoutRead.Broken(UnreadableLayout("can't be read: $e", e), keepAside())
        }
        try {
            LayoutRead.Found(LayoutFormat.decode(text))
        } catch (e: UnreadableLayout) {
            LayoutRead.Broken(e, keepAside())
        }
    }

    /** The unreadable file renamed with the time, never over an earlier one; whether that worked. */
    private fun keepAside(): Boolean = file.renameTo(File(file.path + ".broken-" + System.currentTimeMillis()))

    /** After a file that couldn't be kept aside: nothing is written over it. */
    var readOnly = false

    /** Stores [layout] a moment later; a newer one before then replaces it (main thread). */
    fun save(layout: Layout) {
        if (readOnly) return
        pending = layout
        saving?.cancel()
        // On the main thread, as save() and flush(): no lock around what is pending
        saving = scope.launch(Dispatchers.Main) {
            delay(SAVE_DELAY_MS)
            flush()
        }
    }

    /** Writes what is waiting, now (the home screen goes to the background); main thread. */
    fun flush() {
        val layout = pending ?: return
        pending = null
        val text = LayoutFormat.encode(layout)
        scope.launch(io) {
            val out = try { atomic.startWrite() } catch (_: IOException) { return@launch }
            try {
                out.write(text.encodeToByteArray())
                atomic.finishWrite(out)
            } catch (_: IOException) {
                atomic.failWrite(out)
            }
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 300L
    }
}
