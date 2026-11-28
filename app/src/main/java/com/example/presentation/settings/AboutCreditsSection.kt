package com.example.presentation.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.components.neumorphicRaised
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.AppLinks

private data class DeveloperLinkItem(
    @DrawableRes val iconRes: Int,
    @StringRes val labelRes: Int,
    @StringRes val contentDescRes: Int,
    val url: String,
    val testTag: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutCreditsCard(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val neu = LocalNeumorphicColors.current
    val accentTint = if (neu.isDark) neu.waterAccent else neu.waterPrimary
    val versionName = remember(context) { readAppVersionName(context) }
    val linkOpenError = stringResource(R.string.credits_link_open_error)

    val links = remember {
        listOf(
            DeveloperLinkItem(
                iconRes = R.drawable.ic_portfolio,
                labelRes = R.string.credits_label_portfolio,
                contentDescRes = R.string.credits_cd_portfolio,
                url = AppLinks.PORTFOLIO_URL,
                testTag = "credits_btn_portfolio"
            ),
            DeveloperLinkItem(
                iconRes = R.drawable.ic_github,
                labelRes = R.string.credits_label_github,
                contentDescRes = R.string.credits_cd_github,
                url = AppLinks.GITHUB_URL,
                testTag = "credits_btn_github"
            ),
            DeveloperLinkItem(
                iconRes = R.drawable.ic_linkedin,
                labelRes = R.string.credits_label_linkedin,
                contentDescRes = R.string.credits_cd_linkedin,
                url = AppLinks.LINKEDIN_URL,
                testTag = "credits_btn_linkedin"
            ),
            DeveloperLinkItem(
                iconRes = R.drawable.ic_instagram,
                labelRes = R.string.credits_label_instagram,
                contentDescRes = R.string.credits_cd_instagram,
                url = AppLinks.INSTAGRAM_URL,
                testTag = "credits_btn_instagram"
            ),
            DeveloperLinkItem(
                iconRes = R.drawable.ic_facebook,
                labelRes = R.string.credits_label_facebook,
                contentDescRes = R.string.credits_cd_facebook,
                url = AppLinks.FACEBOOK_URL,
                testTag = "credits_btn_facebook"
            )
        ).filter { it.url.isNotBlank() }
    }

    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("about_credits_card"),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.credits_section_header).uppercase(),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accentTint,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.credits_developer_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.credits_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.credits_version_format, versionName),
                    style = MaterialTheme.typography.labelMedium,
                    color = accentTint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("credits_version_text")
                )
            }

            SettingsDivider()

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                links.forEach { item ->
                    DeveloperSocialButton(
                        item = item,
                        iconTint = accentTint,
                        onClick = {
                            openExternalLink(
                                context = context,
                                url = item.url,
                                onError = { onShowMessage(linkOpenError) }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DeveloperSocialButton(
    item: DeveloperLinkItem,
    iconTint: Color,
    onClick: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val shadowOffset by animateDpAsState(
        targetValue = if (isPressed) 1.dp else 4.dp,
        animationSpec = tween(140),
        label = "social_button_elevation"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(52.dp)
                .then(
                    if (isPressed) {
                        Modifier.neumorphicPressed(
                            cornerRadius = 26.dp,
                            backgroundColor = neu.waterPrimary.copy(alpha = 0.14f)
                        )
                    } else {
                        Modifier.neumorphicRaised(
                            cornerRadius = 26.dp,
                            shadowOffset = shadowOffset,
                            blurRadius = shadowOffset * 2f
                        )
                    }
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                )
                .testTag(item.testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = item.iconRes),
                contentDescription = stringResource(item.contentDescRes),
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = stringResource(item.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

private fun readAppVersionName(context: Context): String {
    val pmVersion = runCatching {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        packageInfo.versionName
    }.getOrNull()
    return pmVersion?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
}

private fun openExternalLink(
    context: Context,
    url: String,
    onError: () -> Unit
) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        onError()
    }
}
