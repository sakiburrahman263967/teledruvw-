package com.example.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.presentation.ui.theme.LocalNeumorphicColors

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val neu = LocalNeumorphicColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = neu.base,
        title = {
            Text(
                text = "About Teledruvw",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelLarge,
                    color = neu.waterPrimary
                )
                Text(
                    text = "Teledruvw is a personal cloud storage client built on top of Telegram's official TDLib MTProto library. All sessions and files communicate directly with Telegram servers — no third-party servers, no analytics, and no tracking.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Personal use only. Not for bulk commercial storage. Telegram ToS applies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it")
            }
        }
    )
}
