package com.example.presentation.contacts

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.model.Contact
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.neumorphicRaised
import com.example.presentation.ui.components.rippleWater
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.VCardHelper

@Composable
fun ContactDetailDialog(
    contact: Contact,
    onDismiss: () -> Unit,
    onToggleFavorite: (Contact) -> Unit,
    onOpenChat: (Contact) -> Unit,
    onEdit: (Contact) -> Unit,
    onDelete: (Contact) -> Unit,
    onActionError: (String) -> Unit
) {
    val context = LocalContext.current
    val neu = LocalNeumorphicColors.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NeumorphicCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeumorphicIconButton(
                        icon = if (contact.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.contacts_cd_star),
                        tint = if (contact.isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                        active = contact.isFavorite,
                        onClick = { onToggleFavorite(contact) },
                        modifier = Modifier.testTag("contact_detail_star_button")
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.common_close),
                        onClick = onDismiss,
                        modifier = Modifier.testTag("contact_detail_close_button")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = contact.initial,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = contact.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = contact.phone,
                    style = MaterialTheme.typography.titleMedium,
                    color = neu.waterPrimary
                )

                Spacer(modifier = Modifier.height(16.dp))

                NeumorphicButton(
                    onClick = { onOpenChat(contact) },
                    accent = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_action_chat")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Chat on Telegram", color = Color.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Call, SMS, WhatsApp, Telegram quick action grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        icon = Icons.Filled.Call,
                        label = stringResource(R.string.contacts_action_call),
                        accent = Color(0xFF1E9E89),
                        onClick = {
                            launchSafe(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(contact.phone)}"))) {
                                onActionError("No dialer app available")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_action_call")
                    )
                    QuickActionTile(
                        icon = Icons.Filled.Sms,
                        label = stringResource(R.string.contacts_action_sms),
                        accent = neu.waterPrimary,
                        onClick = {
                            launchSafe(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(contact.phone)}"))) {
                                onActionError("No SMS app available")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_action_sms")
                    )
                    QuickActionTile(
                        icon = Icons.AutoMirrored.Filled.Chat,
                        label = stringResource(R.string.contacts_action_whatsapp),
                        accent = Color(0xFF25D366),
                        onClick = {
                            val url = VCardHelper.buildWhatsAppUrl(contact.phone)
                            launchSafe(context, Intent(Intent.ACTION_VIEW, Uri.parse(url))) {
                                onActionError("Could not open WhatsApp")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_action_whatsapp")
                    )
                    QuickActionTile(
                        icon = Icons.AutoMirrored.Filled.Send,
                        label = stringResource(R.string.contacts_action_telegram),
                        accent = Color(0xFF26A5E4),
                        onClick = {
                            val url = VCardHelper.buildTelegramUrl(contact.phone)
                            launchSafe(context, Intent(Intent.ACTION_VIEW, Uri.parse(url))) {
                                onActionError("Could not open Telegram")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_action_telegram")
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (contact.email.isNotBlank()) {
                        DetailInfoRow(icon = Icons.Filled.Email, label = "Email", value = contact.email)
                    }
                    if (contact.address.isNotBlank()) {
                        DetailInfoRow(icon = Icons.Filled.LocationOn, label = "Address", value = contact.address)
                    }
                    if (contact.note.isNotBlank()) {
                        DetailInfoRow(icon = Icons.Filled.Note, label = "Note", value = contact.note)
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NeumorphicButton(
                        onClick = { onEdit(contact) },
                        accent = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_detail_edit_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.contacts_edit))
                    }
                    NeumorphicButton(
                        onClick = { onDelete(contact) },
                        accent = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_detail_delete_button")
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.contacts_delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 68.dp)
            .neumorphicRaised(cornerRadius = 16.dp, shadowOffset = 3.dp, blurRadius = 7.dp)
            .rippleWater(rippleColor = accent, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    val neu = LocalNeumorphicColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(neu.surfaceRecessed)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = neu.waterPrimary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ContactFormDialog(
    form: ContactFormState,
    onUpdate: ((ContactFormState) -> ContactFormState) -> Unit,
    onSave: (forceSaveDuplicate: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val isEditing = form.editingContact != null
    val neu = LocalNeumorphicColors.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NeumorphicCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (isEditing) R.string.contacts_edit_title else R.string.contacts_add_title
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.common_close),
                        onClick = onDismiss
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NeumorphicTextField(
                        value = form.name,
                        onValueChange = { valText -> onUpdate { it.copy(name = valText, nameError = null) } },
                        placeholder = stringResource(R.string.contacts_field_name),
                        leadingIcon = Icons.Filled.Person,
                        modifier = Modifier.testTag("contact_name_input")
                    )
                    form.nameError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NeumorphicTextField(
                        value = form.phone,
                        onValueChange = { valText -> onUpdate { it.copy(phone = valText, phoneError = null) } },
                        placeholder = stringResource(R.string.contacts_field_phone),
                        leadingIcon = Icons.Filled.Phone,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.testTag("contact_phone_input")
                    )
                    form.phoneError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                NeumorphicTextField(
                    value = form.email,
                    onValueChange = { valText -> onUpdate { it.copy(email = valText) } },
                    placeholder = stringResource(R.string.contacts_field_email),
                    leadingIcon = Icons.Filled.Email,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.testTag("contact_email_input")
                )

                NeumorphicTextField(
                    value = form.address,
                    onValueChange = { valText -> onUpdate { it.copy(address = valText) } },
                    placeholder = stringResource(R.string.contacts_field_address),
                    leadingIcon = Icons.Filled.LocationOn,
                    modifier = Modifier.testTag("contact_address_input")
                )

                NeumorphicTextField(
                    value = form.note,
                    onValueChange = { valText -> onUpdate { it.copy(note = valText) } },
                    placeholder = stringResource(R.string.contacts_field_note),
                    leadingIcon = Icons.Filled.Note,
                    singleLine = false,
                    modifier = Modifier.testTag("contact_note_input")
                )

                form.duplicateMatch?.let { dup ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFFFB300).copy(alpha = 0.16f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = Color(0xFFD9822B),
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.contacts_duplicate_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFFD9822B),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.contacts_duplicate_message, dup.name, dup.phone),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeumorphicIconButton(
                        icon = if (form.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.contacts_cd_star),
                        tint = if (form.isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                        active = form.isFavorite,
                        onClick = { onUpdate { it.copy(isFavorite = !it.isFavorite) } }
                    )
                    NeumorphicButton(
                        onClick = onDismiss,
                        accent = false,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    NeumorphicButton(
                        onClick = { onSave(form.duplicateMatch != null) },
                        accent = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contact_save_button")
                    ) {
                        Text(
                            text = stringResource(
                                if (form.duplicateMatch != null) R.string.contacts_save_anyway
                                else R.string.contacts_save
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Stored offline in your encrypted local database. Use Backup to Saved Messages to sync across devices.",
                    style = MaterialTheme.typography.labelSmall,
                    color = neu.waterPrimary.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
fun DeleteContactConfirmDialog(
    contact: Contact,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.contacts_delete_confirm_title)) },
        text = { Text(stringResource(R.string.contacts_delete_confirm_message, contact.name)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("contact_confirm_delete_button")
            ) {
                Text(stringResource(R.string.contacts_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

private fun launchSafe(context: Context, intent: Intent, onError: () -> Unit) {
    runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        onError()
    }
}
