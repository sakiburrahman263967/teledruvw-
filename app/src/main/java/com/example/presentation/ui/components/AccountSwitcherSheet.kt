package com.example.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.Account
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    accounts: List<Account>,
    onSelectAccount: (Long) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = neu.base
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Telegram Accounts",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Each account keeps an isolated cloud folder list, cache, and transfer queue.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            accounts.forEach { account ->
                NeumorphicCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_item_${account.id}"),
                    selected = account.isCurrent,
                    onClick = { onSelectAccount(account.id) },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(neu.waterPrimary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                tint = neu.waterPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account.name.ifBlank { "Telegram Account" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = account.phone.ifBlank { "Pending sign-in" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (account.isCurrent) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Active account",
                                tint = neu.waterPrimary
                            )
                        }
                        IconButton(
                            onClick = { onRemoveAccount(account.id) },
                            modifier = Modifier.testTag("remove_account_${account.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Log out and remove account",
                                tint = TeledruvwPalette.ErrorCoral
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            NeumorphicButton(
                onClick = onAddAccount,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_account_button")
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Telegram Account", color = Color.White)
            }
        }
    }
}
