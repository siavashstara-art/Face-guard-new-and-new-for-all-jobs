package com.example.afrina.core.di

import android.content.Context
import com.afrina.core.AfrinaCoreKernel
import com.afrina.core.agent.CoreAgentExecutor
import com.afrina.core.agent.DefaultCoreAgentExecutor
import com.afrina.core.integration.CoreExternalAppGateway
import com.afrina.core.integration.DefaultCoreExternalAppGateway
import com.afrina.core.provider.AiProviderEndpointConfig
import com.afrina.core.provider.ProviderAdapterRegistry
import com.afrina.core.provider.RemoteHttpAiProviderAdapter
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelDescriptor
import com.afrina.core.routing.CoreProviderRetentionPolicy
import com.afrina.core.routing.CoreProviderTier
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.runtime.AfrinaCoreRuntime
import com.afrina.core.sdk.AfrinaSdkFactory
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreDeploymentConfig
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.security.CoreSecurityPolicyEngine
import com.afrina.core.security.DefaultCoreSecurityPolicyEngine
import com.afrina.core.workflow.CoreWorkflowOrchestrator
import com.afrina.core.workflow.DefaultCoreWorkflowOrchestrator
import com.afrina.core.workflow.InProcessWorkflowScheduler
import com.afrina.core.multimodal.DefaultCoreMultimodalEngine
import com.afrina.core.multimodal.image.DefaultImageGenerationJobManager
import com.afrina.core.multimodal.screenplay.DefaultCreativePreProductionEngine
import com.afrina.core.multimodal.video.DefaultVideoGenerationOrchestrator
import com.afrina.core.multimodal.composition.DefaultMediaCompositionEngine
import com.example.afrina.core.ai.CentralAiProviderRouter
import com.example.afrina.core.ai.FreeTierFallbackProxyAdapter
import com.example.afrina.core.ai.FreeTierPrimaryProxyAdapter
import com.example.afrina.core.ai.PaidFrontierCloudAdapter
import com.example.afrina.core.ai.PersonaDispatcher
import com.example.afrina.core.ai.SelfHostedOpenWeightAdapter
import com.example.afrina.core.bridge.AppToCoreProviderAdapterBridge
import com.example.afrina.core.bridge.CoreAffectiveRegulatorBridge
import com.example.afrina.core.bridge.CoreAiRouterBridge
import com.example.afrina.core.bridge.CoreGuardianTwinBridge
import com.example.afrina.core.bridge.CoreMemoryStoreBridge
import com.example.afrina.core.bridge.CorePersonaIdentityBridge
import com.example.afrina.core.bridge.CorePersonaOrchestratorBridge
import com.example.afrina.core.bridge.CoreToAppProviderAdapterBridge
import com.example.afrina.core.bridge.FaceCardCoreBridge
import com.example.afrina.core.bridge.RemoteControlPlaneStepRunner
import com.example.afrina.core.bridge.RoomWorkflowRunStore
import com.example.afrina.core.data.local.AfrinaDatabase
import com.example.afrina.core.data.local.DataStorePreferencesRepository
import com.example.afrina.core.data.repository.AiRouterRepositoryImpl
import com.example.afrina.core.data.repository.CoreOrchestratedAgentRepository
import com.example.afrina.core.data.repository.CoreOrchestratedPipelineRepository
import com.example.afrina.core.data.repository.LocalNotificationRepository
import com.example.afrina.core.data.repository.LocalProjectRepository
import com.example.afrina.core.data.repository.SeedDataInitializer
import com.example.afrina.core.data.repository.SimulatedAgentRepository
import com.example.afrina.core.data.repository.SimulatedPipelineRepository
import com.example.afrina.core.data.repository.toPaidApprovalGrant
import com.example.afrina.core.domain.AgentRepository
import com.example.afrina.core.domain.AiRouterRepository
import com.example.afrina.core.domain.NotificationRepository
import com.example.afrina.core.domain.PersonaArchitectureRepository
import com.example.afrina.core.domain.PersonaIdentityCustomizationRepository
import com.example.afrina.core.domain.PipelineRepository
import com.example.afrina.core.domain.PreferencesRepository
import com.example.afrina.core.domain.ProjectRepository
import com.example.afrina.core.domain.VaultCryptoManager
import com.example.afrina.core.domain.VoiceConversationRepository
import com.example.afrina.core.model.ApprovalStatus
import com.example.afrina.core.network.SecureHttpClientFactory
import com.example.afrina.core.persona.AffectiveRegulationEngine
import com.example.afrina.core.persona.AfrinaEdition
import com.example.afrina.core.persona.CentralPersonaOrchestrator
import com.example.afrina.core.persona.GuardianDigitalTwinGuard
import com.example.afrina.core.persona.PersonaIdentityEngine
import com.example.afrina.core.persona.SharedMemoryManager
import com.example.afrina.core.security.AndroidKeystoreVault
import com.example.afrina.core.voice.AndroidAudioRecordCapturePort
import com.example.afrina.core.voice.AndroidSpeechRecognizerSttPort
import com.example.afrina.core.voice.AndroidTextToSpeechOutputPort
import com.example.afrina.core.voice.AppAndroidMicrophoneCapturePort
import com.example.afrina.core.voice.CompositeSpeechToTextPort
import com.example.afrina.core.voice.RealTimeVoiceConversationEngine
import com.example.afrina.core.voice.RemoteHttpSpeechToTextPort
import com.example.afrina.facecard.core.media.LocalPrivateMediaStorage
import com.example.afrina.facecard.core.media.MediaStoragePort
import com.example.afrina.facecard.data.repository.FaceCardRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Unified Constructor-Injection container wiring `:app` features directly into
 * the independent `:afrina-core` kernel while preserving all existing Room,
 * Persona, Voice, Workflow, Security, SDK, and FaceCard capabilities.
 */
