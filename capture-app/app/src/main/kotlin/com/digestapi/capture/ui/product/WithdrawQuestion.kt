package com.digestapi.capture.ui.product

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.digestapi.capture.R

/** Sin motivo no se puede retirar. */
@Composable
internal fun WithdrawQuestion(onDismiss: () -> Unit, onWithdraw: (reason: String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismiss,
        confirmButton = {
            TextButton({ onWithdraw(reason) }, Modifier.heightIn(min = 48.dp), enabled = reason.isNotBlank()) {
                Text(stringResource(R.string.withdraw_yes), style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge)
            }
        },
        title = { Text(stringResource(R.string.withdraw_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.withdraw_detail), style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    reason, { reason = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.withdraw_reason)) },
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
    )
}
