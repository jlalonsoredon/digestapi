package com.digestapi.capture.ui.synonyms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digestapi.capture.R
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.NewIngredient
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.theme.LocalPalette

/** Lo que no se reconoce en lo aprobado y los sinónimos guardados. */
@Composable
fun IngredientsScreen(model: SynonymModel, table: IngredientTable?, onFind: (String) -> Unit, onClose: () -> Unit) {
    val news by model.newIngredients.collectAsStateWithLifecycle()
    val synonyms by model.synonyms.collectAsStateWithLifecycle()
    var undoing by remember { mutableStateOf<Synonym?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.ingredients), onClose)
        val unknown = news
        val saved = synonyms
        if (unknown == null || saved == null || table == null) {
            Text(stringResource(R.string.loading), Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Title(stringResource(R.string.ingredients_new)) }
            item { Secondary(stringResource(if (unknown.isEmpty()) R.string.ingredients_new_none else R.string.ingredients_new_hint)) }
            items(unknown) { NewRow(it) { onFind(it.name) } }
            item { Title(stringResource(R.string.ingredients_synonyms), Modifier.padding(top = 16.dp)) }
            if (saved.isEmpty()) item { Secondary(stringResource(R.string.ingredients_synonyms_none)) }
            items(saved, { it.name }) { SynonymRow(it, table) { undoing = it } }
        }
    }
    undoing?.let { synonym ->
        Question(
            stringResource(R.string.synonym_undo_title, synonym.originalName),
            stringResource(R.string.synonym_undo_detail),
            stringResource(R.string.synonym_undo),
            onYes = {
                undoing = null
                model.undo(synonym.name)
            },
            onNo = { undoing = null },
            onDismiss = { undoing = null },
        )
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun NewRow(ingredient: NewIngredient, onFind: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.warning)
            .clickable(onClickLabel = stringResource(R.string.synonym_search), role = Role.Button, onClick = onFind)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_help), null, Modifier.size(20.dp), LocalPalette.current.text)
        Column(Modifier.weight(1f)) {
            Text(ingredient.name.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyLarge)
            Text(ingredient.products.joinToString(", ") { it.versions.last().name }, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(24.dp), LocalPalette.current.text)
    }
}

@Composable
private fun SynonymRow(synonym: Synonym, table: IngredientTable, onUndo: () -> Unit) {
    val ingredient = table.ingredient(synonym.ingredientId)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.card).padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(synonym.originalName, style = MaterialTheme.typography.bodyLarge)
            Secondary(if (ingredient == null) stringResource(R.string.synonym_gone) else stringResource(R.string.synonym_of, ingredient.name))
            if (ingredient != null && ingredient.allergens.isNotEmpty()) Secondary(stringResource(R.string.synonym_brings, namesOf(ingredient.allergens)))
        }
        IconAction(R.drawable.ic_delete, stringResource(R.string.synonym_undo_name, synonym.originalName), onUndo)
    }
}
