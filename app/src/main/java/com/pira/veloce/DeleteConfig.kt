/**
 * Delete-this-config button for the pencil edit dialogs (manual,
 * VPN, Aether and Psiphon profiles), with a confirmation dialog.
 */
package com.pira.veloce

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Delete button with confirmation, for the edit dialogs. */
@Composable
fun DeleteConfigButton(name: String, enabled: Boolean, delete: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { confirming = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).height(52.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Coral),
    ) {
        Icon(
            Icons.Outlined.DeleteOutline,
            null,
            tint = Coral,
            modifier = Modifier.size(20.dp).padding(end = 4.dp),
        )
        Text(tr(LocalLang.current, "Delete this config"), color = Coral)
    }
    if (confirming)
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(tr(LocalLang.current, "Delete this config?")) },
            text = {
                Text(
                    name + "\n\n" +
                        tr(
                            LocalLang.current,
                            "This removes the config from this device. If it belongs to a subscription, the next refresh may add it back.",
                        )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        delete()
                    }
                ) {
                    Text(tr(LocalLang.current, "Delete"), color = Coral)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
            },
        )
}
