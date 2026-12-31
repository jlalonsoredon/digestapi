package com.digestapi.capture.ui.review

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.digestapi.capture.R
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.ui.components.Badge
import com.digestapi.capture.ui.components.IconAction
import com.digestapi.capture.ui.components.TopBar
import com.digestapi.capture.ui.components.rememberCrop
import com.digestapi.capture.ui.theme.LocalPalette

/** Recortes del producto. Se desplazan hacia abajo y, con varios, se pasa de uno a otro. */
@Composable
internal fun PhotoPanel(list: List<DraftPhoto>, photos: PhotoStore, modifier: Modifier) {
    val pager = rememberPagerState { list.size }
    var enlarged by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(20.dp))) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            list.getOrNull(page)?.let { photo ->
                val image by rememberCrop(photos, photo.file, photo.crop)
                Box(Modifier.fillMaxSize().background(LocalPalette.current.label).verticalScroll(rememberScrollState())) {
                    image?.let { Image(it, stringResource(R.string.photo_number, page + 1), Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                }
            }
        }
        if (list.size > 1) {
            Badge(
                R.drawable.ic_photos, stringResource(R.string.photo_of, pager.currentPage + 1, list.size), warning = false,
                Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
        }
        IconAction(
            R.drawable.ic_zoom, stringResource(R.string.photo_enlarge), { enlarged = true },
            Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(CircleShape).background(LocalPalette.current.card),
        )
    }
    val photo = list.getOrNull(pager.currentPage)
    if (enlarged && photo != null) EnlargedPhoto(photo, pager.currentPage + 1, photos) { enlarged = false }
}

@Composable
private fun EnlargedPhoto(photo: DraftPhoto, number: Int, photos: PhotoStore, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        val image by rememberCrop(photos, photo.file, photo.crop, DETAIL_SIDE)
        var scale by remember { mutableFloatStateOf(1f) }
        fun zoom(by: Float) {
            scale = (scale * by).coerceIn(1f, MAX_SCALE)
        }
        Column(Modifier.fillMaxSize().background(LocalPalette.current.background)) {
            TopBar(stringResource(R.string.photo_number, number), onClose)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val width = maxWidth * scale
                Box(
                    Modifier.fillMaxSize().transformable(rememberTransformableState { _, zoom, _, _ -> zoom(zoom) }, canPan = { false })
                        .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                ) {
                    image?.let { Image(it, null, Modifier.width(width), contentScale = ContentScale.FillWidth) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
                IconAction(R.drawable.ic_zoom_out, stringResource(R.string.zoom_out), { zoom(1 / ZOOM_STEP) })
                IconAction(R.drawable.ic_zoom, stringResource(R.string.zoom_in), { zoom(ZOOM_STEP) })
            }
        }
    }
}

private const val DETAIL_SIDE = 2400
private const val MAX_SCALE = 5f
private const val ZOOM_STEP = 1.5f
