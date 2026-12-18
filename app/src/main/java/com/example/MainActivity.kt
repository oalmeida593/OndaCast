package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.player.PodcastPlaybackService
import com.example.ui.OndaCastApp
import com.example.ui.PodcastViewModel
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.OndaCastTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val openNowPlayingSignal = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        handleNotificationIntent(intent)
        enableEdgeToEdge()
        setContent {
            val podcastViewModel: PodcastViewModel = viewModel()
            val themeMode by podcastViewModel.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            LaunchedEffect(useDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            OndaCastTheme(darkTheme = useDarkTheme) {
                val lifecycleOwner = LocalLifecycleOwner.current
                var requestedNotifications by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    val shouldOpen = openNowPlayingSignal.value
                    if (shouldOpen) {
                        openNowPlayingSignal.value = false
                        podcastViewModel.openNowPlaying()
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> {
                                podcastViewModel.onAppForegrounded()
                            }
                            Lifecycle.Event.ON_RESUME -> {
                                podcastViewModel.refreshBatteryOptimizationStatus()
                            }
                            Lifecycle.Event.ON_STOP -> {
                                podcastViewModel.onAppBackgrounded()
                                podcastViewModel.flushPlaybackProgress()
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    requestedNotifications = true
                    if (granted) {
                        podcastViewModel.playbackController.refreshMediaNotification()
                    }
                }

                val requestNotificationPermissionIfNeeded = {
                    if (!requestedNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            requestedNotifications = true
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    requestNotificationPermissionIfNeeded()
                }

                LaunchedEffect(openNowPlayingSignal) {
                    openNowPlayingSignal.collect { shouldOpen ->
                        if (shouldOpen) {
                            openNowPlayingSignal.value = false
                            podcastViewModel.openNowPlaying()
                        }
                    }
                }

                OndaCastApp(
                    viewModel = podcastViewModel,
                    onRequestNotificationPermission = requestNotificationPermissionIfNeeded,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(PodcastPlaybackService.EXTRA_OPEN_NOW_PLAYING, false) == true) {
            openNowPlayingSignal.value = true
            intent.removeExtra(PodcastPlaybackService.EXTRA_OPEN_NOW_PLAYING)
        }
    }
}
