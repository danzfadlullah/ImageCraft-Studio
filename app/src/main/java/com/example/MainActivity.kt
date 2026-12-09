package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.di.AppContainer
import com.example.engine.ai.configureAppCheck
import com.example.engine.update.AppUpdateState
import com.example.ui.components.AppUpdateDialog
import com.example.ui.screens.AiModelHubScreen
import com.example.ui.screens.EditorWorkspaceScreen
import com.example.ui.screens.FirstRunWizardScreen
import com.example.ui.screens.StudioHubScreen
import com.example.ui.theme.ImageCraftTheme
import com.example.ui.viewmodel.EditorViewModel
import com.example.ui.viewmodel.ModelHubViewModel
import com.example.ui.viewmodel.StudioHubViewModel

private const val ROUTE_HUB = "hub"
private const val ROUTE_MODELS = "models"
private const val ROUTE_EDITOR = "editor/{projectId}"

class MainActivity : AppCompatActivity() {

    private lateinit var appContainer: AppContainer

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == com.example.engine.ai.LEGACY_SIGN_IN_REQUEST_CODE) {
            val account = runCatching {
                com.google.android.gms.auth.api.signin.GoogleSignIn
                    .getSignedInAccountFromIntent(data).result
            }.getOrNull()
            if (::appContainer.isInitialized) {
                appContainer.authSessionManager.completeLegacySignIn(account)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        appContainer = AppContainer(applicationContext)
        appContainer.authSessionManager.attemptSilentSignIn()

        setContent {
            val factory = remember { appContainer.viewModelFactory }
            val rootHubVm: StudioHubViewModel = viewModel(factory = factory)

            val themeStyle by rootHubVm.themeStyle.collectAsStateWithLifecycle()
            val brightnessMode by rootHubVm.brightnessMode.collectAsStateWithLifecycle()
            val hasCompletedOnboarding by rootHubVm.hasCompletedOnboarding.collectAsStateWithLifecycle()
            val updateState by rootHubVm.updateState.collectAsStateWithLifecycle()
            val updateCheckMessage by rootHubVm.updateCheckMessage.collectAsStateWithLifecycle()
            val generationConfig by rootHubVm.generationConfig.collectAsStateWithLifecycle()

            ImageCraftTheme(
                themeStyle = themeStyle,
                brightnessMode = brightnessMode
            ) {
                val navController = rememberNavController()
                val projects by rootHubVm.recentProjects.collectAsStateWithLifecycle()
                val deviceProfile by rootHubVm.deviceProfile.collectAsStateWithLifecycle()
                val activeModel by rootHubVm.activeAiModel.collectAsStateWithLifecycle()
                val langTag by rootHubVm.selectedLanguageTag.collectAsStateWithLifecycle()
                val googleSession by rootHubVm.googleSession.collectAsStateWithLifecycle()
                val personalApiKey by rootHubVm.personalApiKey.collectAsStateWithLifecycle()
                val authMessage by rootHubVm.authMessage.collectAsStateWithLifecycle()
                val creationState by rootHubVm.creationState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    rootHubVm.refreshDeviceProfile()
                }

                // Re-check for updates whenever the app returns to foreground
                // (the ViewModel itself throttles to once per day).
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            rootHubVm.checkForUpdates()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                when (hasCompletedOnboarding) {
                    null -> Box(modifier = Modifier.fillMaxSize())
                    false -> {
                        FirstRunWizardScreen(
                            selectedLanguageTag = langTag,
                            themeStyle = themeStyle,
                            brightnessMode = brightnessMode,
                            deviceProfile = deviceProfile,
                            googleSession = googleSession,
                            personalApiKey = personalApiKey,
                            authErrorMessage = authMessage,
                            onSelectLanguage = { rootHubVm.setLanguageTag(it) },
                            onSelectThemeStyle = { rootHubVm.setThemeStyle(it) },
                            onSelectBrightnessMode = { rootHubVm.setBrightnessMode(it) },
                            onSignInGoogle = { act -> rootHubVm.signInWithGoogle(act) },
                            onSignOutGoogle = { rootHubVm.signOutGoogle() },
                            onSavePersonalKey = { key -> rootHubVm.savePersonalGeminiKey(key) },
                            onSelectCloudPath = { path -> rootHubVm.selectCloudGeminiPath(path) },
                            onFinishWizard = { rootHubVm.completeOnboarding() }
                        )
                    }
                    true -> {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HUB
                        ) {
                            composable(ROUTE_HUB) {
                                StudioHubScreen(
                                    projects = projects,
                                    deviceProfile = deviceProfile,
                                    activeAiModel = activeModel,
                                    selectedLanguageTag = langTag,
                                    themeStyle = themeStyle,
                                    brightnessMode = brightnessMode,
                                    googleSession = googleSession,
                                    personalApiKey = personalApiKey,
                                    creationState = creationState,
                                    onOpenProject = { id -> navController.navigate("editor/$id") },
                                    onOpenUri = { uri, title ->
                                        rootHubVm.openFromUri(uri, title) { id ->
                                            navController.navigate("editor/$id")
                                        }
                                    },
                                    onOpenSample = { resId, title ->
                                        rootHubVm.openFromSample(resId, title) { id ->
                                            navController.navigate("editor/$id")
                                        }
                                    },
                                    onCreateBlank = { title, w, h ->
                                        rootHubVm.createBlankCanvas(title, w, h) { id ->
                                            navController.navigate("editor/$id")
                                        }
                                    },
                                    onCreateFromPrompt = { prompt, prefix ->
                                        rootHubVm.createFromPrompt(prompt, prefix) { id ->
                                            navController.navigate("editor/$id")
                                        }
                                    },
                                    onDeleteProject = { rootHubVm.deleteProject(it) },
                                    onNavigateModelHub = { navController.navigate(ROUTE_MODELS) },
                                    onChangeLanguage = { rootHubVm.setLanguageTag(it) },
                                    onChangeThemeStyle = { rootHubVm.setThemeStyle(it) },
                                    onChangeBrightnessMode = { rootHubVm.setBrightnessMode(it) },
                                    onSignInGoogle = { act -> rootHubVm.signInWithGoogle(act) },
                                    onSignOutGoogle = { rootHubVm.signOutGoogle() },
                                    onSavePersonalKey = { key -> rootHubVm.savePersonalGeminiKey(key) },
                                    onSelectCloudPath = { path -> rootHubVm.selectCloudGeminiPath(path) },
                                    onReplayWizard = { rootHubVm.replayOnboarding() },
                                    updateCheckMessage = updateCheckMessage,
                                    onCheckForUpdates = { rootHubVm.checkForUpdates(force = true) },
                                    onClearUpdateMessage = { rootHubVm.clearUpdateCheckMessage() },
                                    onHudPresetChange = { rootHubVm.setHudPreset(it) },
                                    onHudMetricToggle = { metric, enabled -> rootHubVm.setHudMetric(metric, enabled) },
                                    onHudPositionChange = { rootHubVm.setHudPosition(it) },
                                    onHudVisibilityChange = { rootHubVm.setHudVisibility(it) },
                                    generationConfig = generationConfig,
                                    onGenerationConfigChange = { rootHubVm.setGenerationConfig(it) },
                                    onGenerationPresetChange = { rootHubVm.setGenerationPreset(it) },
                                    onCancelCreation = { rootHubVm.cancelCreation() }
                                )
                            }

                            composable(ROUTE_MODELS) {
                                val modelVm: ModelHubViewModel = viewModel(factory = factory)
                                val uiState by modelVm.uiState.collectAsStateWithLifecycle()
                                val installed by modelVm.installedModels.collectAsStateWithLifecycle()
                                val hfToken by modelVm.hfAccessToken.collectAsStateWithLifecycle()
                                val modelGoogleSession by modelVm.googleSession.collectAsStateWithLifecycle()
                                val modelPersonalKey by modelVm.personalApiKey.collectAsStateWithLifecycle()

                                LaunchedEffect(Unit) {
                                    modelVm.refreshProfile()
                                }

                                AiModelHubScreen(
                                    uiState = uiState,
                                    installedModels = installed,
                                    hfToken = hfToken,
                                    googleSession = modelGoogleSession,
                                    personalApiKey = modelPersonalKey,
                                    onBack = { navController.popBackStack() },
                                    onSearchHf = { modelVm.searchHuggingFace(it) },
                                    onUpdateQuery = { modelVm.updateSearchQuery(it) },
                                    onSaveHfToken = { modelVm.saveHfToken(it) },
                                    onInspectRepo = { modelVm.inspectRepoFiles(it) },
                                    onCloseRepoFiles = { modelVm.closeRepoFiles() },
                                    onDownloadImageModel = { modelVm.downloadImageModel(it) },
                                    onDownloadRepoFile = { repo, file -> modelVm.downloadRepoFile(repo, file) },
                                    onImportLocalUri = { modelVm.importLocalModel(it) },
                                    onImportCustomUrl = { url, name -> modelVm.importCustomUrl(url, name) },
                                    onRegisterEndpoint = { name, url, id, format ->
                                        modelVm.registerExternalEndpoint(name, url, id, format)
                                    },
                                    onCancelTransfer = { modelVm.cancelActiveTransfer() },
                                    onActivateModel = { modelVm.activateModel(it) },
                                    onDeactivateModels = { modelVm.deactivateModels() },
                                    onDeleteModel = { modelVm.deleteModel(it) },
                                    onSignInGoogle = { act -> modelVm.signInWithGoogle(act) },
                                    onSignOutGoogle = { modelVm.signOutGoogle() },
                                    onSavePersonalKey = { key -> modelVm.savePersonalGeminiKey(key) },
                                    onSelectCloudPath = { path -> modelVm.selectCloudGeminiPath(path) },
                                    onClearMessages = { modelVm.clearMessages() }
                                )
                            }

                            composable(
                                route = ROUTE_EDITOR,
                                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
                            ) { entry ->
                                val projectId = entry.arguments?.getString("projectId").orEmpty()
                                val editorVm: EditorViewModel = viewModel(factory = factory)
                                val uiState by editorVm.uiState.collectAsStateWithLifecycle()
                                val presets by editorVm.userPresets.collectAsStateWithLifecycle()

                                LaunchedEffect(projectId) {
                                    if (projectId.isNotBlank()) {
                                        editorVm.loadProject(projectId)
                                    }
                                }

                                EditorWorkspaceScreen(
                                    uiState = uiState,
                                    userPresets = presets,
                                    viewModel = editorVm,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }

                if (updateState !is AppUpdateState.Idle) {
                    AppUpdateDialog(
                        state = updateState,
                        onDownloadUpdate = { rootHubVm.downloadUpdate(it) },
                        onDismiss = { rootHubVm.dismissUpdate() }
                    )
                }
            }
        }
    }
}