class AfrinaContainer(context: Context) {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: AfrinaDatabase = AfrinaDatabase.build(context)

    private val keystoreVault = AndroidKeystoreVault(context)
    val vaultCryptoManager: VaultCryptoManager = keystoreVault

    val preferencesRepository: PreferencesRepository = DataStorePreferencesRepository(context)
    val projectRepository: ProjectRepository = LocalProjectRepository(database)

    @Volatile
    private var configuredControlPlaneUrl: String? = null

    private val runtimeSecretProvider = CoreRuntimeSecretProvider { alias ->
        keystoreVault.readRuntimeCredentialForTransport(alias)
    }
    private val secureHttpClient = SecureHttpClientFactory.createClient(enableBodyLogs = false)

    // Security & Founder vs Customer edition boundary (public & commercial APIs disabled fail-closed by default)
    val coreSecurityPolicyEngine: CoreSecurityPolicyEngine = DefaultCoreSecurityPolicyEngine(
        initialDeploymentConfig = CoreDeploymentConfig(
            publicCustomerAccessEnabled = false,
            commercialApiAccessEnabled = false,
            unrestrictedExternalDeploymentEnabled = false,
            explicitDeploymentAuthorizationId = null,
        )
    )

    // Config-gated remote HTTPS AI provider adapter (fails closed when unconfigured; real HTTP when configured)
    private val remoteProxyAdapter = RemoteHttpAiProviderAdapter(
        config = AiProviderEndpointConfig(
            providerId = "server-proxy-live-https",
            displayName = "Owner Server Proxy (HTTPS)",
            tier = CoreProviderTier.FREE_CLOUD,
            endpointUrl = configuredControlPlaneUrl?.takeIf { it.startsWith("https://") }
                ?.let { "${it.trimEnd('/')}/v1/ai/complete" },
            credentialAlias = "vps_control_plane_token",
            models = listOf(
                CoreAiModelDescriptor(
                    modelId = "proxy/live-router-v1",
                    providerId = "server-proxy-live-https",
                    displayName = "Live Server Proxy Model",
                    tier = CoreProviderTier.FREE_CLOUD,
                    maxComplexity = CoreTaskComplexity.COMPLEX_REASONING,
                    supportsCoding = true,
                    supportsMultilingualFaEn = true,
                    supportedModalities = setOf(CoreAiModality.TEXT),
                    avgLatencyMs = 350,
                    costPer1kInputUsd = 0.0,
                    costPer1kOutputUsd = 0.0,
                )
            ),
            retentionPolicy = CoreProviderRetentionPolicy(
                summaryEn = "Owner HTTPS backend proxy (zero embedded secrets in APK).",
                summaryFa = "پروکسی HTTPS مالک (بدون ذخیره کلید در APK).",
                trainsOnInput = false,
                allowsSensitiveDataByDefault = false,
            ),
            requiresBearerToken = true,
            endpointUrlProvider = {
                configuredControlPlaneUrl?.takeIf { it.startsWith("https://") }
                    ?.let { "${it.trimEnd('/')}/v1/ai/complete" }
            },
        ),
        secretProvider = runtimeSecretProvider,
        httpClient = secureHttpClient,
    )

    private val freePrimaryAdapter = FreeTierPrimaryProxyAdapter()
    private val freeFallbackAdapter = FreeTierFallbackProxyAdapter()
    private val selfHostedAdapter = SelfHostedOpenWeightAdapter()
    private val paidFrontierAdapter = PaidFrontierCloudAdapter()

