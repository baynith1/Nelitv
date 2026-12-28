package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.PremiumSubscriptionState
import com.example.data.SubscriptionPlanType
import com.example.ui.theme.NeliBlackBlueGlow
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSunsetCoral
import com.example.ui.theme.NeliTextMuted
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import java.util.Locale

private enum class MeAuthSheetStep {
    CHOOSER,
    EMAIL_SIGNUP,
    EMAIL_LOGIN
}

/**
 * Branded NeliPlay Bottom Sheet Popup for Login & Sign-Up on the Me tab:
 * - Shows NeliPlay logo + branding header
 * - "Sign up with email" -> switches smoothly to Email Sign-Up form inside the popup
 * - "Continue with Google" -> directly launches native Android Google Sign-In account chooser popup
 * - "OR" -> "Log in" -> switches smoothly to Email Log-In form inside the popup
 * - Clickable User Agreement & Privacy Policy links
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeliMeAuthBottomSheet(
    authError: String?,
    isAuthLoading: Boolean,
    onDismiss: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onSignInWithEmail: (emailOrUsername: String, password: String) -> Unit,
    onSignUpWithEmail: (username: String, email: String, password: String) -> Unit,
    onOpenPrivacyTerms: () -> Unit,
    onClearAuthError: () -> Unit
) {
    val isLight = NeliThemeManager.isLightMode
    val sheetBg = if (isLight) Color(0xFFFFFBF9) else Color(0xFF141B2D)
    val sheetSurface = if (isLight) Color.White else Color(0xFF1C253D)
    val sheetBorder = if (isLight) NeliPink.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.10f)
    val dividerColor = if (isLight) Color(0x1A111827) else Color.White.copy(alpha = 0.12f)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var step by rememberSaveable { mutableStateOf(MeAuthSheetStep.CHOOSER) }
    var usernameInput by rememberSaveable { mutableStateOf("") }
    var emailInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    val closeSheet = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onClearAuthError()
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = closeSheet,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = NeliTextPrimary,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("me_auth_bottom_sheet")
    ) {
        BackHandler(enabled = step != MeAuthSheetStep.CHOOSER) {
            onClearAuthError()
            step = MeAuthSheetStep.CHOOSER
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 12.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle drag pill indicator
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(if (isLight) Color(0x260F172A) else Color.White.copy(alpha = 0.22f))
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Top bar: optional Back arrow on form steps + Close button on top-right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (step != MeAuthSheetStep.CHOOSER) {
                    IconButton(
                        onClick = {
                            onClearAuthError()
                            step = MeAuthSheetStep.CHOOSER
                        },
                        modifier = Modifier.testTag("me_auth_sheet_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to sign in options",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }

                IconButton(
                    onClick = closeSheet,
                    modifier = Modifier.testTag("me_auth_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close sign in popup",
                        tint = NeliTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Branded NeliPlay Logo Emblem
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NeliLogoGradientBrush)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0A1022)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.neli_logo),
                    contentDescription = "NeliPlay Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(15.dp))
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (targetState == MeAuthSheetStep.CHOOSER) {
                        (slideInHorizontally(animationSpec = tween(220)) { -it / 4 } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { it / 4 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(animationSpec = tween(220)) { it / 4 } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { -it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "me_auth_sheet_step"
            ) { currentStep ->
                when (currentStep) {
                    MeAuthSheetStep.CHOOSER -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Welcome to NeliPlay",
                                    color = NeliTextPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Sync your watchlist, history & VIP access",
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (!authError.isNullOrBlank()) {
                                AuthSheetErrorBanner(errorMessage = authError)
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            // 1. Primary Gradient Pill: Sign up with email
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable(enabled = !isAuthLoading) {
                                        onClearAuthError()
                                        step = MeAuthSheetStep.EMAIL_SIGNUP
                                    }
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("auth_method_email_signup_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Email,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Sign up with email",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            // 2. Crisp White Pill: Continue with Google (launches native Google Sign-In popup directly)
                            Button(
                                onClick = {
                                    onClearAuthError()
                                    onContinueWithGoogle()
                                },
                                enabled = !isAuthLoading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF111827),
                                    disabledContainerColor = Color.White.copy(alpha = 0.72f),
                                    disabledContentColor = Color(0xFF111827).copy(alpha = 0.6f)
                                ),
                                shape = RoundedCornerShape(15.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .border(
                                        width = if (isLight) 1.dp else 0.dp,
                                        color = if (isLight) Color(0x220F172A) else Color.Transparent,
                                        shape = RoundedCornerShape(15.dp)
                                    )
                                    .testTag("big_google_signup_login_button")
                            ) {
                                if (isAuthLoading) {
                                    CircularProgressIndicator(
                                        color = NeliPink,
                                        strokeWidth = 2.4.dp,
                                        modifier = Modifier.size(21.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Connecting Google...",
                                        color = Color(0xFF111827),
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    GoogleMultiColorMark(modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Continue with Google",
                                        color = Color(0xFF111827),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // 3. OR divider
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HorizontalDivider(
                                    color = dividerColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "OR",
                                    color = NeliTextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                HorizontalDivider(
                                    color = dividerColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // 4. Secondary Pill: Log in (opens Email Log-In inside the popup)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(sheetSurface)
                                    .border(1.dp, sheetBorder, RoundedCornerShape(15.dp))
                                    .clickable(enabled = !isAuthLoading) {
                                        onClearAuthError()
                                        step = MeAuthSheetStep.EMAIL_LOGIN
                                    }
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("auth_method_email_login_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Log in",
                                    color = NeliTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            // 5. Legal agreement footer
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "By continuing, you agree to our",
                                    color = NeliTextMuted,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "User Agreement",
                                        color = NeliTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textDecoration = TextDecoration.Underline,
                                        modifier = Modifier
                                            .clickable {
                                                closeSheet()
                                                onOpenPrivacyTerms()
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    )
                                    Text(
                                        text = "and",
                                        color = NeliTextMuted,
                                        fontSize = 11.5.sp
                                    )
                                    Text(
                                        text = "Privacy Policy",
                                        color = NeliTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textDecoration = TextDecoration.Underline,
                                        modifier = Modifier
                                            .clickable {
                                                closeSheet()
                                                onOpenPrivacyTerms()
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    MeAuthSheetStep.EMAIL_SIGNUP, MeAuthSheetStep.EMAIL_LOGIN -> {
                        val isSignUp = currentStep == MeAuthSheetStep.EMAIL_SIGNUP
                        val submitAction = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            val cleanEmail = emailInput.trim()
                            val cleanPass = passwordInput
                            if (isSignUp) {
                                val cleanName = usernameInput.trim()
                                    .ifBlank { cleanEmail.substringBefore("@").ifBlank { "NeliPlay User" } }
                                onSignUpWithEmail(cleanName, cleanEmail, cleanPass)
                            } else {
                                onSignInWithEmail(cleanEmail, cleanPass)
                            }
                        }

                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeliPink,
                            unfocusedBorderColor = sheetBorder,
                            focusedLabelColor = NeliPink,
                            unfocusedLabelColor = NeliTextMuted,
                            focusedTextColor = NeliTextPrimary,
                            unfocusedTextColor = NeliTextPrimary,
                            cursorColor = NeliPink,
                            focusedContainerColor = sheetSurface,
                            unfocusedContainerColor = sheetSurface
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (isSignUp) "Sign up with email" else "Log in to NeliPlay",
                                    color = NeliTextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (isSignUp) {
                                        "Create your NeliPlay account in seconds"
                                    } else {
                                        "Welcome back! Enter your email & password"
                                    },
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (!authError.isNullOrBlank()) {
                                AuthSheetErrorBanner(errorMessage = authError)
                            }

                            if (isSignUp) {
                                OutlinedTextField(
                                    value = usernameInput,
                                    onValueChange = {
                                        usernameInput = it
                                        if (!authError.isNullOrBlank()) onClearAuthError()
                                    },
                                    label = { Text("Full Name / Username") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = NeliWarmOrange,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Text,
                                        imeAction = ImeAction.Next
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("me_auth_signup_username_input")
                                )
                            }

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = {
                                    emailInput = it
                                    if (!authError.isNullOrBlank()) onClearAuthError()
                                },
                                label = { Text(if (isSignUp) "Email Address" else "Email or Username") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Email,
                                        contentDescription = null,
                                        tint = NeliPink,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("me_auth_email_input")
                            )

                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = {
                                    passwordInput = it
                                    if (!authError.isNullOrBlank()) onClearAuthError()
                                },
                                label = { Text("Password") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = NeliBlackBlueGlow,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { passwordVisible = !passwordVisible },
                                        modifier = Modifier.testTag("me_auth_toggle_password")
                                    ) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            tint = NeliTextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                },
                                visualTransformation = if (passwordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitAction() }),
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("me_auth_password_input")
                            )

                            val canSubmit = !isAuthLoading &&
                                emailInput.trim().length >= 3 &&
                                passwordInput.length >= 4 &&
                                (!isSignUp || usernameInput.trim().length >= 2 || emailInput.contains("@"))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(
                                        if (canSubmit) NeliLogoButtonBrush
                                        else Brush.horizontalGradient(
                                            listOf(NeliPink.copy(alpha = 0.4f), NeliWarmOrange.copy(alpha = 0.4f))
                                        )
                                    )
                                    .clickable(enabled = canSubmit) { submitAction() }
                                    .padding(vertical = 14.dp)
                                    .testTag("me_auth_email_submit_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isAuthLoading) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.4.dp,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Text(
                                        text = if (isSignUp) "Create Account" else "Log in",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.padding(top = 2.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isSignUp) "Already have an account?" else "New to NeliPlay?",
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp
                                )
                                Text(
                                    text = if (isSignUp) "Log in" else "Sign up",
                                    color = NeliWarmOrange,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .clickable {
                                            onClearAuthError()
                                            step = if (isSignUp) MeAuthSheetStep.EMAIL_LOGIN else MeAuthSheetStep.EMAIL_SIGNUP
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                        .testTag("me_auth_switch_mode_button")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthSheetErrorBanner(errorMessage: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NeliPink.copy(alpha = 0.14f))
            .border(1.dp, NeliPink.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("me_auth_error_banner")
    ) {
        Text(
            text = errorMessage,
            color = NeliSunsetCoral,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 16.sp
        )
    }
}

/**
 * Crisp 4-color Google "G" emblem drawn natively in Compose Canvas.
 */
