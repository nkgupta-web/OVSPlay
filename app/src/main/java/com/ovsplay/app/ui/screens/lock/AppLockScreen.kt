package com.ovsplay.app.ui.screens.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.ovsplay.app.core.security.AppLockManager
import kotlinx.coroutines.delay

private const val PRIVATE_PIN_LENGTH = 4

@Composable
fun PrivateFolderPinScreen(
    title: String = "Private Folder",
    biometricEnabled: Boolean,
    lockoutUntilEpochMs: Long = 0L,
    onVerifyPin: (String) -> Boolean,
    onBiometricSuccess: () -> Unit,
    onForgotPinAuthenticated: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricSupported = remember(context) { AppLockManager.canAuthenticateBiometric(context) }
    val showBiometric = biometricEnabled && biometricSupported && activity != null

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var remainingLockoutSec by remember(lockoutUntilEpochMs) {
        mutableLongStateOf(((lockoutUntilEpochMs - System.currentTimeMillis()).coerceAtLeast(0L) + 999L) / 1000L)
    }
    val isLockedOut = remainingLockoutSec > 0L

    LaunchedEffect(lockoutUntilEpochMs) {
        while (true) {
            val remainingMs = lockoutUntilEpochMs - System.currentTimeMillis()
            if (remainingMs <= 0L) {
                remainingLockoutSec = 0L
                break
            }
            remainingLockoutSec = (remainingMs + 999L) / 1000L
            delay(1_000L)
        }
    }

    BackHandler(onBack = onDismiss)

    fun launchBiometric() {
        if (isLockedOut) return
        val host = activity ?: return
        AppLockManager.showBiometricPrompt(
            activity = host,
            title = title,
            subtitle = "Use fingerprint to unlock",
            onSuccess = onBiometricSuccess,
            onFailureOrCancel = {}
        )
    }

    fun launchForgotPinRecovery() {
        val host = activity
        if (host == null) {
            errorMessage = "Device authentication unavailable."
            return
        }
        AppLockManager.showDeviceCredentialPrompt(
            activity = host,
            title = "Reset Vault PIN",
            subtitle = "Authenticate with your device screen lock to set a new Vault PIN",
            onSuccess = onForgotPinAuthenticated,
            onFailureOrUnavailable = { msg ->
                if (!msg.isNullOrBlank()) {
                    errorMessage = msg
                }
            }
        )
    }

    LaunchedEffect(showBiometric, isLockedOut) {
        if (showBiometric && !isLockedOut) {
            launchBiometric()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            val statusText = when {
                isLockedOut -> "Too many attempts. Try again in ${remainingLockoutSec}s"
                errorMessage != null -> errorMessage!!
                else -> "Enter 4-digit PIN"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isLockedOut || errorMessage != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            PinDotIndicatorRow(
                length = PRIVATE_PIN_LENGTH,
                filledCount = enteredPin.length
            )

            Spacer(modifier = Modifier.height(30.dp))

            NumericPinPad(
                enabled = !isLockedOut,
                onDigit = { digit ->
                    if (!isLockedOut && enteredPin.length < PRIVATE_PIN_LENGTH) {
                        errorMessage = null
                        enteredPin += digit
                        if (enteredPin.length == PRIVATE_PIN_LENGTH) {
                            if (onVerifyPin(enteredPin)) {
                                enteredPin = ""
                            } else {
                                errorMessage = "Incorrect PIN"
                                enteredPin = ""
                            }
                        }
                    }
                },
                onBackspace = {
                    if (!isLockedOut && enteredPin.isNotEmpty()) {
                        errorMessage = null
                        enteredPin = enteredPin.dropLast(1)
                    }
                }
            )

            if (showBiometric) {
                Spacer(modifier = Modifier.height(22.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (isLockedOut) 0.06f else 0.14f),
                    modifier = Modifier
                        .alpha(if (isLockedOut) 0.45f else 1f)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = !isLockedOut, onClick = ::launchBiometric)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = "Unlock with fingerprint",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Fingerprint",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = ::launchForgotPinRecovery) {
                Text(
                    text = "Forgot PIN?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun PrivatePinSetupScreen(
    isChangePin: Boolean = false,
    initialBiometricEnabled: Boolean = true,
    showBiometricToggle: Boolean = true,
    titleOverride: String? = null,
    onDismiss: () -> Unit,
    onPinConfirmed: (pin: String, enableBiometric: Boolean?) -> Unit
) {
    val context = LocalContext.current
    val biometricSupported = remember(context) { AppLockManager.canAuthenticateBiometric(context) }

    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var isConfirmStep by remember { mutableStateOf(false) }
    var enableBiometric by remember(initialBiometricEnabled, biometricSupported) {
        mutableStateOf(biometricSupported && initialBiometricEnabled)
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onDismiss)

    val activeValue = if (isConfirmStep) confirmPin else firstPin

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        IconButton(
            onClick = {
                if (isConfirmStep) {
                    isConfirmStep = false
                    confirmPin = ""
                    firstPin = ""
                    errorMessage = null
                } else {
                    onDismiss()
                }
            },
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when {
                    isConfirmStep -> "Confirm 4-digit PIN"
                    titleOverride != null -> titleOverride
                    isChangePin -> "New 4-digit PIN"
                    else -> "Set 4-digit PIN"
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = errorMessage ?: if (isConfirmStep) "Re-enter PIN to confirm" else "Create a PIN for Private Folder",
                style = MaterialTheme.typography.bodyMedium,
                color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            PinDotIndicatorRow(
                length = PRIVATE_PIN_LENGTH,
                filledCount = activeValue.length
            )

            Spacer(modifier = Modifier.height(30.dp))

            NumericPinPad(
                onDigit = { digit ->
                    errorMessage = null
                    if (!isConfirmStep) {
                        if (firstPin.length < PRIVATE_PIN_LENGTH) {
                            firstPin += digit
                            if (firstPin.length == PRIVATE_PIN_LENGTH) {
                                isConfirmStep = true
                            }
                        }
                    } else {
                        if (confirmPin.length < PRIVATE_PIN_LENGTH) {
                            confirmPin += digit
                            if (confirmPin.length == PRIVATE_PIN_LENGTH) {
                                if (confirmPin == firstPin) {
                                    onPinConfirmed(
                                        firstPin,
                                        if (showBiometricToggle && biometricSupported) enableBiometric else null
                                    )
                                } else {
                                    errorMessage = "PINs do not match"
                                    confirmPin = ""
                                }
                            }
                        }
                    }
                },
                onBackspace = {
                    errorMessage = null
                    if (isConfirmStep) {
                        confirmPin = confirmPin.dropLast(1)
                    } else {
                        firstPin = firstPin.dropLast(1)
                    }
                }
            )

            if (showBiometricToggle && biometricSupported) {
                Spacer(modifier = Modifier.height(22.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (enableBiometric) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { enableBiometric = !enableBiometric }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = "Toggle fingerprint unlock",
                            tint = if (enableBiometric) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (enableBiometric) "Fingerprint Unlock: ON" else "Fingerprint Unlock: OFF",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (enableBiometric) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PinDotIndicatorRow(
    length: Int,
    filledCount: Int
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until length) {
            val filled = i < filledCount
            Box(
                modifier = Modifier
                    .size(if (filled) 14.dp else 12.dp)
                    .clip(CircleShape)
                    .background(
                        if (filled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline
                    )
            )
        }
    }
}

@Composable
private fun NumericPinPad(
    enabled: Boolean = true,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )
    Column(
        modifier = Modifier.alpha(if (enabled) 1f else 0.42f),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        rows.forEach { rowDigits ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                rowDigits.forEach { digit ->
                    KeypadCircleButton(label = digit, enabled = enabled) { onDigit(digit) }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(68.dp))
            KeypadCircleButton(label = "0", enabled = enabled) { onDigit("0") }
            KeypadIconButton(
                icon = Icons.AutoMirrored.Rounded.Backspace,
                contentDescription = "Delete digit",
                enabled = enabled,
                onClick = onBackspace
            )
        }
    }
}

@Composable
private fun KeypadCircleButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun KeypadIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