    val coreProviderRegistry = ProviderAdapterRegistry(
        listOf(
            remoteProxyAdapter,
            AppToCoreProviderAdapterBridge(freePrimaryAdapter),
            AppToCoreProviderAdapterBridge(freeFallbackAdapter),
            AppToCoreProviderAdapterBridge(selfHostedAdapter),
            AppToCoreProviderAdapterBridge(paidFrontierAdapter),
        )
    )

    private val centralAiProviderRouter = CentralAiProviderRouter(
        adapters = listOf(
            CoreToAppProviderAdapterBridge(remoteProxyAdapter),
            freePrimaryAdapter,
            freeFallbackAdapter,
            selfHostedAdapter,
            paidFrontierAdapter,
        ),
        approvalGrantResolver = { proposalId ->
            database.paidInferenceApprovalDao().getById(proposalId)
                ?.takeIf { it.status == ApprovalStatus.EXECUTING.name && !it.isExecuted }
                ?.toPaidApprovalGrant()
        },
    )
    private val personaDispatcher = PersonaDispatcher(centralAiProviderRouter)
    private val coreAiRouterBridge = CoreAiRouterBridge(centralAiProviderRouter)

    val aiRouterRepository: AiRouterRepository = AiRouterRepositoryImpl(
        db = database,
        router = centralAiProviderRouter,
        dispatcher = personaDispatcher,
    )

    private val masterMemoryManager = SharedMemoryManager(
        sharedMemoryDao = database.sharedMemoryDao(),
        memorySummaryDao = database.memorySummaryDao(),
        persistenceScope = appScope,
    )
    private val affectiveEngine = AffectiveRegulationEngine()
    private val guardianTwinGuard = GuardianDigitalTwinGuard()

    val personaIdentityRepository: PersonaIdentityCustomizationRepository = PersonaIdentityEngine(
        masterMemoryManager = masterMemoryManager,
        auditLogDao = database.auditLogDao(),
        database = database,
    )

    val personaArchitectureRepository: PersonaArchitectureRepository = CentralPersonaOrchestrator(
        edition = AfrinaEdition.MASTER_OWNER,
        aiRouterRepository = aiRouterRepository,
        auditLogDao = database.auditLogDao(),
        memoryManager = masterMemoryManager,
        affectiveEngine = affectiveEngine,
        guardianTwinGuard = guardianTwinGuard,
        personaIdentityRepository = personaIdentityRepository,
    )

    private val hardwareMicPort = AndroidAudioRecordCapturePort(context)
    private val remoteSttPort = RemoteHttpSpeechToTextPort(
        endpointUrlProvider = {
            configuredControlPlaneUrl?.takeIf { it.startsWith("https://") }
                ?.let { "${it.trimEnd('/')}/v1/voice/transcribe" }
        },
        secretProvider = runtimeSecretProvider,
        httpClient = secureHttpClient,
    )
    private val androidSttPort = AndroidSpeechRecognizerSttPort(context)
    private val compositeSttPort = CompositeSpeechToTextPort(
        listOf(remoteSttPort, androidSttPort)
    )
    private val platformTtsPort = AndroidTextToSpeechOutputPort(context)

    private val voiceEngine = RealTimeVoiceConversationEngine(
        personaArchitectureRepository = personaArchitectureRepository,
        identityRepository = personaIdentityRepository,
        micCapturePort = AppAndroidMicrophoneCapturePort(hardwareMicPort),
        speechToTextEngine = compositeSttPort,
        speechOutputPort = platformTtsPort,
        auditLogDao = database.auditLogDao(),
        engineScope = appScope,
    )
    val voiceConversationRepository: VoiceConversationRepository = voiceEngine

    val coreAgentExecutor: CoreAgentExecutor = DefaultCoreAgentExecutor(
        aiModelRouter = coreAiRouterBridge,
        securityPolicyEngine = coreSecurityPolicyEngine,
    )

    private val remoteControlPlaneRunner = RemoteControlPlaneStepRunner(
        endpointUrlProvider = { configuredControlPlaneUrl },
        secretProvider = runtimeSecretProvider,
        httpClient = secureHttpClient,
    )

    private val coreMemoryStoreBridge = CoreMemoryStoreBridge(masterMemoryManager)
    val coreExternalAppGateway: CoreExternalAppGateway = DefaultCoreExternalAppGateway(
        aiModelRouter = coreAiRouterBridge,
        memoryStore = coreMemoryStoreBridge,
        agentExecutor = coreAgentExecutor,
        securityPolicyEngine = coreSecurityPolicyEngine,
    )

    private val roomWorkflowRunStore = RoomWorkflowRunStore(database.workflowDao())
    private val workflowScheduler = InProcessWorkflowScheduler(appScope, roomWorkflowRunStore)

