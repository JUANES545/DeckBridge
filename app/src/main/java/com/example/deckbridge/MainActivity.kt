package com.example.deckbridge

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.example.deckbridge.service.DeckBridgeService
import com.example.deckbridge.ui.navigation.DeckBridgeDestinations
import com.example.deckbridge.ui.navigation.DeckBridgeNavHost
import com.example.deckbridge.ui.onboarding.OnboardingFlow
import com.example.deckbridge.logging.SessionFileLog
import com.example.deckbridge.ui.splash.BrandedSplashScreen
import com.example.deckbridge.ui.theme.DeckBridgeTheme
import com.example.deckbridge.ui.ButtonFeedback
import com.example.deckbridge.ui.trackButtonTouches
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val repo = appRepository()
        val feedbackEnabled = { repo.appState.value.buttonFeedback }
        setContent {
            DeckBridgeTheme {
                val onboardingGate by repo.onboardingComplete.collectAsStateWithLifecycle(initialValue = null)
                var afterGuide by rememberSaveable { mutableStateOf<String?>(null) }
                var minElapsed by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(700)
                    minElapsed = true
                }
                val showSplash = !minElapsed || onboardingGate == null
                ButtonFeedback(feedbackEnabled) {
                    Crossfade(
                        targetState = showSplash,
                        modifier = Modifier.fillMaxSize().trackButtonTouches(),
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        label = "deckbridge_splash",
                    ) { splash ->
                        when {
                            splash -> BrandedSplashScreen(Modifier.fillMaxSize())
                            onboardingGate == false -> {
                                OnboardingFlow(
                                    onFinished = { repo.markOnboardingFinished() },
                                    onStudio = {
                                        afterGuide = DeckBridgeDestinations.STUDIO_HOSTS
                                        repo.markOnboardingFinished()
                                    },
                                    onRequestAddComputer = {
                                        afterGuide = DeckBridgeDestinations.connectGraphRoute(false)
                                        repo.markOnboardingFinished()
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            else -> {
                                val navController = rememberNavController()
                                DeckBridgeNavHost(
                                    navController = navController,
                                    modifier = Modifier.fillMaxSize(),
                                    startDestination = DeckBridgeDestinations.HOME,
                                )
                                LaunchedEffect(navController) {
                                    afterGuide?.let { route ->
                                        navController.navigate(route) { launchSingleTop = true }
                                        afterGuide = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as DeckBridgeApplication).updateManager.onActivityResumed()
        (application as DeckBridgeApplication).isMainActivityForeground = true
        (application as DeckBridgeApplication).functionKeyboard.foreground(true)
        // Stop background service — app is visible again.
        DeckBridgeService.stop(this)
        appRepository().studio.foreground(true)
        appRepository().refreshAttachedKeyboards()
        appRepository().setLanForeground(true)
    }

    override fun onStop() {
        SessionFileLog.flush()
        // Only start the background service when the app truly leaves the foreground.
        // Config changes (rotation, keyboard connect) also trigger onStop/onResume — skip those
        // to avoid the startForegroundService race condition on Samsung Exynos devices.
        if (!isChangingConfigurations) {
            (application as DeckBridgeApplication).functionKeyboard.foreground(false)
            appRepository().studio.foreground(false)
            appRepository().setLanForeground(false)
            (application as DeckBridgeApplication).isMainActivityForeground = false
            DeckBridgeService.start(this)
        }
        super.onStop()
    }

    // Public Activity callback. AndroidX marks its intermediate core implementation restricted.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        appRepository().notifyKeyEvent(event)
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        appRepository().notifyGenericMotionEvent(event)
        return super.dispatchGenericMotionEvent(event)
    }

    private fun appRepository() = (application as DeckBridgeApplication).repository
}
