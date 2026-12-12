package com.afrina.core

import com.afrina.core.agent.CoreAgentExecutionStatus
import com.afrina.core.agent.CoreAgentRole
import com.afrina.core.agent.CoreAgentTaskRequest
import com.afrina.core.agent.DefaultCoreAgentExecutor
import com.afrina.core.integration.DefaultCoreExternalAppGateway
import com.afrina.core.integration.ExternalAppActionPayload
import com.afrina.core.integration.ExternalAppActionRequest
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.integration.ExternalAppCapability
import com.afrina.core.integration.ExternalAppDescriptor
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.memory.CoreMemorySourceKind
import com.afrina.core.memory.InMemoryCoreMemoryStore
import com.afrina.core.provider.AdapterRuntimeMode
import com.afrina.core.provider.AiProviderEndpointConfig
import com.afrina.core.provider.CoreAdapterCallResult
import com.afrina.core.provider.CoreAiProviderAdapter
import com.afrina.core.provider.ProviderAdapterRegistry
import com.afrina.core.provider.RemoteHttpAiProviderAdapter
import com.afrina.core.routing.CoreAiModality
import com.afrina.core.routing.CoreAiModelDescriptor
import com.afrina.core.routing.CoreAiModelRouter
import com.afrina.core.routing.CoreAiRouteOutcome
import com.afrina.core.routing.CoreDataClassification
import com.afrina.core.routing.CorePersonaRole
import com.afrina.core.routing.CoreProviderQuotaStatus
import com.afrina.core.routing.CoreProviderRetentionPolicy
import com.afrina.core.routing.CoreProviderTier
import com.afrina.core.routing.CoreSpendingPolicy
import com.afrina.core.routing.CoreTaskComplexity
import com.afrina.core.routing.CoreTaskRoutingRequest
import com.afrina.core.routing.CoreUsageCostCategory
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreDeploymentConfig
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreGovernanceAction
import com.afrina.core.security.CoreRuntimeSecretProvider
import com.afrina.core.security.DefaultCoreSecurityPolicyEngine
import com.afrina.core.voice.CoreAudioFrame
import com.afrina.core.voice.CoreLightweightEnergyVad
import com.afrina.core.voice.CoreVoiceVadDecision
import com.afrina.core.workflow.DefaultCoreWorkflowOrchestrator
import com.afrina.core.workflow.WorkflowDefinition
import com.afrina.core.workflow.WorkflowExecutionMode
import com.afrina.core.workflow.WorkflowRunStatus
import com.afrina.core.workflow.WorkflowStepKind
import com.afrina.core.workflow.WorkflowStepSpec
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class AfrinaCoreKernelTest {

    private val founderPrincipal = CoreActorPrincipal(
        actorId = "founder",
        edition = CoreEditionKind.MASTER_OWNER,
        tenantNamespace = CoreActorPrincipal.MASTER_TENANT_NAMESPACE,
        accountEmail = CoreActorPrincipal.FOUNDER_ACCOUNT_EMAIL,
        inIsolatedDevEnvironment = true,
        ownerApprovedWorkflow = true,
    )

    private val customerPrincipal = CoreActorPrincipal(
        actorId = "cust-salon-1",
        edition = CoreEditionKind.CUSTOMER_STANDARD,
        tenantNamespace = "tenant:customer:salon-1",
        accountEmail = "salon@example.com",
        inIsolatedDevEnvironment = false,
        ownerApprovedWorkflow = false,
    )

    private fun simpleRouter(adapters: List<CoreAiProviderAdapter>): CoreAiModelRouter =
        object : CoreAiModelRouter {
            override fun spendingPolicy() = CoreSpendingPolicy()
            override fun providerStatuses(): List<CoreProviderQuotaStatus> = adapters.map { it.quotaStatus() }
            override suspend fun routeAndExecute(request: CoreTaskRoutingRequest): CoreAiRouteOutcome {
                for (adapter in adapters) {
                    val model = adapter.models.firstOrNull() ?: continue
                    when (val res = adapter.invoke(model, request)) {
                        is CoreAdapterCallResult.Success -> return CoreAiRouteOutcome.Success(
                            persona = request.persona,
                            providerId = adapter.providerId,
                            modelId = model.modelId,
                            tier = adapter.tier,
                            usageCategory = CoreUsageCostCategory.FREE_TIER,
                            dataClassification = request.dataClassification,
                            outputEn = res.outputEn,
                            outputFa = res.outputFa,
                            inputTokens = res.inputTokens,
                            outputTokens = res.outputTokens,
                            estimatedApiCostUsd = 0.0,
                            estimatedInfraCostUsd = 0.0,
                            fallbackTriggered = false,
                            isSimulatedExecution = res.isSimulatedExecution,
                        )
                        else -> continue
                    }
                }
                return CoreAiRouteOutcome.PausedQuotaOrProviderUnavailable(
                    messageEn = "No configured live provider available",
                    messageFa = "هیچ ارائه‌دهنده زنده پیکربندی نشده است",
                    attemptedProviders = adapters.map { it.providerId },
                )
            }
        }

    @Test
    fun `remote http provider adapter fails closed when unconfigured or SSRF target, and succeeds only with live server`() = runBlocking {
        val model = CoreAiModelDescriptor(
            modelId = "remote/coder-v1",
            providerId = "remote-proxy",
            displayName = "Remote Proxy",
            tier = CoreProviderTier.FREE_CLOUD,
            maxComplexity = CoreTaskComplexity.STANDARD,
            supportsCoding = true,
            supportsMultilingualFaEn = true,
            supportedModalities = setOf(CoreAiModality.TEXT),
            avgLatencyMs = 200,
            costPer1kInputUsd = 0.0,
            costPer1kOutputUsd = 0.0,
        )
        val retention = CoreProviderRetentionPolicy("Server proxy", "پروکسی سرور", false, false)

        // 1. Missing URL + missing token -> Unconfigured
        val unconfigured = RemoteHttpAiProviderAdapter(
            config = AiProviderEndpointConfig(
                providerId = "remote-proxy",
                displayName = "Remote Proxy",
                tier = CoreProviderTier.FREE_CLOUD,
                endpointUrl = null,
                credentialAlias = "vps_control_plane_token",
                models = listOf(model),
                retentionPolicy = retention,
            ),
            secretProvider = CoreRuntimeSecretProvider { null },
        )
        assertEquals(AdapterRuntimeMode.UNCONFIGURED, unconfigured.runtimeMode)
        val missingRes = unconfigured.invoke(
            model,
            CoreTaskRoutingRequest(CorePersonaRole.ARCHITECT_STRATEGIST, "Test", "Hi", CoreTaskComplexity.SIMPLE),
        )
        assertTrue(missingRes is CoreAdapterCallResult.Unconfigured)

        // 2. Private/loopback endpoint blocked by default SSRF guard
        val blockedLocal = RemoteHttpAiProviderAdapter(
            config = AiProviderEndpointConfig(
                providerId = "remote-proxy",
                displayName = "Remote Proxy",
                tier = CoreProviderTier.FREE_CLOUD,
                endpointUrl = "https://127.0.0.1:8443/v1/complete",
                credentialAlias = "vps_control_plane_token",
                models = listOf(model),
                retentionPolicy = retention,
                allowLocalDevHostForTest = false,
            ),
            secretProvider = CoreRuntimeSecretProvider { "test-runtime-token" },
        )
        assertEquals(AdapterRuntimeMode.UNCONFIGURED, blockedLocal.runtimeMode)

        // 3. Explicit test server HTTP call -> Success with isSimulatedExecution = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/complete") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            val body = if (auth == "Bearer runtime-test-secret") {
                """{"outputEn":"Real response from proxy","outputFa":"پاسخ واقعی پروکسی","inputTokens":14,"outputTokens":22}"""
            } else {
                """{"outputEn":"","outputFa":""}"""
            }
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(if (auth == "Bearer runtime-test-secret") 200 else 401, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val port = server.address.port
            val liveAdapter = RemoteHttpAiProviderAdapter(
                config = AiProviderEndpointConfig(
                    providerId = "remote-proxy",
                    displayName = "Live Test Proxy",
                    tier = CoreProviderTier.FREE_CLOUD,
                    endpointUrl = "http://127.0.0.1:$port/v1/complete",
                    credentialAlias = "vps_control_plane_token",
                    models = listOf(model),
                    retentionPolicy = retention,
                    allowLocalDevHostForTest = true,
                ),
                secretProvider = CoreRuntimeSecretProvider { alias ->
                    if (alias == "vps_control_plane_token") "runtime-test-secret" else null
                },
            )
            assertEquals(AdapterRuntimeMode.LIVE_CONFIGURED, liveAdapter.runtimeMode)
            val ok = liveAdapter.invoke(
                model,
                CoreTaskRoutingRequest(CorePersonaRole.BUILDER_ENGINEER, "Verify", "Hello", CoreTaskComplexity.SIMPLE),
            )
            assertTrue(ok is CoreAdapterCallResult.Success)
            val success = ok as CoreAdapterCallResult.Success
            assertFalse(success.isSimulatedExecution)
            assertEquals("Real response from proxy", success.outputEn)
            assertEquals(14, success.inputTokens)
            assertEquals(22, success.outputTokens)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `founder retains full dev permissions while customer edition and public deployment stay strictly locked`() {
        val security = DefaultCoreSecurityPolicyEngine()

        // Founder allowed dev & testing inside isolated environment + owner approval
        assertTrue(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.PROPOSE_CODE).isAllowed
        )
        assertTrue(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.RUN_ISOLATED_TESTS).isAllowed
        )
        assertTrue(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.MODIFY_AFRINA_CORE).isAllowed
        )

        // Founder outside isolated dev env is denied automated code mutation
        assertFalse(
            security.evaluateGovernanceAction(
                founderPrincipal.copy(inIsolatedDevEnvironment = false),
                CoreGovernanceAction.GENERATE_CODE_PATCH,
            ).isAllowed
        )

        // Customer blocked from Core, Licensing, Security, Execution Policy, Cross-Tenant
        assertFalse(
            security.evaluateGovernanceAction(customerPrincipal, CoreGovernanceAction.MODIFY_AFRINA_CORE).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(customerPrincipal, CoreGovernanceAction.MODIFY_LICENSING).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(customerPrincipal, CoreGovernanceAction.MODIFY_SECURITY_CONTROLS).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(customerPrincipal, CoreGovernanceAction.MODIFY_INTERNAL_EXECUTION_POLICIES).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(
                customerPrincipal,
                CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                targetTenantNamespace = "tenant:customer:other",
            ).isAllowed
        )

        // Public customer access & commercial API & unrestricted deployment fail closed by default
        assertFalse(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.ENABLE_PUBLIC_CUSTOMER_ACCESS).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.ENABLE_COMMERCIAL_API_ACCESS).isAllowed
        )
        assertFalse(
            security.evaluateGovernanceAction(founderPrincipal, CoreGovernanceAction.UNRESTRICTED_EXTERNAL_DEPLOYMENT).isAllowed
        )

        // Customer cannot open public deployment config
        assertFalse(
            security.updateDeploymentConfig(
                customerPrincipal,
                CoreDeploymentConfig(publicCustomerAccessEnabled = true, explicitDeploymentAuthorizationId = "forged"),
            ).isAllowed
        )

        // Founder without explicitDeploymentAuthorizationId cannot enable public deployment
        assertFalse(
            security.updateDeploymentConfig(
                founderPrincipal,
                CoreDeploymentConfig(publicCustomerAccessEnabled = true, explicitDeploymentAuthorizationId = null),
            ).isAllowed
        )
    }

    @Test
    fun `agent executor enforces human gate and workflow orchestrator handles pause approval and rollback`() = runTest {
        val security = DefaultCoreSecurityPolicyEngine()
        val liveReadyAdapter = object : CoreAiProviderAdapter {
            override val providerId = "test-live"
            override val displayName = "Test Live"
            override val tier = CoreProviderTier.FREE_CLOUD
            override val runtimeMode = AdapterRuntimeMode.LIVE_CONFIGURED
            override val retentionPolicy = CoreProviderRetentionPolicy("Zero", "صفر", false, false)
            override val models = listOf(
                CoreAiModelDescriptor(
                    modelId = "test/coder",
                    providerId = providerId,
                    displayName = "Test Coder",
                    tier = tier,
                    maxComplexity = CoreTaskComplexity.COMPLEX_REASONING,
                    supportsCoding = true,
                    supportsMultilingualFaEn = true,
                    supportedModalities = setOf(CoreAiModality.TEXT),
                    avgLatencyMs = 50,
                    costPer1kInputUsd = 0.0,
                    costPer1kOutputUsd = 0.0,
                )
            )
            override fun quotaStatus() = CoreProviderQuotaStatus(providerId, displayName, tier, true, 10, 10, retentionPolicy, "", "", false)
            override suspend fun invoke(model: CoreAiModelDescriptor, request: CoreTaskRoutingRequest) =
                CoreAdapterCallResult.Success("Executed ${request.taskTitle}", "اجرا شد", 10, 15, isSimulatedExecution = false)
        }

        val executor = DefaultCoreAgentExecutor(simpleRouter(listOf(liveReadyAdapter)), security)
        val orchestrator = DefaultCoreWorkflowOrchestrator(executor, security)

        // Privileged deployment tool pauses for human gate
        val gated = executor.executeAgentTask(
            CoreAgentTaskRequest(
                actor = founderPrincipal,
                projectId = "afrina-core",
                role = CoreAgentRole.DEPLOYMENT_ASSISTANT,
                taskTitle = "Prod push",
                prompt = "Deploy",
                requestedTool = "deploy.production",
            )
        )
        assertEquals(CoreAgentExecutionStatus.AWAITING_HUMAN_APPROVAL, gated.status)

        val approved = executor.resolvePendingApproval(gated.executionId, approved = true)!!
        assertEquals(CoreAgentExecutionStatus.COMPLETED, approved.status)
        assertFalse(approved.isSimulated)

        // Multi-step workflow pauses at step 2 until human approval, then completes
        val workflow = WorkflowDefinition(
            workflowId = "wf-release-check",
            projectId = "afrina-core",
            name = "Release Verification Pipeline",
            mode = WorkflowExecutionMode.LOCAL_DRY_RUN_SANDBOX,
            steps = listOf(
                WorkflowStepSpec("step-policy", "Verify policy", WorkflowStepKind.POLICY_VERIFICATION),
                WorkflowStepSpec("step-review", "Code review", WorkflowStepKind.AGENT_REASONING, CoreAgentRole.CODE_REVIEWER, "git.diff", "Review diff", requiresHumanApproval = true, dependsOnStepIds = listOf("step-policy")),
                WorkflowStepSpec("step-dryrun", "Dry-run build", WorkflowStepKind.REMOTE_BUILD_OR_DEPLOY, prompt = "Run build", dependsOnStepIds = listOf("step-review")),
            ),
        )
        val pausedRun = orchestrator.executeWorkflow(workflow, founderPrincipal)
        assertEquals(WorkflowRunStatus.PAUSED_FOR_APPROVAL, pausedRun.status)

        val resumedRun = orchestrator.approvePausedStep(pausedRun.runId, "step-review", founderPrincipal)!!
        assertEquals(WorkflowRunStatus.COMPLETED, resumedRun.status)
        assertEquals(3, resumedRun.stepRecords.size)

        // Unconfigured remote mode fails cleanly and marks rollback
        val failedRemoteRun = orchestrator.executeWorkflow(
            workflow.copy(
                mode = WorkflowExecutionMode.CONFIGURED_REMOTE_CONTROL_PLANE,
                steps = listOf(WorkflowStepSpec("remote-build", "Remote VPS build", WorkflowStepKind.REMOTE_BUILD_OR_DEPLOY, prompt = "Build")),
            ),
            founderPrincipal,
        )
        assertEquals(WorkflowRunStatus.FAILED_ROLLED_BACK, failedRemoteRun.status)
        assertTrue(failedRemoteRun.rollbackTriggered)
    }

    @Test
    fun `external app gateway isolates tenant and blocks protected core mutation`() = runTest {
        val security = DefaultCoreSecurityPolicyEngine()
        val memory = InMemoryCoreMemoryStore()
        val router = simpleRouter(emptyList())
        val executor = DefaultCoreAgentExecutor(router, security)
        val gateway = DefaultCoreExternalAppGateway(router, memory, executor, security)

        gateway.registerApp(
            ExternalAppDescriptor(
                appId = "facecard",
                displayName = "FaceCard",
                verticalDomain = "Beauty & Service Business OS",
                maxEdition = CoreEditionKind.CUSTOMER_STANDARD,
                tenantNamespace = customerPrincipal.tenantNamespace,
                grantedCapabilities = setOf(
                    ExternalAppCapability.AI_ASSISTANT_QUERY,
                    ExternalAppCapability.TENANT_MEMORY_READ_WRITE,
                    ExternalAppCapability.AGENT_OPERATIONAL_REVIEW,
                ),
            )
        )

        // Valid memory write for FaceCard tenant succeeds
        val memRes = gateway.dispatchAction(
            ExternalAppActionRequest(
                appId = "facecard",
                actor = customerPrincipal,
                payload = ExternalAppActionPayload.RecordScopedMemory(
                    layer = CoreMemoryLayer.MEDIUM_TERM_EPISODIC_PROJECT,
                    summary = "Salon verified neighborhood profile",
                ),
            )
        )
        assertTrue(memRes is ExternalAppActionResult.MemoryRecorded)

        // Attempted Core mutation through FaceCard fails closed
        val mutationRes = gateway.dispatchAction(
            ExternalAppActionRequest(
                appId = "facecard",
                actor = customerPrincipal,
                payload = ExternalAppActionPayload.AttemptProtectedCoreMutation,
            )
        )
        assertTrue(mutationRes is ExternalAppActionResult.DeniedSecurity)

        // Attempted commercial API exposure without explicit config fails closed
        val commercialRes = gateway.dispatchAction(
            ExternalAppActionRequest(
                appId = "facecard",
                actor = customerPrincipal,
                payload = ExternalAppActionPayload.AttemptCommercialApiExposure,
            )
        )
        assertTrue(commercialRes is ExternalAppActionResult.DeniedSecurity)

        // Cross-tenant actor spoof rejected
        val crossTenantRes = gateway.dispatchAction(
            ExternalAppActionRequest(
                appId = "facecard",
                actor = customerPrincipal.copy(tenantNamespace = "tenant:customer:intruder"),
                payload = ExternalAppActionPayload.RecordScopedMemory(CoreMemoryLayer.SHORT_TERM_WORKING, "Hack"),
            )
        )
        assertTrue(crossTenantRes is ExternalAppActionResult.DeniedSecurity)

        // VAD & memory store sanity check
        val vad = CoreLightweightEnergyVad()
        val eval = vad.evaluateFrame(CoreAudioFrame(1L, 20L, rmsEnergy = 0.005))
        assertEquals(CoreVoiceVadDecision.SILENCE, eval.decision)
        assertEquals(1, memory.queryMemories(customerPrincipal.tenantNamespace).size)
        assertEquals(0, memory.queryMemories("tenant:customer:other").size)
    }
}
