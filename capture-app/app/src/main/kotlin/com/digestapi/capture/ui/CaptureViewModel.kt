package com.digestapi.capture.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteException
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.BarcodeResult
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.domain.Step
import com.digestapi.capture.reading.textOf
import com.digestapi.capture.ui.review.ReviewModel
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class Scan(val problem: BarcodeResult? = null) : Screen
    data class TypeCode(val problem: BarcodeResult? = null) : Screen

    /** [target] tiene valor mientras se hace la foto. */
    data class TakePhoto(val barcode: Barcode, val fromDraft: Boolean, val target: File? = null) : Screen

    /** [existing] indica que se ajusta una foto ya guardada. */
    data class Crop(
        val barcode: Barcode,
        val fromDraft: Boolean,
        val file: String,
        val area: CropArea,
        val existing: Boolean,
        val lastPhoto: Boolean,
        val sharpness: Sharpness? = null,
        val saving: Boolean = false,
    ) : Screen

    data class Photos(val barcode: Barcode) : Screen

    /** [step] es el paso que se ha elegido ver. Si es nulo, el primero sin hacer. */
    data class Review(val barcode: Barcode, val step: Step? = null) : Screen
}

class CaptureViewModel(private val services: CaptureServices) : ViewModel() {
    private val drafts = services.drafts
    private val photos = services.photos

    private val current = MutableStateFlow<Screen>(Screen.Home)
    val screen = current.asStateFlow()

    private val failed = MutableStateFlow(false)

    /** Hay un guardado que no se pudo hacer y del que aún no se ha avisado. */
    val saveFailed = failed.asStateFlow()

    /** Nulo hasta que se leen. */
    val pending: StateFlow<List<Draft>?> = drafts.drafts.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val approvedAlready = MutableStateFlow(false)

    /** Se ha escaneado un producto aprobado: hasta que se puedan hacer versiones nuevas, solo se dice. */
    val alreadyApproved = approvedAlready.asStateFlow()

    val approvedCount: StateFlow<Int> = services.products.approvedCount.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private var measuring: Job? = null

    /** Antes de la primera foto hay que limpiar las que dejó una captura cortada; si no, se borraría la nueva. */
    private val cleaning = viewModelScope.launch(Dispatchers.IO) {
        photos.removeUnused(drafts.photoFiles() + services.products.photoFiles())
        drafts.drafts.first().forEach(::readPending)
    }

    val review = ReviewModel(services, viewModelScope, cleaning, { storing(it) }) { barcode, screen ->
        current.update { if (it is Screen.Review && it.barcode == barcode) screen else it }
    }

    fun openReview(barcode: Barcode) = current.update { Screen.Review(barcode) }
    fun openStep(barcode: Barcode, step: Step) = current.update { Screen.Review(barcode, step) }
    fun dismissApproved() = approvedAlready.update { false }
    fun openScan() = current.update { Screen.Scan() }
    fun openTyping() = current.update { Screen.TypeCode() }
    fun openPhotos(barcode: Barcode) = current.update { Screen.Photos(barcode) }
    fun addPhoto(barcode: Barcode) = current.update { Screen.TakePhoto(barcode, fromDraft = true) }
    fun dismissFailure() = failed.update { false }

    fun scanned(code: String, upcE: Boolean) {
        if (current.value is Screen.Scan) accept(Barcode.parse(code, upcE)) { Screen.Scan(it) }
    }

    fun typed(code: String) = accept(Barcode.parse(code)) { Screen.TypeCode(it) }

    private fun accept(result: BarcodeResult, problem: (BarcodeResult) -> Screen) {
        val from = current.value
        if (result !is BarcodeResult.Valid) {
            current.value = problem(result)
            return
        }
        viewModelScope.launch {
            val next = when {
                drafts.find(result.barcode) != null -> Screen.Review(result.barcode)
                services.products.isApproved(result.barcode) -> Screen.Home
                else -> Screen.TakePhoto(result.barcode, fromDraft = false)
            }
            if (current.compareAndSet(from, next) && next == Screen.Home) approvedAlready.value = true
        }
    }

    fun shoot() {
        viewModelScope.launch {
            cleaning.join()
            current.update { if (it is Screen.TakePhoto && it.target == null) it.copy(target = photos.newFile()) else it }
        }
    }

