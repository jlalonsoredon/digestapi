package com.digestapi.capture.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.R
import com.digestapi.capture.domain.BackupReminder
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.ui.backup.BackupScreen
import com.digestapi.capture.ui.capture.CropScreen
import com.digestapi.capture.ui.capture.PhotosScreen
import com.digestapi.capture.ui.capture.ScanScreen
import com.digestapi.capture.ui.capture.TakePhotoScreen
import com.digestapi.capture.ui.capture.TypeCodeScreen
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.home.HomeActions
import com.digestapi.capture.ui.home.HomeScreen
import com.digestapi.capture.ui.repeated.BringingScreen
import com.digestapi.capture.ui.repeated.CheckingScreen
import com.digestapi.capture.ui.repeated.ConflictScreen
import com.digestapi.capture.ui.repeated.DraftInBaseScreen
import com.digestapi.capture.ui.repeated.InBaseScreen
import com.digestapi.capture.ui.repeated.InOffScreen
import com.digestapi.capture.ui.repeated.KnownProductScreen
import com.digestapi.capture.ui.review.ReviewScreen
import com.digestapi.capture.ui.settings.OutgoingScreen
import com.digestapi.capture.ui.settings.QueueCard
import com.digestapi.capture.ui.settings.SettingsScreen
import com.digestapi.capture.ui.synonyms.DoubtScreen
import com.digestapi.capture.ui.synonyms.FindIngredientScreen
import com.digestapi.capture.ui.synonyms.IngredientsScreen
import com.digestapi.capture.ui.theme.LocalPalette
import java.time.Instant

@Composable
fun CaptureApp(model: CaptureViewModel, services: CaptureServices) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val drafts by model.pending.collectAsStateWithLifecycle()
    val approved by model.approvedCount.collectAsStateWithLifecycle()
    val saveFailed by model.saveFailed.collectAsStateWithLifecycle()
    val approvals by model.backup.approvals.collectAsStateWithLifecycle()
    val lastBackup by model.backup.lastBackup.collectAsStateWithLifecycle()
    val doubtful by model.synonyms.doubtful.collectAsStateWithLifecycle()
    val table by model.review.table.collectAsStateWithLifecycle()
    val reviewer by model.review.reviewer.collectAsStateWithLifecycle()
    val queue by model.sync.queue.collectAsStateWithLifecycle()
    val key by model.sync.key.collectAsStateWithLifecycle()
    val remote by model.remote.doubts.collectAsStateWithLifecycle()
    val tableDate by model.review.tableDate.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(Instant.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = Instant.now() }
    val daysWaiting = BackupReminder.daysWaiting(approvals, lastBackup, now)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.checkPending() }
    BackHandler(enabled = screen != Screen.Home, onBack = model::back)
    Box(Modifier.fillMaxSize().background(LocalPalette.current.background).safeDrawingPadding()) {
        when (val shown = screen) {
            Screen.Home -> HomeScreen(
                drafts, doubtful, approved, daysWaiting, services.photos,
                HomeActions(model::openScan, model::openReview, model::openDoubt, model::openBackups, model::openIngredients, model::openSettings),
                remote = remote,
                onRemote = model.remote::open,
                withKey = key is KeyState.Saved,
                sending = queue?.takeIf { key is KeyState.Saved }?.let { { QueueCard(it, model.sync, model::openOutgoing) } },
            )
            Screen.Settings -> SettingsScreen(model.sync, reviewer, table, tableDate, model.review::rename, model::openOutgoing, model::back)
            Screen.Outgoing -> OutgoingScreen(model.sync, table, services.photos, model::openSettings, model.base::openConflict, model::back)
            Screen.Ingredients -> IngredientsScreen(model.synonyms, table, model::findIngredient, model::back)
            is Screen.FindIngredient ->
                FindIngredientScreen(shown.name, table, { model.synonyms.save(shown.name, it) }, model::back)
            is Screen.Doubt -> doubtful?.find { it.version.barcode == shown.barcode }?.let { product ->
                DoubtScreen(
                    product, table, reviewer, services.photos, !shown.opening, { model.synonyms.accept(product, it) }, model::fixDoubt, model::back,
                )
            }
            is Screen.BringingDoubt -> BringingScreen(shown.doubt.name, shown.failed, model.remote::retry, model::back)
            Screen.Backups -> BackupScreen(model.backup, model::back)
            is Screen.Scan -> ScanScreen(shown.problem, services.cameras, model::scanned, model::openTyping, model::back)
            is Screen.TypeCode -> TypeCodeScreen(shown.problem, model::typed, model::back)
            is Screen.Checking -> CheckingScreen(shown.barcode, shown.off != null, model::skipChecking, model::back)
            is Screen.InOff -> InOffScreen(shown.barcode, shown.found, model::openScan, model::captureAnyway, model::back)
            is Screen.InBase -> InBaseScreen(shown, model.base, model::openScan, model::back)
            is Screen.DraftInBase -> drafts?.find { it.barcode == shown.barcode }?.let { draft ->
                DraftInBaseScreen(draft, shown, model.base, { model.deleteDraft(draft.barcode) }, model::back)
            }
            is Screen.InConflict -> queue?.unsent(shown.barcode)?.let { ConflictScreen(it, shown, model.base, model::back) }
            is Screen.Known -> KnownProductScreen(
                shown.product, !shown.opening, model::labelChanged, model::fixError, model::withdraw, model::recover, model::openScan, model::back,
            )
            is Screen.TakePhoto -> TakePhotoScreen(shown.target, services.cameras, model::shoot, model::taken, model::back)
            is Screen.Crop -> CropScreen(
                shown, services.photos, model::moveCrop, model::measure, model::repeatPhoto, model::saveCrop, model::back,
            )
            is Screen.Review -> drafts?.find { it.barcode == shown.barcode }?.let { draft ->
                ReviewScreen(
                    draft,
                    shown.step ?: draft.step,
                    model.review,
                    services.photos,
                    onStep = { model.openStep(draft.barcode, it) },
                    onPhotos = { model.openPhotos(draft.barcode) },
                    onFind = model::findIngredient,
                    onDelete = { model.deleteDraft(draft.barcode) },
                    onClose = model::back,
                )
            }
            is Screen.Photos -> drafts?.find { it.barcode == shown.barcode }?.let { draft ->
                PhotosScreen(
                    draft,
                    services.photos,
                    onAdd = { model.addPhoto(draft.barcode) },
                    onRecrop = { model.recrop(draft.barcode, it) },
                    onRemove = { model.removePhoto(draft.barcode, it.file) },
                    onClose = model::back,
                )
            }
        }
    }
    if (saveFailed) {
        Question(
            stringResource(R.string.save_failed),
            stringResource(R.string.save_failed_detail),
            stringResource(R.string.close),
            onYes = model::dismissFailure,
            onNo = null,
            onDismiss = model::dismissFailure,
        )
    }
}
