package com.example

import androidx.test.core.app.ApplicationProvider
import com.afrina.core.CoreCapabilityState
import com.afrina.core.integration.ExternalAppActionPayload
import com.afrina.core.integration.ExternalAppActionRequest
import com.afrina.core.integration.ExternalAppActionResult
import com.afrina.core.memory.CoreMemoryLayer
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreDeploymentConfig
import com.afrina.core.security.CoreEditionKind
import com.afrina.core.security.CoreGovernanceAction
import com.example.afrina.core.bridge.FaceCardCoreBridge
import com.example.afrina.core.di.AfrinaContainer
import com.example.afrina.core.domain.VaultCryptoManager
import com.example.afrina.core.model.AgentRole
import com.example.afrina.core.model.UserPreferences
import com.example.afrina.core.voice.AndroidAudioRecordCapturePort
import com.example.afrina.core.voice.AndroidTextToSpeechOutputPort
import com.example.afrina.facecard.core.security.CredentialInventoryProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AfrinaCoreEvolutionTest {

    @Test
    fun `container exposes unified AfrinaCoreKernel with all 9 subsystems and honest readiness audit`() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val container = AfrinaContainer(ctx)
        val audit = container.coreKernel.auditCoreReadiness()

        assertTrue(audit.size >= 9)
        val providerAudit = audit.first { it.domain == "Provider Adapters" }
        assertEquals(CoreCapabilityState.CONFIG_GATED_PENDING_CREDENTIALS, providerAudit.state)

        val securityAudit = audit.first { it.domain == "Security & Permissions" }
        assertEquals(CoreCapabilityState.IMPLEMENTED_REAL, securityAudit.state)

        // Default Preferences no longer fake a hardcoded local mock URL
        assertEquals("", UserPreferences().activeControlPlaneUrl)
    }

    @Test
    fun `facecard bridge enforces tenant isolation and denies protected core mutations and commercial API`() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val container = AfrinaContainer(ctx)
        val bridge = container.faceCardCoreBridge

        // Registered FaceCard app exists
        val apps = container.coreExternalAppGateway.observeRegisteredApps().value
        assertTrue(apps.any { it.appId == FaceCardCoreBridge.APP_ID })

        // Scoped memory write works for FaceCard tenant
        val memRes = bridge.recordBusinessMemory(
            summary = "Salon verified profile update",
            businessId = "biz-test-1",
        )
        assertTrue(memRes is ExternalAppActionResult.MemoryRecorded)

        // Core mutation via external app gateway is strictly blocked
        val blockedMutation = container.coreExternalAppGateway.dispatchAction(
            ExternalAppActionRequest(
                appId = FaceCardCoreBridge.APP_ID,
                actor = bridge.defaultCustomerActor(),
                payload = ExternalAppActionPayload.AttemptProtectedCoreMutation,
            )
        )
        assertTrue(blockedMutation is ExternalAppActionResult.DeniedSecurity)

        // Commercial API exposure fails closed unless explicitly configured by Founder
        val blockedCommercial = container.coreExternalAppGateway.dispatchAction(
            ExternalAppActionRequest(
                appId = FaceCardCoreBridge.APP_ID,
                actor = bridge.defaultCustomerActor(),
                payload = ExternalAppActionPayload.AttemptCommercialApiExposure,
            )
        )
        assertTrue(blockedCommercial is ExternalAppActionResult.DeniedSecurity)

        // Founder retains dev/test governance permissions inside isolated dev environment
        val founder = CoreActorPrincipal(
            actorId = "founder",
            edition = CoreEditionKind.MASTER_OWNER,
            tenantNamespace = CoreActorPrincipal.MASTER_TENANT_NAMESPACE,
            accountEmail = CoreActorPrincipal.FOUNDER_ACCOUNT_EMAIL,
            inIsolatedDevEnvironment = true,
            ownerApprovedWorkflow = true,
        )
        assertTrue(
            container.coreSecurityPolicyEngine.evaluateGovernanceAction(
                actor = founder,
                action = CoreGovernanceAction.RUN_ISOLATED_TESTS,
            ).isAllowed
        )
    }

    @Test
    fun `android mic capture fails closed without permission and TTS reports unconfigured honestly`() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val micPort = AndroidAudioRecordCapturePort(ctx)
        assertFalse(micPort.hasRecordPermission())
        val captureResult = micPort.startCapture()
        assertTrue(captureResult.isFailure)
        assertTrue(captureResult.exceptionOrNull() is SecurityException)

        val ttsPort = AndroidTextToSpeechOutputPort(ctx)
        assertFalse(ttsPort.isSynthesisEngineConfigured)
        ttsPort.shutdown()
    }

    @Test
    fun `credential inventory detects settings control plane token alias and keeps public control plane locked by default`() {
        val fakeVault = object : VaultCryptoManager {
            private val store = mutableMapOf("vps_control_plane_token" to "tok_abc123456")
            override fun isHardwareVaultAvailable() = true
            override fun hasStoredCredential(alias: String) = store.containsKey(alias)
            override fun storeEncryptedCredential(alias: String, plaintext: String): Result<Unit> {
                store[alias] = plaintext
                return Result.success(Unit)
            }
            override fun readDecryptedCredentialMasked(alias: String) =
                store[alias]?.let { "tok••••••456" }
            override fun deleteCredential(alias: String) {
                store.remove(alias)
            }
        }

        val defaultInventory = CredentialInventoryProvider.inspectInventory(
            vaultCryptoManager = fakeVault,
            controlPlaneUrl = "https://vps.example.com",
            deploymentConfig = CoreDeploymentConfig(), // publicCustomerAccessEnabled = false
        )
        val vaultItem = defaultInventory.first { it.serviceName.contains("Vault") }
        val controlPlaneItem = defaultInventory.first { it.serviceName.contains("Control Plane") }
        assertTrue(vaultItem.configured)
        assertFalse(controlPlaneItem.configured)

        val enabledInventory = CredentialInventoryProvider.inspectInventory(
            vaultCryptoManager = fakeVault,
            controlPlaneUrl = "https://vps.example.com",
            deploymentConfig = CoreDeploymentConfig(
                publicCustomerAccessEnabled = true,
                explicitDeploymentAuthorizationId = "founder-auth-01",
            ),
        )
        assertTrue(enabledInventory.first { it.serviceName.contains("Control Plane") }.configured)
    }

    @Test
    fun `core orchestrated agent and pipeline repositories record audit trail and require deploy approval`() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val container = AfrinaContainer(ctx)

        container.agentRepository.triggerSimulatedAgentPlan(
            projectId = "proj-core-api",
            role = AgentRole.ARCHITECT,
            promptSummary = "Audit core boundaries",
        )
        val activities = container.agentRepository.observeActivities().first()
        assertTrue(activities.any { it.toolInvoked.startsWith("core_") })

        container.pipelineRepository.triggerSimulatedDeploy(
            projectName = "proj-core-api",
            target = com.example.afrina.core.model.DeploymentTarget.API_CONTAINER,
        )
        val logs = container.notificationRepository.observeAuditLogs().first()
        assertTrue(logs.any { it.action.startsWith("WORKFLOW_DEPLOY_PAUSED_FOR_APPROVAL") })
    }
}
