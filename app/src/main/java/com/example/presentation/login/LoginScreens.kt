package com.example.presentation.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AuthState
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@Composable
fun LoginApiCredentialsScreen(
    onNavigateToPhone: () -> Unit,
    onNavigateToHome: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val apiId by viewModel.apiIdInput.collectAsStateWithLifecycle()
    val apiHash by viewModel.apiHashInput.collectAsStateWithLifecycle()
    val credentialsError by viewModel.credentialsError.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()

    LaunchedEffect(authState) {
        if (authState is AuthState.Ready) {
            onNavigateToHome()
        }
    }

    LoginScaffold(
        stepLabel = "Step 1 • API Setup",
        title = "Telegram API Credentials",
        subtitle = "Enter your personal API ID and API Hash from my.telegram.org/apps. These keys stay only on your device.",
        authState = authState
    ) {
        Text(
            text = "API ID",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        NeumorphicTextField(
            value = apiId,
            onValueChange = viewModel::onApiIdChange,
            placeholder = "e.g. 12345678",
            leadingIcon = Icons.Filled.Tag,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.testTag("api_id_input")
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "API Hash",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        NeumorphicTextField(
            value = apiHash,
            onValueChange = viewModel::onApiHashChange,
            placeholder = "32-character hex API hash",
            leadingIcon = Icons.Filled.Key,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { viewModel.saveApiCredentials(onNavigateToPhone) }
            ),
            modifier = Modifier.testTag("api_hash_input")
        )

        if (!credentialsError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = credentialsError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = TeledruvwPalette.ErrorCoral,
                modifier = Modifier.testTag("api_credentials_error")
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        NeumorphicButton(
            onClick = { viewModel.saveApiCredentials(onNavigateToPhone) },
            enabled = apiId.isNotBlank() && apiHash.isNotBlank() && !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_api_credentials_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text("Save & Continue", color = Color.White)
            }
        }
    }
}

@Composable
fun LoginPhoneScreen(
    onNavigateToApiCredentials: () -> Unit,
    onNavigateToCode: () -> Unit,
    onNavigateToPassword: () -> Unit,
    onNavigateToHome: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val phone by viewModel.phoneInput.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()

    LaunchedEffect(authState) {
        when (authState) {
            is AuthState.MissingApiCredentials -> onNavigateToApiCredentials()
            is AuthState.WaitingCode -> onNavigateToCode()
            is AuthState.WaitingPassword -> onNavigateToPassword()
            is AuthState.Ready -> onNavigateToHome()
            else -> Unit
        }
    }

    LoginScaffold(
        stepLabel = "Step 2 • Phone Number",
        title = "Sign in to Telegram",
        subtitle = "Connect your personal Telegram account to turn groups, channels, and Saved Messages into cloud folders.",
        authState = authState,
        hasCachedAccount = accounts.any { it.tdlibUserId > 0L },
        onEnterOffline = onNavigateToHome
    ) {
        NeumorphicTextField(
            value = phone,
            onValueChange = viewModel::onPhoneChange,
            placeholder = "+1 555 010 2020",
            leadingIcon = Icons.Filled.Phone,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { viewModel.submitPhone() }),
            modifier = Modifier.testTag("phone_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        NeumorphicButton(
            onClick = viewModel::submitPhone,
            enabled = phone.isNotBlank() && !isSubmitting && authState is AuthState.WaitingPhoneNumber,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("send_code_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text("Send Verification Code", color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
            onClick = onNavigateToApiCredentials,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag("edit_api_credentials_button")
        ) {
            Text("Edit API ID / API Hash")
        }
    }
}

@Composable
fun LoginCodeScreen(
    onBack: () -> Unit,
    onNavigateToPassword: () -> Unit,
    onNavigateToHome: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val code by viewModel.codeInput.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()

    LaunchedEffect(authState) {
        when (authState) {
            is AuthState.WaitingPassword -> onNavigateToPassword()
            is AuthState.Ready -> onNavigateToHome()
            else -> Unit
        }
    }

    val waitCode = authState as? AuthState.WaitingCode
    LoginScaffold(
        stepLabel = "Step 3 • OTP Code",
        title = "Enter OTP Code",
        subtitle = "We sent a ${waitCode?.codeLength ?: 5}-digit code via ${waitCode?.nextTypeLabel ?: "Telegram"} to ${waitCode?.phoneNumber.orEmpty()}.",
        authState = authState,
        onBack = onBack
    ) {
        NeumorphicTextField(
            value = code,
            onValueChange = viewModel::onCodeChange,
            placeholder = "Verification code",
            leadingIcon = Icons.Filled.Sms,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { viewModel.submitCode() }),
            modifier = Modifier.testTag("otp_code_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        NeumorphicButton(
            onClick = viewModel::submitCode,
            enabled = code.length >= 4 && !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_code_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text("Verify Code", color = Color.White)
            }
        }
    }
}

@Composable
fun LoginPasswordScreen(
    onBack: () -> Unit,
    onNavigateToHome: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val password by viewModel.passwordInput.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    var showPassword by remember { mutableStateOf(false) }

    LaunchedEffect(authState) {
        if (authState is AuthState.Ready) {
            onNavigateToHome()
        }
    }

    val hint = (authState as? AuthState.WaitingPassword)?.passwordHint.orEmpty()
    LoginScaffold(
        stepLabel = "Step 4 • 2FA Password",
        title = "Two-Step Verification",
        subtitle = if (hint.isNotBlank()) "Enter your Telegram 2FA cloud password. Hint: $hint"
        else "Enter your Telegram two-factor authentication password.",
        authState = authState,
        onBack = onBack
    ) {
        NeumorphicTextField(
            value = password,
            onValueChange = viewModel::onPasswordChange,
            placeholder = "2FA Password",
            leadingIcon = Icons.Filled.Lock,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingContent = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password"
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { viewModel.submitPassword() }),
            modifier = Modifier.testTag("password_2fa_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        NeumorphicButton(
            onClick = viewModel::submitPassword,
            enabled = password.isNotEmpty() && !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_password_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text("Unlock Cloud Vault", color = Color.White)
            }
        }
    }
}

@Composable
private fun LoginScaffold(
    stepLabel: String,
    title: String,
    subtitle: String,
    authState: AuthState,
    onBack: (() -> Unit)? = null,
    hasCachedAccount: Boolean = false,
    onEnterOffline: (() -> Unit)? = null,
    formContent: @Composable ColumnScope.() -> Unit
) {
    val neu = LocalNeumorphicColors.current
    WaterBackground(intensity = 1.15f) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
            ) {
                if (onBack != null) {
                    NeumorphicIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        modifier = Modifier.testTag("login_back_button")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Image(
                    painter = painterResource(id = R.drawable.img_water_cloud_hero),
                    contentDescription = "Teledruvw Cloud Illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(24.dp))
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = neu.waterPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(22.dp))

                NeumorphicCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        formContent()
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                when (authState) {
                    AuthState.MissingApiCredentials -> {
                        NeumorphicCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = neu.waterPrimary
                                )
                                Text(
                                    text = "How to get keys: Sign in at my.telegram.org/apps, open API development tools, and copy your App api_id and App api_hash.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    is AuthState.Error -> {
                        NeumorphicCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = TeledruvwPalette.ErrorCoral
                                )
                                Text(
                                    text = authState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TeledruvwPalette.ErrorCoral,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    else -> Unit
                }

                if (hasCachedAccount && onEnterOffline != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = onEnterOffline,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Open Cached Offline Vault")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Personal use only. Sessions and API keys stay locally on your device via TDLib, DataStore, and SQLCipher.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
