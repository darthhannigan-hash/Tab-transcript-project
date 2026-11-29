package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.attemptAutoSignIn
import com.example.data.onGoogleSignInClicked
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.LocalFretForgePalette
import com.example.ui.theme.ThemeSelectorBar

@Composable
fun AuthScreen(
    selectedTheme: AppThemeId,
    onSelectTheme: (AppThemeId) -> Unit,
    onAuthSuccess: () -> Unit
) {
    val p = LocalFretForgePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isCheckingSilent by remember { mutableStateOf(true) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingSilent = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingSilent = false
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                // Hero Acoustic Studio Visual
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, p.outline, RoundedCornerShape(24.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = "FretForge guitar strings studio backdrop",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        p.bg.copy(alpha = 0.90f)
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = p.primary.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, p.primaryLight.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = "FretForge icon",
                                tint = p.primaryLight,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "FretForge",
                                style = MaterialTheme.typography.displaySmall,
                                color = p.ink()
                            )
                            Text(
                                text = "SPECTRAL TUNING & ML TAB STUDIO",
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink(p.primaryLight)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                ThemeSelectorBar(
                    selectedTheme = selectedTheme,
                    onSelectTheme = onSelectTheme
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Audio Stems to Playable Tablature",
                    style = MaterialTheme.typography.headlineMedium,
                    color = p.ink()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Identify alternate guitar tunings first using harmonic spectral analysis, then transcribe polyphonic stems on-device with Spotify Basic Pitch.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = p.ink(p.inkSecondary)
                )

                Spacer(modifier = Modifier.height(18.dp))

                PipelineFeatureRow(
                    icon = Icons.Filled.Tune,
                    accent = p.tertiary,
                    title = "1. Spectral Tuning Identification",
                    subtitle = "4096-pt FFT + Harmonic Product Spectrum detects Standard E, Drop D, DADGAD, Open G, Drop C & 7-string tunings."
                )
                Spacer(modifier = Modifier.height(10.dp))
                PipelineFeatureRow(
                    icon = Icons.Filled.Memory,
                    accent = p.primaryLight,
                    title = "2. On-Device Basic Pitch ML",
                    subtitle = "Runs Spotify's open-source nmp.tflite model with pitch-bend contours & harmonic verification."
                )
                Spacer(modifier = Modifier.height(10.dp))
                PipelineFeatureRow(
                    icon = Icons.Filled.MusicNote,
                    accent = p.secondary,
                    title = "3. Acoustic Clean & Electric Amp Playback",
                    subtitle = "Karplus-Strong physical guitar synthesis with switchable dreadnought acoustic or distorted tube-amp cab tone."
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val err = errorMessage
                if (err != null) {
                    Surface(
                        color = p.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.ink(p.onErrorContainer),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        errorMessage = null
                        isSigningIn = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isSigningIn = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isSigningIn = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isSigningIn = false
                            }
                        )
                    },
                    enabled = !isSigningIn && !isCheckingSilent,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.primary,
                        contentColor = p.onPrimary
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .border(1.dp, p.primaryLight.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .testTag("google_sign_in_button")
                ) {
                    if (isSigningIn || isCheckingSilent) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = p.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isCheckingSilent) "Checking session..." else "Signing in...",
                            style = MaterialTheme.typography.labelLarge,
                            color = p.ink(p.onPrimary),
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.labelLarge,
                            color = p.ink(p.onPrimary),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Syncs your transcribed tablatures securely to Cloud Firestore",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.ink(p.inkSecondary)
                )
            }
        }
    }
}

@Composable
private fun PipelineFeatureRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String
) {
    val p = LocalFretForgePalette.current
    Surface(
        color = p.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = p.ink()
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = p.ink(p.inkSecondary)
                )
            }
        }
    }
}