@Composable
private fun GoogleMultiColorMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.21f
        val inset = strokeWidth / 2f + 1.dp.toPx()
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val topLeft = Offset(inset, inset)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

        // Top-right Red arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -140f,
            sweepAngle = 98f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        // Left Yellow arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 145f,
            sweepAngle = 75f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        // Bottom Green arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 42f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        // Right Blue arc
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -4f,
            sweepAngle = 50f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        // Horizontal Blue bar of the 'G'
        val centerY = size.height / 2f
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, centerY),
            end = Offset(size.width - inset + strokeWidth * 0.12f, centerY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

/**
 * Compact Tanzania-Only Subscription Status & Live Countdown Card placed right between
 * the Sign-In card and the History / My List / Downloads row on the Me page.
 *
 * - If the user has paid: displays active plan ("Kwa Siku" / "Kwa Wiki" / "Kwa Mwezi" / "VIP Milele")
 *   plus a sleek, compact live ticking countdown timer.
 * - If not subscribed yet: displays a compact Tanzania VIP invite pill ("Siku • Wiki • Mwezi")
 *   that opens the Tanzania subscription & mobile money payment flow.
 */
@Composable
fun NeliMeTanzaniaSubscriptionCard(
    subState: PremiumSubscriptionState,
    currentTimeMs: Long,
    isFreeForeverVip: Boolean,
    isSpecialAdFree: Boolean,
    onOpenSubscription: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = NeliThemeManager.isLightMode
    val isUnlimited = isFreeForeverVip || isSpecialAdFree || subState.isFreeForeverAccount
    val isActive = isUnlimited || subState.isActiveAt(currentTimeMs)
    val resolvedPlan = if (subState.planId.isNotBlank()) {
        SubscriptionPlanType.fromId(subState.planId)
    } else if (subState.amountTzs > 0) {
        SubscriptionPlanType.fromAmount(subState.amountTzs)
    } else {
        null
    }

    val activePlanLabel = when {
        isUnlimited -> "VIP Milele"
        resolvedPlan == SubscriptionPlanType.DAILY -> "Kifurushi cha Siku"
        resolvedPlan == SubscriptionPlanType.WEEKLY -> "Kifurushi cha Wiki"
        resolvedPlan == SubscriptionPlanType.MONTHLY -> "Kifurushi cha Mwezi"
        subState.planTitle.isNotBlank() -> subState.planTitle
        else -> "NeliPlay VIP"
    }

    val countdownText = if (isUnlimited) {
        "∞ Active"
    } else if (isActive) {
        val rem = subState.remainingBreakdown(currentTimeMs)
        if (rem.days > 0L) {
            String.format(
                Locale.US,
                "%dd %02dh:%02dm:%02ds",
                rem.days,
                rem.hours,
                rem.minutes,
                rem.seconds
            )
        } else {
            String.format(
                Locale.US,
                "%02dh:%02dm:%02ds",
                rem.hours,
                rem.minutes,
                rem.seconds
            )
        }
    } else {
        ""
    }

    val goldAccent = Color(0xFFFFC857)
    val cardBackground = if (isLight) {
        if (isActive) {
            Brush.horizontalGradient(listOf(Color(0xFFFFF8EB), Color(0xFFFFEFE6)))
        } else {
            Brush.horizontalGradient(listOf(Color.White, Color(0xFFFFF4EE)))
        }
    } else {
        if (isActive) {
            Brush.horizontalGradient(listOf(Color(0xFF1E192E), Color(0xFF141D36), Color(0xFF231826)))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF131B33), Color(0xFF1D152B)))
        }
    }
    val cardBorder = if (isActive) {
        Brush.horizontalGradient(listOf(goldAccent.copy(alpha = 0.70f), NeliWarmOrange.copy(alpha = 0.55f), NeliPink.copy(alpha = 0.45f)))
    } else {
        Brush.horizontalGradient(listOf(NeliWarmOrange.copy(alpha = 0.48f), NeliPink.copy(alpha = 0.42f)))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(cardBackground)
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .clickable { onOpenSubscription() }
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("me_tz_subscription_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        // Left Glowing Crown Emblem
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (isActive) {
                        Brush.linearGradient(listOf(goldAccent, NeliWarmOrange))
                    } else {
                        NeliLogoGradientBrush
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.WorkspacePremium,
                contentDescription = "Subscription",
                tint = if (isActive) Color(0xFF1A1024) else Color.White,
                modifier = Modifier.size(21.dp)
            )
        }

        // Middle: Plan Name & Compact Subtitle
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isActive) activePlanLabel else "VIP Subscription",
                    color = NeliTextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isActive) Color(0xFF10B981).copy(alpha = 0.20f)
                            else goldAccent.copy(alpha = 0.18f)
                        )
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = if (isActive) "ACTIVE" else "TZ",
                        color = if (isActive) Color(0xFF34D399) else goldAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = if (isActive) {
                    "Channel zote & bila matangazo"
                } else {
                    "Lipia Kwa Siku, Wiki au Mwezi"
                },
                color = NeliTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Right: Compact Live Countdown Pill (when paid) OR sleek Unlock button (when not paid)
        if (isActive) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isLight) Color(0xFFFFEED6) else Color(0xFF0C1324))
                    .border(0.9.dp, goldAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("me_tz_subscription_countdown"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = "Time remaining",
                    tint = goldAccent,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = countdownText,
                    color = if (isLight) Color(0xFF9A3412) else goldAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeliLogoButtonBrush)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("me_tz_subscription_unlock_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Lipia",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
