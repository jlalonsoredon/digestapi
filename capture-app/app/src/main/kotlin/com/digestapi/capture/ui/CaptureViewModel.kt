package com.digestapi.capture.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteException
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.BarcodeResult
import com.digestapi.capture.domain.BaseStatus
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.NewVersion
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Sharpness
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Version
import com.digestapi.capture.network.OffResult
import com.digestapi.capture.network.PendingChecks
import com.digestapi.capture.network.status
import com.digestapi.capture.reading.textOf
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.ui.backup.BackupModel
import com.digestapi.capture.ui.backup.BackupState
import com.digestapi.capture.ui.repeated.BaseModel
import com.digestapi.capture.ui.repeated.Storing
import com.digestapi.capture.ui.repeated.alreadyInBase
import com.digestapi.capture.ui.repeated.status
import com.digestapi.capture.ui.review.ReviewModel
import com.digestapi.capture.ui.settings.SyncModel
import com.digestapi.capture.ui.synonyms.RemoteModel
import com.digestapi.capture.ui.synonyms.SynonymModel
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class Scan(val problem: BarcodeResult? = null) : Screen
    data class TypeCode(val problem: BarcodeResult? = null) : Screen

    /** Se pregunta por un código recién leído: primero a Open Food Facts y, cuando ya se sabe [off], a nuestra base. */
    data class Checking(val barcode: Barcode, val off: OffStatus? = null) : Screen

    /** Ya está en nuestra base, aunque no en este móvil. [failed]: no se ha podido traer. */
    data class InBase(val found: ServerProduct, val off: OffStatus, val working: Boolean = false, val failed: Boolean = false) : Screen {
        val barcode get() = found.product.barcode
    }

    /** Un borrador que ya estaba en la base. [found] es nulo hasta que contesta el servidor. */
    data class DraftInBase(val barcode: Barcode, val found: ServerProduct? = null, val working: Boolean = true, val failed: Boolean = false) : Screen

    /** Lo aprobado en el móvil choca con lo que tiene la base. */
    data class InConflict(val barcode: Barcode, val found: ServerProduct? = null, val working: Boolean = true, val failed: Boolean = false) : Screen

    /** Open Food Facts ya tiene los ingredientes. Los textos solo se enseñan aquí. */
    data class InOff(val barcode: Barcode, val found: OffResult.Present) : Screen

    /** Ya está aprobado en este móvil, o retirado. */
    data class Known(val product: Product, val opening: Boolean = false) : Screen

    /** [target] tiene valor mientras se hace la foto. */
    data class TakePhoto(
        val barcode: Barcode,
        val fromDraft: Boolean,
        val target: File? = null,
        val start: NewDraft = NewDraft(),
    ) : Screen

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
        val start: NewDraft = NewDraft(),
    ) : Screen

    /** Guardar y recuperar copias de lo aprobado. */
    data object Backups : Screen

    /** Ingredientes sin reconocer de lo aprobado, y sinónimos. */
    data object Ingredients : Screen

    /** Buscar de qué ingrediente es otro nombre [name]. Al cerrar se vuelve a [from]. */
    data class FindIngredient(val name: String, val from: Screen) : Screen

    /** Un sinónimo trae a este producto aprobado un alérgeno sin marcar. */
    data class Doubt(val barcode: Barcode, val opening: Boolean = false) : Screen

    /** Se trae de la base un producto por revisar que no está en el móvil. */
    data class BringingDoubt(val doubt: RemoteDoubt, val failed: Boolean = false) : Screen

    /** Clave del servidor, wifi y alias. */
    data object Settings : Screen

    /** Lo que falta por enviar. */
    data object Outgoing : Screen

    data class Photos(val barcode: Barcode) : Screen

    /** [step] es el paso que se ha elegido ver. Si es nulo, el primero sin hacer. */
    data class Review(val barcode: Barcode, val step: Step? = null) : Screen
}

