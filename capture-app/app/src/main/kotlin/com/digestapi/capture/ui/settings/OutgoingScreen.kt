package com.digestapi.capture.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Ingredient
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.Problem
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.ui.components.Hint
import com.digestapi.capture.ui.components.InfoCard
import com.digestapi.capture.ui.components.LabelImage
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.components.dateOf
import com.digestapi.capture.ui.components.momentOf
import com.digestapi.capture.ui.repeated.ProductPage
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.synonyms.namesOf
import com.digestapi.capture.ui.theme.LocalPalette

/** Cuántos cambios faltan y, al tocarla, cuáles. */
@Composable
fun QueueCard(queue: Queue, model: SyncModel, onOpen: () -> Unit) {
    val key by model.key.collectAsStateWithLifecycle()
    val waiting = queue.changes.size
    val title = if (waiting == 0) stringResource(R.string.queue_empty) else pluralStringResource(R.plurals.queue_count, waiting, waiting)
    val sent = pluralStringResource(if (waiting == 0) R.plurals.queue_in_server else R.plurals.queue_sent, queue.sent, queue.sent)
    val decide = queue.toDecide.size
    val detail = when {
        waiting > 0 && (key as? KeyState.Saved)?.refused == true -> stringResource(R.string.queue_key_refused)
        decide > 0 -> stringResource(R.string.queue_two, pluralStringResource(R.plurals.queue_decide, decide, decide), sent)
        // Cero es de este móvil, no de la base.
        waiting == 0 && queue.sent == 0 -> stringResource(R.string.queue_none)
        else -> sent
    }
    InfoCard(R.drawable.ic_up, title, detail, onOpen) {
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), LocalPalette.current.text)
    }
}

@Composable
fun OutgoingScreen(
    model: SyncModel,
    table: IngredientTable?,
    photos: PhotoStore,
    onKey: () -> Unit,
    onConflict: (Barcode) -> Unit,
    onClose: () -> Unit,
) {
    val found by model.queue.collectAsStateWithLifecycle()
    val key by model.key.collectAsStateWithLifecycle()
    val connection by model.connection.collectAsStateWithLifecycle()
    val wifiOnly by model.wifiOnly.collectAsStateWithLifecycle()
    val refused = (key as? KeyState.Saved)?.refused == true
    var deciding by remember { mutableStateOf<OutgoingChange?>(null) }
    val queue = found ?: return
    val reason = when {
        refused -> null
        connection == Connection.NONE -> stringResource(R.string.waiting_network)
        wifiOnly && connection == Connection.OTHER -> stringResource(R.string.waiting_wifi)
        else -> null
    }
    ProductPage(
        stringResource(R.string.outgoing),
        onClose,
        actions = {
            if (refused) MainButton(stringResource(R.string.key_other), onKey, Modifier.fillMaxWidth(), icon = R.drawable.ic_key)
        },
    ) {
        val row: @Composable (OutgoingChange, String) -> Unit = { item, detail -> ChangeRow(item, detail, queue.products, table, photos) }
        val open: (OutgoingChange) -> Unit = { item ->
            when (val change = item.change) {
                is Change.OfProduct -> onConflict(change.barcode)
                is Change.SynonymSaved -> deciding = item
                else -> Unit
            }
        }
        if (refused) RefusedNotice()
        if (queue.toDecide.isNotEmpty()) {
            Title(R.string.outgoing_decide)
            queue.toDecide.forEach { item ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.warning).padding(12.dp)) {
                    ChangeRow(item, item.problem?.let { problemText(it, table) }.orEmpty(), queue.products, table, photos) { open(item) }
                }
            }
        }
        if (queue.failed.isNotEmpty()) {
            Title(R.string.outgoing_failed)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.card).padding(16.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                queue.failed.forEach { item ->
                    row(item, item.problem?.let { stringResource(R.string.problem_at, dateOf(it.at), problemText(it, table)) }.orEmpty())
                }
                if (!refused) SoftButton(stringResource(R.string.retry), { model.retry() }, Modifier.fillMaxWidth(), icon = R.drawable.ic_retry)
            }
        }
        if (queue.waiting.isNotEmpty()) {
            Title(R.string.outgoing_waiting)
            queue.waiting.forEach { item ->
                val done = doneText(item.change, queue.products)
                row(item, if (reason == null) done else stringResource(R.string.queue_two, done, reason))
            }
        }
        if (queue.changes.isEmpty()) Text(stringResource(R.string.outgoing_none), style = MaterialTheme.typography.bodyLarge)
        if (refused) {
            Secondary(stringResource(R.string.outgoing_refused_detail))
        } else if (queue.sent > 0) {
            Hint(R.drawable.ic_check, pluralStringResource(R.plurals.queue_sent, queue.sent, queue.sent))
        }
    }
    val item = deciding
    val mine = (item?.change as? Change.SynonymSaved)?.synonym
    if (item != null && mine != null && table != null) {
        SynonymQuestion(mine, item.problem?.detail.orEmpty(), table, model) { deciding = null }
    }
}

