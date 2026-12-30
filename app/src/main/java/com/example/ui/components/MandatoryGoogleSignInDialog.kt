package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import com.example.data.NeliAppUpdateManager
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UserAccountEntity
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.theme.rememberNeliScreenProfile
import kotlinx.coroutines.delay

/**
 * Login & Sign-Up are now 100% optional on all devices (Phone, Tablet, and Smart TV).
 * Users enter the app immediately, allow notifications, watch channels, or pay for VIP freely
 * (with automatic local cache + Supabase sync), and may sign in anytime via the Account tab.
 */
fun requiresMandatoryGoogleSignIn(
    currentUser: UserAccountEntity?,
    isTelevision: Boolean = false
): Boolean = false

private enum class FullPageAuthStep {
    CHOOSER,
    EMAIL_FORM
}

/**
 * MovieBox-inspired Sign-Up / Login Experience styled in NeliPlay's OLED + Magenta/Cyan palette:
 * - Sign up with email (opens Email + Password sign-up flow)
 * - Continue with Google (launches Google Account picker & logs in)
 * - OR divider -> Log in (opens Email + Password login flow)
 * - User Agreement & Privacy Policy links + QR APK card
 * - Uses ONLY Google Account and Email + Password (no Phone auth).
 */
@Composable
fun MandatoryGoogleSignInDialog(
    isLoading: Boolean,
    errorMessage: String?,
    onContinueWithGoogle: () -> Unit,
    onSignInWithEmail: (emailOrUsername: String, password: String) -> Unit,
    onSignUpWithEmail: (username: String, email: String, password: String) -> Unit,
    onSignInAsGuest: (guestName: String) -> Unit = {},
    onSignInWithPhone: (phoneOrUsername: String, password: String) -> Unit = { _, _ -> },
    onSignUpWithPhone: (username: String, phoneNumber: String, password: String) -> Unit = { _, _, _ -> },
    onClearError: () -> Unit = {},
    externalAuthAction: String? = null,
    externalAuthEmailHint: String = "",
    externalAuthTick: Int = 0
) {
    val screenProfile = rememberNeliScreenProfile()
    var authStep by rememberSaveable { mutableStateOf(FullPageAuthStep.CHOOSER) }

    // Email sub-page form state
    var isEmailSignUp by rememberSaveable { mutableStateOf(true) }
    var emailUsernameInput by rememberSaveable { mutableStateOf("") }
    var emailIdentifierInput by rememberSaveable { mutableStateOf("") }
    var emailPasswordInput by rememberSaveable { mutableStateOf("") }
    var isEmailPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var activeLegalDialogTitle by rememberSaveable { mutableStateOf<String?>(null) }

    // External AI Assistant (Google Assistant, Gemini, Bixby, Siri, Alexa, ChatGPT, Claude) Sign-In/Sign-Up trigger
    androidx.compose.runtime.LaunchedEffect(externalAuthTick) {
        if (externalAuthTick > 0 && !externalAuthAction.isNullOrBlank()) {
            onClearError()
            if (externalAuthEmailHint.contains("@")) {
                emailIdentifierInput = externalAuthEmailHint.trim()
            }
            when (externalAuthAction) {
                "SIGN_IN_GOOGLE" -> {
                    authStep = FullPageAuthStep.CHOOSER
                    onContinueWithGoogle()
                }
                "SIGN_UP" -> {
                    isEmailSignUp = true
                    authStep = FullPageAuthStep.EMAIL_FORM
                }
                "SIGN_IN" -> {
                    if (externalAuthEmailHint.contains("@")) {
                        isEmailSignUp = false
                        authStep = FullPageAuthStep.EMAIL_FORM
                    } else {
                        authStep = FullPageAuthStep.CHOOSER
                    }
                }
            }
        }
    }

    // Hardware Back inside Email sub-page returns smoothly to the Auth Options page
    BackHandler(enabled = authStep != FullPageAuthStep.CHOOSER) {
        onClearError()
        authStep = FullPageAuthStep.CHOOSER
    }

    if (activeLegalDialogTitle != null) {
        val isPrivacy = activeLegalDialogTitle == "Privacy Policy"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { activeLegalDialogTitle = null },
            containerColor = Color(0xFF16161E),
            title = {
                Text(
                    text = activeLegalDialogTitle ?: "Legal Notice",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = if (isPrivacy) {
                        "NeliPlay protects your account details and syncs only your display name, email, watchlist, and playback progress securely so you can continue watching across devices. Support: support@nelitv.online."
                    } else {
                        "By using NeliPlay, you agree to stream free movies, series, and live broadcasts responsibly for personal entertainment in compliance with local age and copyright rules. Support: support@nelitv.online."
                    },
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { activeLegalDialogTitle = null }) {
                    Text("Close", color = NeliGenreCyan, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF06091A),
                        Color(0xFF0E1028),
                        Color(0xFF170B2A),
                        Color(0xFF070A18)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("mandatory_google_signin_dialog")
    ) {
        // Subtle ambient neon glow accents
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(220.dp)
                .background(
                    Brush.radialGradient(
                        listOf(NeliMagenta.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(240.dp)
                .background(
                    Brush.radialGradient(
                        listOf(NeliGenreCyan.copy(alpha = 0.16f), Color.Transparent)
                    )
                )
        )

        AnimatedContent(
            targetState = authStep,
            transitionSpec = {
                if (targetState != FullPageAuthStep.CHOOSER) {
                    (slideInHorizontally { it / 2 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 2 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 3 } + fadeOut())
                }
            },
            label = "full_page_auth_step"
        ) { currentStep ->
            when (currentStep) {
                FullPageAuthStep.CHOOSER -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = if (screenProfile.isSmallPhone) 18.dp else 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 440.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Top NeliPlay Brand Logo
                            NeliAuthBrandHeader(isSmallPhone = screenProfile.isSmallPhone)

                            // MovieBox-Inspired Dark Bottom-Sheet Style Card in NeliPlay Theme
                            Surface(
                                color = Color(0xFF1C1C24),
                                shape = RoundedCornerShape(26.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        Brush.linearGradient(
                                            listOf(NeliMagenta.copy(alpha = 0.55f), NeliGenreCyan.copy(alpha = 0.45f))
                                        ),
                                        RoundedCornerShape(26.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text(
                                        text = "Welcome to NeliPlay",
                                        color = Color.White,
                                        fontSize = if (screenProfile.isSmallPhone) 21.sp else 23.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center
                                    )

                                    // 1. Primary Gradient Pill: Sign up with email (NeliPlay Magenta -> Cyan)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = NeliMagenta, spotColor = NeliMagenta)
                                            .clip(RoundedCornerShape(26.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(0xFFEC4899), Color(0xFF9333EA), NeliGenreCyan)
                                                )
                                            )
                                            .clickable {
                                                onClearError()
                                                isEmailSignUp = true
                                                authStep = FullPageAuthStep.EMAIL_FORM
                                            }
                                            .testTag("mandatory_signup_email_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Email,
                                                contentDescription = "Sign up with email",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Sign up with email",
                                                color = Color.White,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }

                                    // 2. Crisp White Pill: Continue with Google
                                    Button(
                                        onClick = {
                                            if (!isLoading) {
                                                onClearError()
                                                onContinueWithGoogle()
                                            }
                                        },
                                        enabled = !isLoading,
                                        shape = RoundedCornerShape(26.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White,
                                            contentColor = Color(0xFF0F172A)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("mandatory_google_signin_button")
                                    ) {
                                        if (isLoading) {
                                            CircularProgressIndicator(
                                                color = NeliMagenta,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Signing in with Google...",
                                                color = Color(0xFF0F172A),
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.linearGradient(listOf(Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF4285F4)))
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "G",
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Black
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Continue with Google",
                                                color = Color(0xFF0F172A),
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    // 3. OR Divider
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0x26FFFFFF))
                                        Text(
                                            text = "OR",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0x26FFFFFF))
                                    }

                                    // 4. Elevated Dark Pill: Log in (Email + Password)
                                    Button(
                                        onClick = {
                                            onClearError()
                                            isEmailSignUp = false
                                            authStep = FullPageAuthStep.EMAIL_FORM
                                        },
                                        shape = RoundedCornerShape(26.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF343440),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("mandatory_toggle_email_mode")
                                    ) {
                                        Text(
                                            text = "Log in",
                                            color = Color.White,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    // 5. User Agreement & Privacy Policy Links
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "By continuing, you agree to our ",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.5.sp
                                        )
                                        Text(
                                            text = "User Agreement",
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable { activeLegalDialogTitle = "User Agreement" }
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "and ",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.5.sp
                                        )
                                        Text(
                                            text = "Privacy Policy",
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable { activeLegalDialogTitle = "Privacy Policy" }
                                        )
                                    }
                                }
                            }

                            // QR Code & GitHub Release Download Section
                            val context = LocalContext.current
                            val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
                            val downloadUrl = releaseInfo.apkDownloadUrl.ifBlank { NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL }

                            LaunchedEffect(Unit) {
                                NeliAppUpdateManager.initialize(context)
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF131628))
                                    .border(1.dp, NeliGenreCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCode2,
                                        contentDescription = "QR Code",
                                        tint = NeliGenreCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Scan QR to Share / Download NeliPlay (${releaseInfo.versionTag.ifBlank { "v2.5" }})",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                NeliQrCodeCanvas(
                                    url = downloadUrl,
                                    qrSize = 120.dp
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            NeliAppUpdateManager.copyApkDownloadLink(context)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0x44FFFFFF)),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x11FFFFFF)),
                                        modifier = Modifier.weight(1f).height(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy Link",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(text = "Copy Link", color = Color.White, fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            NeliAppUpdateManager.openGitHubWhatsNewPage(context)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, NeliGenreCyan.copy(alpha = 0.5f)),
                                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x1a00E5FF)),
                                        modifier = Modifier.weight(1f).height(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.OpenInBrowser,
                                            contentDescription = "GitHub",
                                            tint = NeliGenreCyan,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(text = "GitHub Release", color = NeliGenreCyan, fontSize = 12.sp)
                                    }
                                }
                            }

                            if (!errorMessage.isNullOrBlank()) {
                                NeliAuthErrorBox(errorMessage = errorMessage)
                            }
                        }
                    }
                }

                FullPageAuthStep.EMAIL_FORM -> {
                    NeliCredentialSubPage(
                        title = if (isEmailSignUp) "Sign Up with Email" else "Login with Email",
                        subtitle = if (isEmailSignUp) {
                            "Create your NeliTv account using your Username, Email & Password."
                        } else {
                            "Welcome back! Enter your Email or Username and Password."
                        },
                        accentColor = NeliGenreCyan,
                        isSignUp = isEmailSignUp,
                        onToggleMode = { signUp ->
                            isEmailSignUp = signUp
                            onClearError()
                        },
                        username = emailUsernameInput,
                        onUsernameChange = { emailUsernameInput = it; onClearError() },
                        identifier = emailIdentifierInput,
                        onIdentifierChange = { emailIdentifierInput = it; onClearError() },
                        identifierLabel = if (isEmailSignUp) "Email Address" else "Email or Username",
                        identifierPlaceholder = if (isEmailSignUp) "name@email.com" else "name@email.com or username",
                        identifierKeyboardType = if (isEmailSignUp) KeyboardType.Email else KeyboardType.Text,
                        identifierIcon = Icons.Default.Email,
                        password = emailPasswordInput,
                        onPasswordChange = { emailPasswordInput = it; onClearError() },
                        isPasswordVisible = isEmailPasswordVisible,
                        onTogglePasswordVisibility = { isEmailPasswordVisible = !isEmailPasswordVisible },
                        submitLabel = if (isEmailSignUp) "Sign Up with Email" else "Login with Email",
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onBack = {
                            onClearError()
                            authStep = FullPageAuthStep.CHOOSER
                        },
                        onSubmit = {
                            if (!isLoading) {
                                if (isEmailSignUp) {
                                    onSignUpWithEmail(
                                        emailUsernameInput.trim(),
                                        emailIdentifierInput.trim(),
                                        emailPasswordInput
                                    )
                                } else {
                                    onSignInWithEmail(
                                        emailIdentifierInput.trim(),
                                        emailPasswordInput
                                    )
                                }
                            }
                        },
                        tagPrefix = "mandatory_email"
                    )
                }
            }
        }
    }
}

