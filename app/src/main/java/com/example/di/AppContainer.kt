package com.example.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesStore
import com.example.data.local.ProjectRepository
import com.example.engine.ai.AuthSessionManager
import com.example.engine.ai.CloudGeminiClient
import com.example.engine.ai.EmbeddedDiffusionServer
import com.example.engine.ai.LocalDiffusionClient
import com.example.engine.ai.LocalLlmRunner
import com.example.engine.ai.ModelHubRepository
import com.example.engine.update.AppUpdateChecker
import com.example.ui.viewmodel.EditorViewModel
import com.example.ui.viewmodel.ModelHubViewModel
import com.example.ui.viewmodel.StudioHubViewModel

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)
    val preferencesStore = PreferencesStore(appContext)
    val authSessionManager = AuthSessionManager(appContext, preferencesStore)
    val projectRepository = ProjectRepository(
        context = appContext,
        projectDao = database.projectDao(),
        presetDao = database.presetDao()
    )
    val modelHubRepository = ModelHubRepository(
        context = appContext,
        installedModelDao = database.installedModelDao()
    )
    val localLlmRunner = LocalLlmRunner(appContext)
    val cloudGeminiClient = CloudGeminiClient()
    val localDiffusionClient = LocalDiffusionClient()
    val embeddedDiffusionServer = EmbeddedDiffusionServer(
        modelsDir = java.io.File(appContext.filesDir, "models"),
        appContext = appContext
    ).also { it.start() }

    init {
        com.example.engine.ai.TelemetryMonitor.start(appContext)
    }
    val appUpdateChecker = AppUpdateChecker(appContext)

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
                modelClass.isAssignableFrom(StudioHubViewModel::class.java) ->
                    StudioHubViewModel(
                        appContext = appContext,
                        projectRepository = projectRepository,
                        modelHubRepository = modelHubRepository,
                        preferencesStore = preferencesStore,
                        authSessionManager = authSessionManager,
                        appUpdateChecker = appUpdateChecker,
                        embeddedDiffusionServer = embeddedDiffusionServer,
                        cloudGeminiClient = cloudGeminiClient
                    ) as T
                modelClass.isAssignableFrom(ModelHubViewModel::class.java) ->
                    ModelHubViewModel(
                        appContext = appContext,
                        modelHubRepository = modelHubRepository,
                        preferencesStore = preferencesStore,
                        authSessionManager = authSessionManager
                    ) as T
                modelClass.isAssignableFrom(EditorViewModel::class.java) ->
                    EditorViewModel(
                        appContext = appContext,
                        projectRepository = projectRepository,
                        modelHubRepository = modelHubRepository,
                        localLlmRunner = localLlmRunner,
                        preferencesStore = preferencesStore,
                        authSessionManager = authSessionManager,
                        cloudGeminiClient = cloudGeminiClient,
                        localDiffusionClient = localDiffusionClient
                    ) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
