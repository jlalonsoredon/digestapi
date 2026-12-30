package com.digestapi.readingtest.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digestapi.readingtest.readers.TextReader
import com.digestapi.readingtest.storage.LabelStore
import com.digestapi.readingtest.storage.buildReport
import com.digestapi.readingtest.storage.readAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Labels : Screen
    data class Crop(val id: String, val photo: Bitmap, val rect: CropRect = CropRect.START) : Screen
    data class Report(val text: String) : Screen
}

data class Labels(
    val ids: List<String> = emptyList(),
    val cropped: Set<String> = emptySet(),
    val started: Boolean = false,
    val finished: Boolean = false,
)

data class Progress(val done: Int, val total: Int)

class AppModel(
    private val store: LabelStore,
    val labelCount: Int,
    private val openReaders: () -> List<TextReader>,
) : ViewModel() {
    var screen by mutableStateOf<Screen>(Screen.Labels)
        private set
    var labels by mutableStateOf(Labels())
        private set
    var progress by mutableStateOf<Progress?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        work { refresh() }
    }

    val canRead get() = !busy && labels.ids.size == labelCount && labels.cropped.size == labelCount && !labels.finished

    fun openCrop(id: String) = work {
        val photo = background { checkNotNull(BitmapFactory.decodeFile(store.photo(id).path)) { "No se pudo abrir la foto $id" } }
        screen = Screen.Crop(id, photo)
    }

    fun drag(grip: Grip, dx: Float, dy: Float) = update { it.copy(rect = it.rect.drag(grip, dx, dy)) }

    fun rotate() = work {
        val current = screen as? Screen.Crop ?: return@work
        val turned = background {
            val quarter = Matrix().apply { postRotate(90f) }
            Bitmap.createBitmap(current.photo, 0, 0, current.photo.width, current.photo.height, quarter, false)
        }
        screen = Screen.Crop(current.id, turned)
    }

    fun saveCrop() = work {
        val current = screen as? Screen.Crop ?: return@work
        background {
            val area = current.rect.toPixels(current.photo.width, current.photo.height)
            val crop = Bitmap.createBitmap(current.photo, area.x, area.y, area.width, area.height)
            store.saveCrop(current.id) { check(crop.compress(Bitmap.CompressFormat.PNG, 100, it)) { "No se pudo guardar" } }
        }
        refresh()
        screen = Screen.Labels
    }

    fun backToLabels() {
        screen = Screen.Labels
    }

    fun readEverything() = work {
        if (labels.ids.size != labelCount) return@work
        background {
            val readers = openReaders()
            try {
                store.saveReport(READERS_FILE, readers.joinToString("\n") { it.id })
                readAll(store, readers) { done, total -> progress = Progress(done, total) }
            } finally {
                readers.forEach { it.close() }
            }
        }
        refresh()
    }

    fun openReport() = work {
        screen = Screen.Report(background { buildReport(store, readerIds()) })
    }

    private fun readerIds() = store.reportLines(READERS_FILE)

    private fun update(change: (Screen.Crop) -> Screen.Crop) {
        (screen as? Screen.Crop)?.let { screen = change(it) }
    }

    private suspend fun refresh() {
        labels = background {
            val ids = store.ids()
            val readers = readerIds()
            val finished = readers.isNotEmpty() && readers.all { reader -> ids.all { store.reading(reader, it) != null } }
            Labels(ids, ids.filter { store.crop(it) != null }.toSet(), store.readingStarted(), finished)
        }
    }

    private suspend fun <T> background(block: suspend CoroutineScope.() -> T) = withContext(Dispatchers.Default, block)

    /** Una tarea cada vez: mientras trabaja, no se atienden más pulsaciones. */
    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (failure: IllegalStateException) {
                error = failure.message
            } catch (failure: java.io.IOException) {
                error = failure.message
            } catch (failure: IllegalArgumentException) {
                error = failure.message
            } finally {
                busy = false
                progress = null
            }
        }
    }

    private companion object {
        const val READERS_FILE = "lectores.txt"
    }
}