@Composable
private fun NeliAuthBrandHeader(isSmallPhone: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isSmallPhone) 82.dp else 94.dp)
                .shadow(22.dp, RoundedCornerShape(24.dp), ambientColor = NeliMagenta, spotColor = NeliGenreCyan)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1A1038), Color(0xFF0C1530))
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.sweepGradient(
                        listOf(NeliWarmOrange, NeliMagenta, Color(0xFF9333EA), NeliGenreCyan, NeliWarmOrange)
                    ),
                    shape = RoundedCornerShape(24.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.neli_logo),
                contentDescription = "NeliTv Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(if (isSmallPhone) 62.dp else 72.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
        }

        // App Name directly beneath the logo
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Neli",
                color = Color.White,
                fontSize = if (isSmallPhone) 30.sp else 34.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.6).sp
            )
            Text(
                text = "Play",
                color = NeliMagenta,
                fontSize = if (isSmallPhone) 30.sp else 34.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.6).sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.Verified,
                contentDescription = "Verified",
                tint = Color(0xFFFF2E7E),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun NeliCredentialSubPage(
    title: String,
    subtitle: String,
    accentColor: Color,
    isSignUp: Boolean,
    onToggleMode: (Boolean) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    identifier: String,
    onIdentifierChange: (String) -> Unit,
    identifierLabel: String,
    identifierPlaceholder: String,
    identifierKeyboardType: KeyboardType,
    identifierIcon: androidx.compose.ui.graphics.vector.ImageVector,
    password: String,
    onPasswordChange: (String) -> Unit,
    isPasswordVisible: Boolean,
    onTogglePasswordVisibility: () -> Unit,
    submitLabel: String,
    isLoading: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    tagPrefix: String
) {
    val screenProfile = rememberNeliScreenProfile()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (screenProfile.isSmallPhone) 18.dp else 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Back Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF141B35))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("${tagPrefix}_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Sign-In Options",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Back",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.neli_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Neli", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Text("Tv", color = NeliMagenta, fontSize = 17.sp, fontWeight = FontWeight.Black)
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Neat Full-Page Form Card
        Surface(
            color = Color(0xFF0E1328),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(listOf(accentColor.copy(alpha = 0.7f), NeliMagenta.copy(alpha = 0.6f))),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = subtitle,
                        color = Color(0xFFB8C4DC),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }

                // Segmented Login / Sign Up Switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF171E3A))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (!isSignUp) NeliMagenta else Color.Transparent)
                            .clickable { onToggleMode(false) }
                            .padding(vertical = 11.dp)
                            .testTag("${tagPrefix}_login_tab"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Login",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSignUp) NeliMagenta else Color.Transparent)
                            .clickable { onToggleMode(true) }
                            .padding(vertical = 11.dp)
                            .testTag("${tagPrefix}_signup_tab"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign Up",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                if (isSignUp) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = onUsernameChange,
                        label = { Text("Username", fontSize = 12.sp) },
                        placeholder = { Text("Choose a username", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, tint = accentColor)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${tagPrefix}_username_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = NeliBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = NeliSurface,
                            unfocusedContainerColor = NeliSurface
                        )
                    )
                }

                OutlinedTextField(
                    value = identifier,
                    onValueChange = onIdentifierChange,
                    label = { Text(identifierLabel, fontSize = 12.sp) },
                    placeholder = { Text(identifierPlaceholder, fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(identifierIcon, contentDescription = null, tint = accentColor)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = identifierKeyboardType,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${tagPrefix}_identifier_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = NeliBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = NeliSurface,
                        unfocusedContainerColor = NeliSurface
                    )
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    label = { Text("Password", fontSize = 12.sp) },
                    placeholder = { Text("At least 6 characters", fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = accentColor)
                    },
                    trailingIcon = {
                        IconButton(onClick = onTogglePasswordVisibility) {
                            Icon(
                                imageVector = if (isPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (isPasswordVisible) "Hide Password" else "Show Password",
                                tint = Color(0xFF94A3B8)
                            )
                        }
                    },
                    visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${tagPrefix}_password_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = NeliBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = NeliSurface,
                        unfocusedContainerColor = NeliSurface
                    )
                )

                if (!errorMessage.isNullOrBlank()) {
                    NeliAuthErrorBox(errorMessage = errorMessage)
                }

                Button(
                    onClick = onSubmit,
                    enabled = !isLoading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("${tagPrefix}_submit_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = submitLabel,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NeliAuthErrorBox(errorMessage: String) {
    Text(
        text = errorMessage,
        color = Color(0xFFFF8AA4),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x2EFF2E7E))
            .border(1.dp, Color(0x66FF2E7E), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}

/**
 * Full-Page Welcome Screen shown ONLY to first-time users right after signing up / logging in.
 */
@Composable
fun NeliFirstTimeWelcomeScreen(
    userName: String,
    onStartWatching: () -> Unit
) {
    val cleanName = userName.trim().ifBlank { "Friend" }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF070A1B), Color(0xFF1B0B34), Color(0xFF070A1B))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .testTag("neli_first_time_welcome_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            NeliAuthBrandHeader(isSmallPhone = false)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Welcome, $cleanName!",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Your account is ready. Enjoy unlimited Live TV, Swahili Movies, Animations & Series in Full HD.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF121731))
                    .border(1.dp, NeliMagenta.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WelcomeHighlightRow(
                    icon = Icons.Default.LiveTv,
                    tint = NeliGenreCyan,
                    title = "Live TV & Sports",
                    subtitle = "Azam Sports, Entertainment, Kids & World Channels live in HD."
                )
                WelcomeHighlightRow(
                    icon = Icons.Default.Movie,
                    tint = NeliMagenta,
                    title = "Swahili Movies & Series",
                    subtitle = "Fresh narrated movies, animations & series updated daily."
                )
                WelcomeHighlightRow(
                    icon = Icons.Default.CheckCircle,
                    tint = Color(0xFF34D399),
                    title = "Continue Watching & Offline Downloads",
                    subtitle = "Pick up right where you stopped and watch anytime."
                )
            }

            Button(
                onClick = onStartWatching,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("welcome_start_watching_button")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Start Watching",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun WelcomeHighlightRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 11.5.sp, lineHeight = 16.sp)
        }
    }
}

/**
 * Subtle greeting banner shown for returning / updated users who already used the app before.
 * Says "Continue enjoying our app" cleanly instead of re-showing the first-time Welcome page.
 */
@Composable
fun NeliReturningUserContinueBanner(
    visible: Boolean,
    userName: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(4_500L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = NeliMagenta)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xF0151A36), Color(0xF02B0E42))
                    )
                )
                .border(1.2.dp, NeliMagenta.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("returning_user_continue_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.neli_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (userName.isNotBlank()) "Welcome back, $userName" else "Welcome back to NeliTv",
                    color = NeliGenreCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Continue enjoying our app",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