    fun taken(result: Result<File>) {
        val from = current.value as? Screen.TakePhoto ?: return
        val file = from.target ?: return
        if (result.isFailure) {
            photos.delete(file.name)
            current.value = from.copy(target = null)
            failed.value = true
            return
        }
        viewModelScope.launch {
            val count = drafts.find(from.barcode)?.photos?.size ?: 0
            val crop = Screen.Crop(
                from.barcode, from.fromDraft, file.name, START_AREA, existing = false, lastPhoto = count == Draft.MAX_PHOTOS - 1,
            )
            if (current.compareAndSet(from, crop)) measure() else photos.delete(file.name)
        }
    }

    fun recrop(barcode: Barcode, photo: DraftPhoto) {
        current.value = Screen.Crop(barcode, fromDraft = true, photo.file, photo.crop, existing = true, lastPhoto = true)
        measure()
    }

    fun moveCrop(area: CropArea) = current.update { if (it is Screen.Crop && !it.saving) it.copy(area = area) else it }

    /** Al soltar una esquina se vuelve a medir la nitidez del recorte. */
    fun measure() {
        val from = current.value as? Screen.Crop ?: return
        measuring?.cancel()
        measuring = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { sharpnessOf(from.file, from.area) }
            current.update { if (it is Screen.Crop && it.file == from.file && it.area == from.area) it.copy(sharpness = result) else it }
        }
    }

    fun repeatPhoto() {
        val from = current.value as? Screen.Crop ?: return
        if (from.saving || from.existing) return
        photos.delete(from.file)
        current.value = Screen.TakePhoto(from.barcode, from.fromDraft)
    }

    fun saveCrop(another: Boolean) {
        val from = current.value as? Screen.Crop ?: return
        if (from.saving) return
        current.value = from.copy(saving = true)
        viewModelScope.launch {
            val draft = storing {
                val blurry = withContext(Dispatchers.Default) { sharpnessOf(from.file, from.area) } == Sharpness.BLURRY
                val photo = DraftPhoto(from.file, from.area, blurry)
                when {
                    from.existing -> drafts.update(from.barcode) { it.recrop(from.file, from.area, blurry) }
                    drafts.find(from.barcode) != null -> drafts.update(from.barcode) { it.addPhoto(photo) }
                    else -> Draft.start(from.barcode, photo, Instant.now()).also { drafts.save(it) }
                }
            }
            if (draft == null) {
                current.value = from
                return@launch
            }
            current.value = when {
                another -> Screen.TakePhoto(from.barcode, from.fromDraft)
                from.fromDraft -> Screen.Photos(from.barcode)
                else -> Screen.Home
            }
            readPending(draft)
        }
    }

    fun removePhoto(barcode: Barcode, file: String) {
        viewModelScope.launch {
            val changed = storing { drafts.update(barcode) { if (it.photos.size > 1) it.removePhoto(file) else it } } ?: return@launch
            if (changed.photos.none { it.file == file }) withContext(Dispatchers.IO) { photos.delete(file) }
        }
    }

    fun back() {
        val from = current.value
        if (from is Screen.Crop && (from.saving || from.existing.not())) {
            if (from.saving) return
            photos.delete(from.file)
        }
        current.value = when (from) {
            is Screen.TypeCode -> Screen.Scan()
            is Screen.Photos -> Screen.Review(from.barcode)
            is Screen.TakePhoto -> if (from.fromDraft) Screen.Photos(from.barcode) else Screen.Home
            is Screen.Crop -> if (from.fromDraft) Screen.Photos(from.barcode) else Screen.Home
            else -> Screen.Home
        }
    }

    private fun readPending(draft: Draft) {
        draft.photos.filter { it.reading == ReadState.PENDING }.forEach { photo ->
            viewModelScope.launch(Dispatchers.Default) {
                val text = services.reader.textOf { photos.crop(photo.file, photo.crop) }
                storing { drafts.update(draft.barcode) { it.withReading(photo.file, photo.crop, text) } }
            }
        }
    }

    private suspend fun <T> storing(work: suspend () -> T): T? = try {
        work()
    } catch (_: SQLiteException) {
        failed.value = true
        null
    } catch (_: IOException) {
        failed.value = true
        null
    }

    private fun sharpnessOf(file: String, area: CropArea): Sharpness = try {
        val image = photos.crop(file, area)
        val pixels = IntArray(image.width * image.height)
        image.copy(Bitmap.Config.ARGB_8888, false).getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        Sharpness.measure(image.width, image.height) { x, y ->
            val pixel = pixels[y * image.width + x]
            ((pixel shr 16 and 0xFF) * 299 + (pixel shr 8 and 0xFF) * 587 + (pixel and 0xFF) * 114) / 1000
        }
    } catch (_: IOException) {
        Sharpness.NO_TEXT
    }

    private companion object {
        val START_AREA = CropArea(0.06f, 0.06f, 0.94f, 0.94f)
    }
}
