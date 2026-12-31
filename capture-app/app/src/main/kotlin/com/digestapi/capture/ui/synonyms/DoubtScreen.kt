package com.digestapi.capture.ui.synonyms

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.digestapi.capture.R
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.components.MainButton
import com.digestapi.capture.ui.components.Question
import com.digestapi.capture.ui.components.SoftButton
import com.digestapi.capture.ui.repeated.ProductPage
import com.digestapi.capture.ui.repeated.Secondary
import com.digestapi.capture.ui.review.AliasFor
import com.digestapi.capture.ui.review.AliasQuestion
import com.digestapi.capture.ui.review.PhotoPanel
import com.digestapi.capture.ui.review.answerText

/** Producto aprobado «por revisar»: mirar la foto y confirmarlo como está, o corregirlo con una versión nueva. */
@Composable
fun DoubtScreen(
    product: DoubtfulProduct,
    table: IngredientTable?,
    reviewer: String?,
    photos: PhotoStore,
    enabled: Boolean,
    onAccept: (alias: String?) -> Unit,
    onFix: () -> Unit,
    onClose: () -> Unit,
) {
    var asking by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val allergens = product.doubts.map { it.allergen }.toSet()
    val names = namesOf(allergens)
    ProductPage(
        product.version.name,
        onClose,
        actions = {
            MainButton(stringResource(R.string.known_fix), onFix, Modifier.fillMaxWidth(), enabled, R.drawable.ic_edit)
            SoftButton(stringResource(R.string.doubt_accept), { asking = true }, Modifier.fillMaxWidth(), enabled)
        },
    ) {
        PhotoPanel(product.version.photos.map { DraftPhoto(it.file, CropArea.FULL) }, photos, Modifier)
        Text(stringResource(R.string.doubt_title, names), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        product.doubts.groupBy { it.synonym }.forEach { (synonym, doubts) ->
            val known = table?.ingredient(synonym.ingredientId)?.name ?: synonym.ingredientId
            Text(
                stringResource(R.string.doubt_reason, synonym.originalName, known, namesOf(doubts.map { it.allergen }.toSet())),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Text(stringResource(R.string.doubt_marked, answerText(product.version.contains)), style = MaterialTheme.typography.bodyLarge)
        Secondary(stringResource(R.string.doubt_hint))
    }
    if (asking) {
        Question(
            pluralStringResource(R.plurals.unmarked_title, allergens.size, names.replaceFirstChar { it.uppercase() }),
            stringResource(R.string.unmarked_detail),
            stringResource(R.string.unmarked_yes),
            onYes = {
                asking = false
                if (reviewer == null) naming = true else onAccept(null)
            },
            onNo = { asking = false },
            onDismiss = { asking = false },
        )
    }
    if (naming) {
        AliasQuestion("", AliasFor.CHANGE, { naming = false }) {
            naming = false
            onAccept(it)
        }
    }
}
