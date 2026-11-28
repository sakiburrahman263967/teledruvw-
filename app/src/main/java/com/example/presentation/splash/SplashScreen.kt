package com.example.presentation.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Account
import com.example.domain.model.AuthState
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@Composable
fun SplashScreen(
    authState: AuthState,
    currentAccount: Account?,
    onNavigateToHome: () -> Unit,
    onNavigateToApiCredentials: () -> Unit,
    onNavigateToPhoneLogin: () -> Unit,
    onNavigateToCode: () -> Unit,
    onNavigateToPassword: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val scale = remember { Animatable(0.85f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        scale.animateTo(1f, animationSpec = tween(550, easing = FastOutSlowInEasing))
        alpha.animateTo(1f, animationSpec = tween(450))
    }

    // Wait for the first definitive UpdateAuthorizationState from TDLib instead of timing out prematurely.
    LaunchedEffect(authState) {
        when (authState) {
            AuthState.Initializing -> Unit
            is AuthState.Ready -> onNavigateToHome()
            is AuthState.WaitingCode -> onNavigateToCode()
            is AuthState.WaitingPassword -> onNavigateToPassword()
            is AuthState.MissingApiCredentials -> onNavigateToApiCredentials()
            is AuthState.WaitingPhoneNumber -> onNavigateToPhoneLogin()
            AuthState.LoggedOut -> onNavigateToPhoneLogin()
            is AuthState.Error -> Unit
        }
    }

    WaterBackground(intensity = 1.25f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .scale(scale.value)
                    .alpha(alpha.value)
            ) {
                NeumorphicCard(cornerRadius = 32.dp) {
                    Image(
                        painter = painterResource(id = R.drawable.img_launcher_foreground),
                        contentDescription = "Teledruvw Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "Teledruvw",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Your personal Telegram cloud vault",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(28.dp))

                if (authState is AuthState.Error) {
                    Text(
                        text = authState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = TeledruvwPalette.ErrorCoral,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (currentAccount != null && currentAccount.tdlibUserId > 0L) {
                        NeumorphicButton(
                            onClick = onNavigateToHome,
                            modifier = Modifier.testTag("splash_offline_vault_button")
                        ) {
                            Text("Open Cached Vault", color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    TextButton(onClick = onNavigateToPhoneLogin) {
                        Text("Continue to Sign In")
                    }
                } else {
                    CircularProgressIndicator(
                        color = neu.waterPrimary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}
