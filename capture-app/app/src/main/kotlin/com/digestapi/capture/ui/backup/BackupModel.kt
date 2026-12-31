package com.digestapi.capture.ui.backup

import androidx.sqlite.SQLiteException
import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.BackupException
import com.digestapi.capture.domain.BackupProblem
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.storage.BackupFile
import com.digestapi.capture.storage.Restored
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface BackupState {
    data object Ready : BackupState
    data object Working : BackupState
    data class Saved(val products: Int) : BackupState
    data class Recovered(val result: Restored) : BackupState
    data object SaveFailed : BackupState

    /** [problem] es nulo si el archivo no se pudo leer o no cabía. */
    data class RestoreFailed(val problem: BackupProblem?) : BackupState
}

class BackupModel(
    services: CaptureServices,
    private val scope: CoroutineScope,
    private val cleaning: Job,
    private val table: suspend () -> IngredientTable,
) {
    private val backups = services.backups
    private val current = MutableStateFlow<BackupState>(BackupState.Ready)
    val state = current.asStateFlow()

    val approvals: StateFlow<List<Instant>> = backups.approvals.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val lastBackup: StateFlow<Instant?> = backups.lastBackup.stateIn(scope, SharingStarted.Eagerly, null)

    fun reset() {
        if (current.value != BackupState.Working) current.value = BackupState.Ready
    }

    fun save(file: BackupFile) = work({ BackupState.SaveFailed }) { BackupState.Saved(backups.save(file, table(), Instant.now())) }

    fun restore(file: BackupFile) = work({ BackupState.RestoreFailed((it as? BackupException)?.problem) }) {
        BackupState.Recovered(backups.restore(file, Instant.now(), table()))
    }

    private fun work(failed: (Exception) -> BackupState, action: suspend () -> BackupState) {
        if (current.value == BackupState.Working) return
        current.value = BackupState.Working
        scope.launch {
            // La limpieza de fotos sin usar no debe encontrarse las de una recuperación.
            cleaning.join()
            current.value = try {
                action()
            } catch (failure: IOException) {
                failed(failure)
            } catch (failure: BackupException) {
                failed(failure)
            } catch (failure: SQLiteException) {
                failed(failure)
            } catch (failure: SecurityException) {
                failed(failure)
            }
        }
    }
}