/** Un nombre que en el servidor ya es otro ingrediente. Se ven los alérgenos que trae cada uno antes de elegir. */
@Composable
private fun SynonymQuestion(mine: Synonym, serverId: String, table: IngredientTable, model: SyncModel, onDone: () -> Unit) {
    val here = table.ingredient(mine.ingredientId)
    val there = table.ingredient(serverId)
    Question(
        stringResource(R.string.synonym_conflict, mine.originalName),
        stringResource(
            R.string.synonym_conflict_detail, there?.name ?: serverId, inherited(there), here?.name ?: mine.ingredientId, inherited(here),
        ),
        stringResource(R.string.synonym_conflict_mine),
        onYes = {
            model.sendMySynonym(mine.name)
            onDone()
        },
        onNo = {
            model.keepServerSynonym(mine.name, serverId, table)
            onDone()
        },
        onDismiss = onDone,
        no = stringResource(R.string.synonym_conflict_theirs),
    )
}

@Composable
private fun inherited(ingredient: Ingredient?) = when {
    ingredient == null -> stringResource(R.string.inherits_unknown)
    ingredient.allergens.isEmpty() -> stringResource(R.string.inherits_none)
    else -> stringResource(R.string.inherits, namesOf(ingredient.allergens))
}

@Composable
private fun Title(text: Int) = Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun ChangeRow(
    item: OutgoingChange,
    detail: String,
    products: List<Product>,
    table: IngredientTable?,
    photos: PhotoStore,
    onOpen: (() -> Unit)? = null,
) {
    val version = products.find { it.barcode == (item.change as? Change.OfProduct)?.barcode }?.versions?.last()
    Row(
        Modifier.fillMaxWidth().then(if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen)).heightIn(min = 52.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        val square = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
        if (version != null) {
            LabelImage(photos, version.photos.first().file, CropArea.FULL, null, square)
        } else {
            Box(square.background(LocalPalette.current.soft), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(22.dp), LocalPalette.current.primary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(version?.name ?: nameOf(item.change, table), style = MaterialTheme.typography.labelLarge)
            if (detail.isNotEmpty()) Secondary(detail)
        }
        if (onOpen != null) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), LocalPalette.current.text)
    }
}

@Composable
private fun nameOf(change: Change, table: IngredientTable?) = when (change) {
    is Change.OfProduct -> change.barcode.value
    is Change.SynonymSaved -> stringResource(
        R.string.change_synonym, change.synonym.originalName, table?.ingredient(change.synonym.ingredientId)?.name ?: change.synonym.ingredientId,
    )
    is Change.SynonymUndone -> stringResource(R.string.found_quote, change.name)
    is Change.Checked -> change.check.barcode.value
}

/** Qué se hizo y cuándo. */
@Composable
private fun doneText(change: Change, products: List<Product>): String = when (change) {
    is Change.VersionAdded -> {
        val version = products.find { it.barcode == change.barcode }?.versions?.find { it.number == change.number }
        stringResource(R.string.change_approved, version?.let { momentOf(it.approvedAt) }.orEmpty())
    }
    is Change.Withdrawn -> stringResource(R.string.change_withdrawn, momentOf(change.withdrawal.at))
    is Change.Recovered -> stringResource(R.string.change_recovered)
    is Change.SynonymSaved -> stringResource(R.string.change_synonym_saved)
    is Change.SynonymUndone -> stringResource(R.string.change_synonym_undone)
    is Change.Checked -> stringResource(R.string.change_checked, momentOf(change.check.at))
}

@Composable
private fun problemText(problem: Problem, table: IngredientTable?): String = when (problem.kind) {
    ProblemKind.NO_ADDRESS -> stringResource(R.string.problem_no_address)
    ProblemKind.NETWORK -> stringResource(R.string.problem_network)
    ProblemKind.SERVER -> stringResource(R.string.problem_server)
    ProblemKind.TOO_MANY -> stringResource(R.string.problem_too_many)
    ProblemKind.PHOTO_MISSING -> stringResource(R.string.problem_photo)
    ProblemKind.NEWER_VERSION -> stringResource(R.string.problem_newer)
    ProblemKind.WITHDRAWN -> stringResource(R.string.problem_withdrawn)
    ProblemKind.SYNONYM_TAKEN -> stringResource(R.string.problem_synonym, table?.ingredient(problem.detail)?.name ?: problem.detail)
    ProblemKind.REJECTED ->
        if (problem.detail.isEmpty()) stringResource(R.string.problem_rejected_unknown) else stringResource(R.string.problem_rejected, problem.detail)
}
