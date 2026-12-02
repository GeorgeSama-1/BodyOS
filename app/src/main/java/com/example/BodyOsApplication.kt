package com.example

import android.app.Application
import com.example.data.backup.BackupExportManager
import com.example.data.local.BodyOsDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.repository.MetricsRepository
import com.example.data.repository.NutritionRepository
import com.example.data.repository.TrainingRepository
import com.example.data.seed.InitialDataSeeder
import com.example.domain.agent.BodyOsAgentTools
import com.example.domain.engine.PlanEngine
import com.example.domain.engine.WeeklyReportEngine

/**
 * Manual Constructor Injection Container for BodyOS.
 */
class AppContainer(application: Application) {
    val database: BodyOsDatabase by lazy { BodyOsDatabase.create(application) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(application) }
    val planEngine: PlanEngine by lazy { PlanEngine(database.planDao()) }
    val seeder: InitialDataSeeder by lazy { InitialDataSeeder(database, settingsDataStore, planEngine) }
    val backupExportManager: BackupExportManager by lazy { BackupExportManager(database) }
    val weeklyReportEngine: WeeklyReportEngine by lazy { WeeklyReportEngine(database) }

    val trainingRepository: TrainingRepository by lazy {
        TrainingRepository(
            planDao = database.planDao(),
            strengthDao = database.strengthDao(),
            runningDao = database.runningDao(),
            settingsDataStore = settingsDataStore
        )
    }

    val nutritionRepository: NutritionRepository by lazy {
        NutritionRepository(
            nutritionDao = database.nutritionDao(),
            planDao = database.planDao(),
            profileDao = database.profileDao()
        )
    }

    val metricsRepository: MetricsRepository by lazy {
        MetricsRepository(
            bodyRecoveryDao = database.bodyRecoveryDao(),
            profileDao = database.profileDao(),
            nutritionDao = database.nutritionDao(),
            nutritionRepository = nutritionRepository,
            planDao = database.planDao(),
            database = database
        )
    }

    val agentTools: BodyOsAgentTools by lazy {
        BodyOsAgentTools(
            database = database,
            nutritionRepository = nutritionRepository,
            metricsRepository = metricsRepository,
            weeklyReportEngine = weeklyReportEngine
        )
    }

    val importRepository: com.example.data.ingestion.ImportRepository by lazy {
        com.example.data.ingestion.ImportRepository(database)
    }

    val workoutFileImporter: com.example.data.importexport.WorkoutFileImporter by lazy {
        com.example.data.importexport.WorkoutFileImporter(
            runningDao = database.runningDao(),
            importRepository = importRepository
        )
    }

    val healthConnectGateway: com.example.data.healthconnect.HealthConnectGateway by lazy {
        com.example.data.healthconnect.AndroidHealthConnectGateway(application)
    }

    val healthConnectSyncManager: com.example.data.healthconnect.HealthConnectSyncManager by lazy {
        com.example.data.healthconnect.HealthConnectSyncManager(
            database = database,
            gateway = healthConnectGateway,
            importRepository = importRepository
        )
    }

    val adaptiveRuleEngine: com.example.domain.engine.AdaptiveRuleEngine by lazy {
        com.example.domain.engine.AdaptiveRuleEngine()
    }

    val apiKeySecureStore: com.example.data.security.ApiKeySecureStore by lazy {
        com.example.data.security.ApiKeySecureStore(application)
    }

    val memoryManager: com.example.domain.agent.runtime.MemoryManager by lazy {
        com.example.domain.agent.runtime.MemoryManager(database.aiAgentDao())
    }

    val approvalManager: com.example.domain.agent.runtime.ApprovalManager by lazy {
        com.example.domain.agent.runtime.ApprovalManager(
            database = database,
            metricsRepository = metricsRepository,
            planEngine = planEngine
        )
    }

    val llmProvider: com.example.domain.agent.runtime.LlmProvider by lazy {
        com.example.domain.agent.runtime.OpenAiCompatibleProvider(apiKeySecureStore)
    }

    val toolDispatcher: com.example.domain.agent.runtime.ToolRegistryAndDispatcher by lazy {
        com.example.domain.agent.runtime.ToolRegistryAndDispatcher(agentTools)
    }

    val agentRunManager: com.example.domain.agent.runtime.AgentRunManager by lazy {
        com.example.domain.agent.runtime.AgentRunManager(
            database = database,
            llmProvider = llmProvider,
            dispatcher = toolDispatcher,
            memoryManager = memoryManager
        )
    }
}

class BodyOsApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
