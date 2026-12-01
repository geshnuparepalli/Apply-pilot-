package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.attemptAutoSignIn
import com.example.core.authStateFlow
import com.example.core.configureAppCheck
import com.example.data.ThemePreferences
import com.example.model.ThemeStyle
import com.example.ui.screens.ApplyPilotShell
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.ApplyPilotTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val themePrefs = ThemePreferences(applicationContext)

        setContent {
            val themeStyle by themePrefs.themeStyle.collectAsStateWithLifecycle(initialValue = ThemeStyle.EDITORIAL)
            val scope = rememberCoroutineScope()

            ApplyPilotTheme(themeStyle = themeStyle) {
                AppNavigation(
                    currentTheme = themeStyle,
                    onThemeSelected = { selected ->
                        scope.launch { themePrefs.setThemeStyle(selected) }
                    }
                )
            }
        }
    }
}

@Composable
fun AppNavigation(
    currentTheme: ThemeStyle,
    onThemeSelected: (ThemeStyle) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            ApplyPilotShell(
                currentUserId = user.uid,
                currentTheme = currentTheme,
                onThemeSelected = onThemeSelected
            )
        }
    }
}
