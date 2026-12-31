package com.digestapi.capture.ui.review

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.Step
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.Notice
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.theme.LocalPalette

/** Los cinco pasos de la revisión, con la foto a la vista en todos. */
@Composable
fun ReviewScreen(
    draft: Draft,
    step: Step,
    model: ReviewModel,
    photos: PhotoStore,
    onStep: (Step) -> Unit,
    onPhotos: () -> Unit,
    onFind: (name: String) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val table by model.table.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar(draft.name.ifBlank { draft.barcode.value }, onClose) {
            IconAction(R.drawable.ic_delete, stringResource(R.string.draft_delete), { deleting = true })
        }
        StepTabs(draft, step, onStep)
        PhotoPanel(draft.photos, photos, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp))
        key(step) {
            when (step) {
                Step.TEXT -> TextStep(draft, model, onPhotos)
                Step.LIST -> ListStep(draft, table, model, onFind)
                Step.CONTAINS, Step.TRACES -> AllergenStep(draft, step, table, model)
                Step.APPROVE -> ApproveStep(draft, table, model, onStep, onClose)
            }
        }
    }
    if (deleting) {
        DeleteQuestion(draft.baseVersion != null, { deleting = false }) {
            deleting = false
            onDelete()
        }
    }
}

@Composable
private fun DeleteQuestion(newVersion: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val detail = stringResource(R.string.draft_delete_detail)
    Question(
        stringResource(R.string.draft_delete_title),
        if (newVersion) detail + " " + stringResource(R.string.draft_delete_version) else detail,
        stringResource(R.string.draft_delete_yes),
        onYes = onDelete,
        onNo = onDismiss,
        onDismiss = onDismiss,
    )
}

/** Contenido que se desplaza y acción fija debajo. */
@Composable
internal fun ColumnScope.StepBody(actions: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp),
        content = content,
    )
    Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 16.dp), Arrangement.spacedBy(8.dp), content = actions)
}

/** Solo avisa: se puede seguir, y nada se borra solo. */
@Composable
internal fun OffNotice(status: OffStatus) {
    if (status == OffStatus.PRESENT) {
        Notice(R.drawable.ic_warning, stringResource(R.string.off_present_title), stringResource(R.string.off_present_detail))
    }
}

@Composable
private fun StepTabs(draft: Draft, shown: Step, onStep: (Step) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(
            Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width).padding(horizontal = 8.dp).selectableGroup(),
            Arrangement.SpaceBetween,
        ) {
            Step.entries.forEach { step ->
                // «Aprobar» siempre se puede abrir: dice qué falta.
                StepTab(step, step == shown, step in draft.confirmed, step <= draft.step || step == Step.APPROVE) { onStep(step) }
            }
        }
    }
    HorizontalDivider(color = LocalPalette.current.line)
}

@Composable
private fun StepTab(step: Step, selected: Boolean, done: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val view = remember { BringIntoViewRequester() }
    val doneText = stringResource(R.string.step_done)
    LaunchedEffect(selected) { if (selected) view.bringIntoView() }
    Column(
        Modifier.width(IntrinsicSize.Max).bringIntoViewRequester(view).testTag("step-$step")
            .selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick).semantics { if (done) stateDescription = doneText },
    ) {
        Row(
            Modifier.heightIn(min = 46.dp).padding(horizontal = 6.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterVertically,
        ) {
            if (done) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), palette.text)
            Text(
                stringResource(step.title),
                color = if (selected) palette.primary else if (enabled) palette.text else palette.secondary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (selected) palette.primary else Color.Transparent))
    }
}

@get:StringRes
private val Step.title
    get() = when (this) {
        Step.TEXT -> R.string.step_text
        Step.LIST -> R.string.step_list
        Step.CONTAINS -> R.string.step_contains
        Step.TRACES -> R.string.step_traces
        Step.APPROVE -> R.string.step_approve
    }
