package com.digestapi.capture.ui.synonyms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.Ingredient
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.ui.components.LiteralInput
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.repeated.ProductPage
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.review.joined
import com.digestapi.capture.ui.theme.LocalPalette

private const val MAX_SHOWN = 40

/** Busca de qué ingrediente de la tabla es otro nombre [name]. Solo sale lo que coincide con lo escrito. */
@Composable
fun FindIngredientScreen(name: String, table: IngredientTable?, onChoose: (Ingredient) -> Unit, onClose: () -> Unit) {
    var written by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Ingredient?>(null) }
    val found = remember(written, table) { table?.search(written).orEmpty() }
    ProductPage(
        stringResource(R.string.synonym_title),
        onClose,
        actions = { SoftButton(stringResource(R.string.synonym_leave), onClose, Modifier.fillMaxWidth()) },
    ) {
        Text(stringResource(R.string.found_quote, name), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.synonym_intro), style = MaterialTheme.typography.bodyLarge)
        LiteralInput {
            OutlinedTextField(
                written, { written = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.synonym_search)) }, singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
        }
        when {
            table == null -> Secondary(stringResource(R.string.loading))
            written.count { it.isLetterOrDigit() } < 2 -> Secondary(stringResource(R.string.synonym_search_hint))
            found.isEmpty() ->
                Text(
                    stringResource(R.string.synonym_no_match), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { found.take(MAX_SHOWN).forEach { Result(it) { chosen = it } } }
        if (found.size > MAX_SHOWN) Secondary(stringResource(R.string.synonym_more))
    }
    val ingredient = chosen
    if (ingredient != null && table != null) {
        val lost = table.lostWith(name, ingredient)
        val lines = listOfNotNull(
            if (ingredient.allergens.isEmpty()) stringResource(R.string.synonym_inherits_none)
            else stringResource(R.string.synonym_inherits, namesOf(ingredient.allergens)),
            if (lost.isEmpty()) null else stringResource(R.string.synonym_lost, namesOf(lost)),
            stringResource(R.string.synonym_for_all),
        )
        Question(
            stringResource(R.string.synonym_confirm, name, ingredient.name),
            lines.joinToString("\n\n"),
            stringResource(R.string.synonym_save),
            onYes = {
                chosen = null
                onChoose(ingredient)
            },
            onNo = { chosen = null },
            onDismiss = { chosen = null },
        )
    }
}

@Composable
private fun Result(ingredient: Ingredient, onChoose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.card)
            .clickable(role = Role.Button, onClick = onChoose).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.Center,
    ) {
        Text(ingredient.name, style = MaterialTheme.typography.bodyLarge)
        if (ingredient.allergens.isNotEmpty()) Secondary(stringResource(R.string.synonym_brings, namesOf(ingredient.allergens)))
    }
}

/** «huevo, leche y soja». */
@Composable
internal fun namesOf(allergens: Set<Allergen>) = joined(allergens.sorted().map { it.label })