    val coreWorkflowOrchestrator: CoreWorkflowOrchestrator = DefaultCoreWorkflowOrchestrator(
        agentExecutor = coreAgentExecutor,
        securityPolicyEngine = coreSecurityPolicyEngine,
        remoteStepRunner = remoteControlPlaneRunner,
        aiRouter = coreAiRouterBridge,
        memoryStore = coreMemoryStoreBridge,
        externalAppGateway = coreExternalAppGateway,
        runStore = roomWorkflowRunStore,
        scheduler = workflowScheduler,
    )

    private val founderPrincipal = CoreActorPrincipal(
        actorId = "founder",
        edition = CoreEditionKind.MASTER_OWNER,
        tenantNamespace = CoreActorPrincipal.MASTER_TENANT_NAMESPACE,
        accountEmail = CoreActorPrincipal.FOUNDER_ACCOUNT_EMAIL,
        inIsolatedDevEnvironment = true,
        ownerApprovedWorkflow = true,
    )

    private val simulatedAgentDelegate = SimulatedAgentRepository(database, aiRouterRepository)
    val agentRepository: AgentRepository = CoreOrchestratedAgentRepository(
        db = database,
        coreAgentExecutor = coreAgentExecutor,
        activePrincipalProvider = { founderPrincipal },
        fallbackDelegate = simulatedAgentDelegate,
    )

    private val simulatedPipelineDelegate = SimulatedPipelineRepository(database, vaultCryptoManager)
    val pipelineRepository: PipelineRepository = CoreOrchestratedPipelineRepository(
        db = database,
        vaultCryptoManager = vaultCryptoManager,
        workflowOrchestrator = coreWorkflowOrchestrator,
        remoteStepRunner = remoteControlPlaneRunner,
        activePrincipalProvider = { founderPrincipal },
        fallbackDelegate = simulatedPipelineDelegate,
    )

    val notificationRepository: NotificationRepository = LocalNotificationRepository(database)

    val multimodalEngine = DefaultCoreMultimodalEngine(
        aiRouter = coreAiRouterBridge,
        securityPolicyEngine = coreSecurityPolicyEngine,
        secretProvider = runtimeSecretProvider,
    )

    private val imageJobManager = DefaultImageGenerationJobManager(multimodalEngine)

    val creativePreProductionEngine = DefaultCreativePreProductionEngine(
        aiRouter = coreAiRouterBridge,
        multimodalOrchestrator = multimodalEngine,
        imageJobManager = imageJobManager,
    )

    val videoGenerationOrchestrator = DefaultVideoGenerationOrchestrator()
    val mediaCompositionEngine = DefaultMediaCompositionEngine()

    val coreKernel = AfrinaCoreKernel(
        aiRouter = coreAiRouterBridge,
        providerRegistry = coreProviderRegistry,
        personaOrchestrator = CorePersonaOrchestratorBridge(personaArchitectureRepository, affectiveEngine),
        personaIdentityService = CorePersonaIdentityBridge(personaIdentityRepository),
        affectiveRegulator = CoreAffectiveRegulatorBridge(affectiveEngine),
        guardianTwinService = CoreGuardianTwinBridge(guardianTwinGuard),
        memoryStore = coreMemoryStoreBridge,
        agentExecutor = coreAgentExecutor,
        workflowOrchestrator = coreWorkflowOrchestrator,
        voiceEngine = voiceEngine,
        securityPolicyEngine = coreSecurityPolicyEngine,
        secretVaultPort = vaultCryptoManager,
        externalAppGateway = coreExternalAppGateway,
        multimodalEngine = multimodalEngine,
        creativePreProductionEngine = creativePreProductionEngine,
        videoGenerationOrchestrator = videoGenerationOrchestrator,
        mediaCompositionEngine = mediaCompositionEngine,
    )

    val coreRuntime: AfrinaCoreRuntime
        get() = coreKernel

    val afrinaSdkFactory: AfrinaSdkFactory = AfrinaSdkFactory(coreKernel)

    val faceCardCoreBridge = FaceCardCoreBridge(
        externalAppGateway = coreExternalAppGateway,
        sdkFactory = afrinaSdkFactory,
    )

    val mediaStoragePort: MediaStoragePort = LocalPrivateMediaStorage(context)
    val faceCardRepository: FaceCardRepository = FaceCardRepository(
        db = database,
        mediaStorage = mediaStoragePort,
    )

    init {
        appScope.launch {
            SeedDataInitializer.ensureSeeded(database)
            masterMemoryManager.hydrateFromPersistence()
            coreWorkflowOrchestrator.hydrateAndRecoverInterruptedRuns()
        }
        appScope.launch {
            preferencesRepository.observePreferences().collect { prefs ->
                configuredControlPlaneUrl = prefs.activeControlPlaneUrl.takeIf { it.isNotBlank() }
            }
        }
    }
}