/** Con qué empieza el borrador al guardar su primera foto. Con [changed], es una versión nueva de ese producto. */
data class NewDraft(
    val off: OffStatus = OffStatus.UNCHECKED,
    val base: BaseStatus = BaseStatus.UNCHECKED,
    val changed: Version? = null,
)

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

    val approvedCount: StateFlow<Int> = services.products.approvedCount.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private var measuring: Job? = null
    private var asking: Job? = null
    private var checking: Job? = null
    private val checks = PendingChecks(
        pending = { drafts.drafts.first().filter { it.offStatus == OffStatus.UNCHECKED }.map { it.barcode } },
        lookup = services.off,
        save = { barcode, status -> storing { drafts.update(barcode) { it.checkedInOff(status) } } },
        pause = { delay(it) },
    )

    /** Antes de la primera foto hay que limpiar las que dejó una captura cortada; si no, se borraría la nueva. */
    private val cleaning = viewModelScope.launch(Dispatchers.IO) {
        photos.removeUnused(drafts.photoFiles() + services.products.photoFiles())
        drafts.drafts.first().forEach(::readPending)
    }

    val review = ReviewModel(services, viewModelScope, cleaning, { storing(it) }) { barcode, screen ->
        current.update { if (it is Screen.Review && it.barcode == barcode) screen else it }
    }

    val base = BaseModel(
        services, viewModelScope, current, cleaning,
        object : Storing {
            override suspend fun <T> invoke(work: suspend () -> T) = storing(work)
        },
    )

    val synonyms = SynonymModel(
        services,
        viewModelScope,
        review,
        closeSearch = { name -> current.update { if (it is Screen.FindIngredient && it.name == name) it.from else it } },
        closeDoubt = { version -> current.update { if (it is Screen.Doubt && it.barcode == version.barcode) Screen.Home else it } },
    )

    val remote = RemoteModel(services, viewModelScope, current, review, base, synonyms)

    val sync = SyncModel(services, viewModelScope) { storing(it) }

    fun openSettings() {
        sync.resetCheck()
        current.value = Screen.Settings
    }

    fun openOutgoing() = current.update { Screen.Outgoing }
    fun openIngredients() = current.update { Screen.Ingredients }
    fun openDoubt(barcode: Barcode) = current.update { Screen.Doubt(barcode) }
    fun findIngredient(name: String) = current.update { if (it is Screen.FindIngredient) it else Screen.FindIngredient(name, it) }

    val backup = BackupModel(services, viewModelScope, cleaning) { review.table.filterNotNull().first() }

    fun openBackups() {
        backup.reset()
        current.value = Screen.Backups
    }

    fun openReview(barcode: Barcode) = base.openDraft(barcode)
    fun openStep(barcode: Barcode, step: Step) = current.update { Screen.Review(barcode, step) }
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
            val draft = drafts.find(result.barcode)
            if (draft?.alreadyInBase == true) {
                if (current.value == from) base.openDraft(result.barcode)
                return@launch
            }
            val product = services.products.find(result.barcode)
            val next = when {
                draft != null -> Screen.Review(result.barcode)
                product != null -> Screen.Known(product)
                else -> Screen.Checking(result.barcode)
            }
            if (current.compareAndSet(from, next) && next is Screen.Checking) ask(next)
        }
    }

    private fun ask(shown: Screen.Checking) {
        asking?.cancel()
        asking = viewModelScope.launch {
            val result = services.off.lookup(shown.barcode)
            if (result is OffResult.Present) {
                current.compareAndSet(shown, Screen.InOff(shown.barcode, result))
                return@launch
            }
            val inBase = shown.copy(off = result.status)
            if (!current.compareAndSet(shown, inBase)) return@launch
            val reply = base.lookup(shown.barcode)
            val found = (reply as? Reply.Ok)?.value
            current.compareAndSet(inBase, if (found == null) newPhoto(shown.barcode, result.status, reply.status) else Screen.InBase(found, result.status))
        }
    }

    private fun newPhoto(barcode: Barcode, off: OffStatus, base: BaseStatus = BaseStatus.UNCHECKED) =
        Screen.TakePhoto(barcode, fromDraft = false, start = NewDraft(off, base))

    fun skipChecking() {
        asking?.cancel()
        current.update { if (it is Screen.Checking) newPhoto(it.barcode, it.off ?: OffStatus.UNCHECKED) else it }
    }

    fun captureAnyway() = current.update { if (it is Screen.InOff) newPhoto(it.barcode, OffStatus.PRESENT) else it }

    fun labelChanged() = current.update {
        if (it is Screen.Known && !it.opening) {
            val last = it.product.versions.last()
            Screen.TakePhoto(last.barcode, fromDraft = false, start = NewDraft(changed = last))
        } else {
            it
        }
    }

    fun fixError() {
        val from = current.value as? Screen.Known ?: return
        if (from.opening) return
        val waiting = from.copy(opening = true)
        current.value = waiting
        viewModelScope.launch {
            cleaning.join()
            val draft = storing { services.products.correct(from.product.versions.last(), Instant.now()) }
            current.compareAndSet(waiting, if (draft == null) from else Screen.Review(draft.barcode))
        }
    }

    fun withdraw(reason: String) = changeKnown { services.products.withdraw(it, reason, Instant.now()) }

    fun recover() = changeKnown { services.products.recover(it) }

    private fun changeKnown(change: suspend (Barcode) -> Product?) {
        val from = current.value as? Screen.Known ?: return
        if (from.opening) return
        val waiting = from.copy(opening = true)
        current.value = waiting
        viewModelScope.launch {
            val changed = storing { change(from.product.barcode) }
            current.compareAndSet(waiting, if (changed == null) from else Screen.Known(changed))
        }
    }

    /** Se guarda en el mismo orden que los cambios de la revisión. */
    fun deleteDraft(barcode: Barcode) = review.enqueue {
        val deleted = drafts.delete(barcode)
        current.update { if ((it is Screen.Review && it.barcode == barcode) || (it is Screen.DraftInBase && it.barcode == barcode)) Screen.Home else it }
        withContext(Dispatchers.IO) { deleted?.photos?.forEach { photos.delete(it.file) } }
    }

    /** Corrige el producto por revisar. Si ya hay un borrador suyo, se abre ese. */
    fun fixDoubt() {
        val from = current.value as? Screen.Doubt ?: return
        if (from.opening) return
        val waiting = from.copy(opening = true)
        current.value = waiting
        viewModelScope.launch {
            cleaning.join()
            val draft = storing {
                drafts.find(from.barcode) ?: services.products.correct(services.products.versions(from.barcode).last(), Instant.now())
            }
            current.compareAndSet(waiting, if (draft == null) from else Screen.Review(draft.barcode))
        }
    }

    /** Al abrir la app y al guardar un borrador. Si ya está en ello, esa vuelta recoge también lo nuevo. */
    fun checkPending() {
        base.checkPending()
        remote.refresh()
        if (checking?.isActive == true) return
        checking = viewModelScope.launch {
            cleaning.join()
            checks.run()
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
                start = from.start,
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
        current.value = Screen.TakePhoto(from.barcode, from.fromDraft, start = from.start)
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
                    else -> newDraft(from, photo).also { drafts.save(it) }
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
            checkPending()
        }
    }

    private fun newDraft(from: Screen.Crop, photo: DraftPhoto): Draft {
        val changed = from.start.changed
        val draft = if (changed == null) Draft.start(from.barcode, photo, Instant.now()) else NewVersion.labelChanged(changed, photo, Instant.now())
        return draft.checkedInOff(from.start.off).checkedInBase(from.start.base)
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
        if ((from is Screen.Known && from.opening) || (from is Screen.Doubt && from.opening)) return
        if ((from is Screen.InBase && from.working) || (from is Screen.DraftInBase && from.working && from.found != null)) return
        if (from is Screen.InConflict && from.working && from.found != null) return
        if (from is Screen.Backups && backup.state.value == BackupState.Working) return
        if (from is Screen.Checking) asking?.cancel()
        current.value = when (from) {
            is Screen.TypeCode -> Screen.Scan()
            is Screen.InConflict -> Screen.Outgoing
            is Screen.Photos -> Screen.Review(from.barcode)
            is Screen.FindIngredient -> from.from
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
