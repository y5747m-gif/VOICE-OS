package com.faresblur.features

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.faresblur.R
import com.faresblur.features.ai.AiSettingsScreen
import com.faresblur.features.dashboard.DashboardScreen
import com.faresblur.features.history.HistoryScreen
import com.faresblur.features.onboarding.OnboardingScreen
import com.faresblur.features.permissions.PermissionWizardScreen
import com.faresblur.features.privacy.PrivacyCenterScreen
import com.faresblur.features.settings.SettingsScreen
import com.faresblur.features.social.SocialProtectionScreen
import com.faresblur.features.splash.SplashScreen
import com.faresblur.features.theme.AccentPrimary
import com.faresblur.features.theme.BgPrimary
import com.faresblur.features.theme.BgSecondary
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.TextSecondary
import com.faresblur.features.web.WebsiteProtectionScreen

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val PERMISSIONS = "permissions"
    const val DASHBOARD = "dashboard"
    const val SOCIAL = "social"
    const val AI = "ai"
    const val WEB = "web"
    const val HISTORY = "history"
    const val PRIVACY = "privacy"
    const val SETTINGS = "settings"
}

private data class BottomItem(val route: String, val labelRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val bottomItems = listOf(
    BottomItem(Routes.DASHBOARD, R.string.nav_dashboard, Icons.Outlined.Shield),
    BottomItem(Routes.SOCIAL, R.string.nav_social, Icons.Outlined.Apps),
    BottomItem(Routes.WEB, R.string.nav_web, Icons.Outlined.Public),
    BottomItem(Routes.HISTORY, R.string.nav_history, Icons.Outlined.History),
    BottomItem(Routes.SETTINGS, R.string.nav_settings, Icons.Outlined.Settings),
)

@Composable
fun FaresApp(viewModel: AppViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val projectionManager = remember(context) {
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onCaptureConsentResult(result.resultCode, result.data)
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onVpnConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.refreshSnapshot() }

    val captureRequest by viewModel.captureRequest.collectAsState()
    LaunchedEffect(captureRequest) {
        if (captureRequest > 0) {
            runCatching { captureLauncher.launch(projectionManager.createScreenCaptureIntent()) }
        }
    }

    val vpnRequest by viewModel.vpnRequest.collectAsState()
    LaunchedEffect(vpnRequest) {
        if (vpnRequest > 0) {
            val consent: Intent? = runCatching { VpnService.prepare(context) }.getOrNull()
            if (consent != null) {
                runCatching { vpnLauncher.launch(consent) }
            } else {
                viewModel.onVpnConsentResult(true)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message -> snackbarHostState.showSnackbar(message) }
    }

    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.openNotificationSettings()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = BgPrimary,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (bottomItems.any { it.route == currentRoute }) {
                FaresBottomBar(navController = navController, currentRoute = currentRoute)
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.SPLASH,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.SPLASH) {
                SplashScreen(
                    onFinished = {
                        val next = if (settings.onboardingCompleted) Routes.DASHBOARD else Routes.ONBOARDING
                        navController.navigate(next) {
                            popUpTo(Routes.SPLASH) { inclusive = true }
                        }
                    },
                )
            }

            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onFinished = {
                        viewModel.completeOnboarding()
                        navController.navigate(Routes.PERMISSIONS) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    },
                )
            }

            composable(Routes.PERMISSIONS) {
                PermissionWizardScreen(
                    viewModel = viewModel,
                    onRequestNotifications = requestNotifications,
                    onDone = {
                        viewModel.refreshSnapshot()
                        navController.navigate(Routes.DASHBOARD) {
                            popUpTo(Routes.PERMISSIONS) { inclusive = true }
                        }
                    },
                )
            }

            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    viewModel = viewModel,
                    onOpenAi = { navController.navigate(Routes.AI) },
                    onOpenHistory = { navController.navigateToTab(Routes.HISTORY) },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                )
            }

            composable(Routes.SOCIAL) { SocialProtectionScreen(viewModel) }
            composable(Routes.AI) { AiSettingsScreen(viewModel) }
            composable(Routes.WEB) { WebsiteProtectionScreen(viewModel) }
            composable(Routes.HISTORY) { HistoryScreen(viewModel) }

            composable(Routes.PRIVACY) {
                PrivacyCenterScreen(viewModel)
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    viewModel = viewModel,
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                    onOpenOnboarding = {
                        navController.navigate(Routes.ONBOARDING) {
                            popUpTo(Routes.SETTINGS) { inclusive = true }
                        }
                    },
                )
            }
        }
    }
}

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(Routes.DASHBOARD) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun FaresBottomBar(navController: NavHostController, currentRoute: String?) {
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(BorderSubtle),
        )
        NavigationBar(
            containerColor = BgSecondary,
            contentColor = TextSecondary,
            tonalElevation = 0.dp,
        ) {
            bottomItems.forEach { item ->
                val selected = currentRoute == item.route
                NavigationBarItem(
                    selected = selected,
                    onClick = {
                        if (!selected) navController.navigateToTab(item.route)
                    },
                    icon = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = if (selected) AccentPrimary else TextSecondary,
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentPrimary,
                        selectedTextColor = AccentPrimary,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary,
                        indicatorColor = AccentPrimary.copy(alpha = 0.14f),
                    ),
                )
            }
        }
    }
}
