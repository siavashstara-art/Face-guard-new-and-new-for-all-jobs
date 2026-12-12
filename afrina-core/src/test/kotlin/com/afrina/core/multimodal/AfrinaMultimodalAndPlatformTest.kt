package com.afrina.core.multimodal

import com.afrina.core.multimodal.composition.*
import com.afrina.core.multimodal.director.*
import com.afrina.core.multimodal.image.*
import com.afrina.core.multimodal.publishing.*
import com.afrina.core.multimodal.screenplay.*
import com.afrina.core.multimodal.video.*
import com.afrina.core.platform.*
import com.afrina.core.platform.inference.*
import com.afrina.core.security.CoreActorPrincipal
import com.afrina.core.security.CoreEditionKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AfrinaMultimodalAndPlatformTest {

    private val testActor = CoreActorPrincipal(
        actorId = "test-actor-1",
        edition = CoreEditionKind.CUSTOMER_STANDARD,
        tenantNamespace = "master",
    )

    @Test
    fun testVideoGenerationOrchestration() = runTest {
        val orchestrator = DefaultVideoGenerationOrchestrator()
        val caps = orchestrator.listProviderCapabilities()
        assertTrue(caps.isNotEmpty())
        assertTrue(caps.any { it.supportsTextToVideo })

        val req = VideoGenerationRequest(
            tenantNamespace = "master",
            appId = "test-app",
            prompt = "A cinematic view of Tehran mountains at dusk",
            durationSeconds = 5,
            isSandbox = true,
        )
        val res = orchestrator.generateVideo(testActor, req)
        assertTrue(res.isSuccess)
        val video = res.getOrThrow()
        assertEquals(VideoGenerationStatus.COMPLETED, video.status)
        assertNotNull(video.videoAsset)
        assertEquals(100, video.progressPercent)

        val poll = orchestrator.getJobStatus(testActor, video.jobId)
        assertTrue(poll.isSuccess)
        assertEquals(video.jobId, poll.getOrThrow().jobId)
    }

    @Test
    fun testMediaCompositionAndDurationSync() = runTest {
        val compositionEngine = DefaultMediaCompositionEngine()
        val clips = listOf(
            TimelineClip(clipId = "c1", assetUri = "file:///video1.mp4", startOffsetMs = 0L, durationMs = 4000L),
            TimelineClip(clipId = "c2", assetUri = "file:///video2.mp4", startOffsetMs = 4000L, durationMs = 3000L),
        )

        val timelineRes = compositionEngine.createTimeline(testActor, "proj-1", clips)
        assertTrue(timelineRes.isSuccess)
        val timeline = timelineRes.getOrThrow()
        assertEquals(7000L, timeline.durationMs)

        val withAudio = compositionEngine.addAudioTrack(testActor, timeline.timelineId, "file:///narration.mp3", 0L, 0.8f)
        assertTrue(withAudio.isSuccess)

        val exportRes = compositionEngine.exportComposition(testActor, timeline.timelineId, MediaExportProfile())
        assertTrue(exportRes.isSuccess)
        val job = exportRes.getOrThrow()
        assertEquals(CompositionStatus.COMPLETED, job.status)
        assertNotNull(job.exportedAssetUri)
    }

    @Test
    fun testAiDirectorOrchestratorLifecycleAndApprovals() = runTest {
        val director = DefaultAiDirectorOrchestrator(
            preProductionEngine = null,
            imageJobManager = null,
            videoJobManager = null,
            mediaCompositionEngine = null,
            workflowOrchestrator = null,
            securityPolicyEngine = null,
        )

        val initRes = director.initializeProductionProject(testActor, "cp-1", "Tehran AI Story")
        assertTrue(initRes.isSuccess)
        val proj = initRes.getOrThrow()
        assertEquals(5, proj.tasks.size)
        assertEquals(5, proj.dependencies.size)

        // Step 1: Execute next production step (hits approval checkpoint for task-img-1)
        val step1 = director.executeNextProductionStep(testActor, proj.projectId)
        assertTrue(step1.isSuccess)
        val taskImg = step1.getOrThrow().tasks.first { it.taskId == "task-img-1" }
        assertEquals(TaskStatus.AWAITING_APPROVAL, taskImg.status)

        // Step 2: Approve the pending image task
        val approveRes = director.approveTask(testActor, proj.projectId, "task-img-1")
        assertTrue(approveRes.isSuccess)
        val approvedImg = approveRes.getOrThrow().tasks.first { it.taskId == "task-img-1" }
        assertEquals(TaskStatus.COMPLETED, approvedImg.status)

        // Step 3: Generate completion report
        val reportRes = director.generateCompletionReport(testActor, proj.projectId)
        assertTrue(reportRes.isSuccess)
        val report = reportRes.getOrThrow()
        assertNotNull(report)
    }

    @Test
    fun testFirstPartyPlatformApiGatewayAndQuotas() = runTest {
        val apiKeyManager = DefaultAfrinaApiKeyManager()
        val usageMeter = DefaultAfrinaUsageMeter()
        val quotaManager = DefaultAfrinaQuotaManager()
        val modelRegistry = DefaultAfrinaModelRegistry()
        val jobManager = DefaultAfrinaInferenceJobManager()

        val gateway = DefaultAfrinaPublicApiGateway(
            apiKeyManager = apiKeyManager,
            quotaManager = quotaManager,
            usageMeter = usageMeter,
            modelRegistry = modelRegistry,
            jobManager = jobManager,
        )

        // Valid default founder key
        val founderKey = "afrina_live_founder_secret_12345"
        val jobRes = gateway.handlePublicRequest(founderKey, "IMAGE", "afrina-image-v1", "A modern smart studio")
        assertTrue(jobRes.isSuccess)
        val job = jobRes.getOrThrow()
        assertEquals("COMPLETED", job.status)

        // Check usage was recorded
        val usages = usageMeter.getUsageForCustomer("cust-founder")
        assertEquals(1, usages.size)
        assertEquals("afrina-image-v1", usages.first().modelId)

        // Test API Key revocation
        val issueRes = apiKeyManager.issueApiKey("cust-founder")
        assertTrue(issueRes.isSuccess)
        val (record, rawKey) = issueRes.getOrThrow()
        assertNotNull(apiKeyManager.validateApiKey(rawKey).getOrNull())

        apiKeyManager.revokeApiKey(record.keyId)
        assertNull(apiKeyManager.validateApiKey(rawKey).getOrNull())
    }

    @Test
    fun testSelfHostedInferenceRuntimesAndGpuWorkerAllocation() = runTest {
        val gpuWorkerManager = DefaultAfrinaGpuWorkerManager()
        val imageRuntime = DefaultAfrinaImageInferenceRuntime(gpuWorkerManager)
        val videoRuntime = DefaultAfrinaVideoInferenceRuntime(gpuWorkerManager)

        val workers = gpuWorkerManager.listWorkers()
        assertTrue(workers.size >= 2)

        // Submit Image Inference
        val imgReq = ImageInferenceRequest(jobId = "img-j1", modelId = "afrina-image-v1", prompt = "Persian geometric pattern")
        val imgRes = imageRuntime.submitImageInference(imgReq)
        assertTrue(imgRes.isSuccess)
        assertEquals("COMPLETED", imgRes.getOrThrow().status)
        assertEquals(SelfHostedOperationalState.SIMULATED_SANDBOX, imgRes.getOrThrow().operationalState)

        // Submit Video Inference
        val vidReq = VideoInferenceRequest(jobId = "vid-j1", modelId = "afrina-video-v1", prompt = "Drone flight over modern Tehran")
        val vidRes = videoRuntime.submitVideoInference(vidReq)
        assertTrue(vidRes.isSuccess)
        assertEquals("COMPLETED", vidRes.getOrThrow().status)
        assertEquals(SelfHostedOperationalState.SIMULATED_SANDBOX, vidRes.getOrThrow().operationalState)
    }

    @Test
    fun testModelLabLifecycleAndFineTuning() = runTest {
        val modelLab = com.afrina.core.lab.DefaultAfrinaModelLab()
        val datasets = modelLab.datasetRegistry.listDatasets()
        assertTrue(datasets.isNotEmpty())
        val dsValidation = modelLab.datasetRegistry.validateDataset(datasets.first().datasetId)
        assertTrue(dsValidation.isSuccess && dsValidation.getOrThrow())

        // Start LoRA fine tuning
        val ftRes = modelLab.fineTuningManager.startLoraFineTuning(testActor, "afrina-image-v1", datasets.first().datasetId)
        assertTrue(ftRes.isSuccess)
        val job = ftRes.getOrThrow()
        assertEquals(com.afrina.core.lab.TrainingJobStatus.COMPLETED, job.status)
        assertTrue(job.checkpoints.isNotEmpty())

        // Evaluate model
        val evalRes = modelLab.modelEvaluator.evaluateModel("afrina-image-v1", datasets.first().datasetId)
        assertTrue(evalRes.isSuccess)
        assertTrue(evalRes.getOrThrow().passesSafetyChecks)
    }

    @Test
    fun testDeveloperPortalAndCommercialPlans() = runTest {
        val portal = com.afrina.core.platform.portal.DefaultDeveloperPortalManager(
            apiKeyManager = DefaultAfrinaApiKeyManager(),
            usageMeter = DefaultAfrinaUsageMeter(),
            quotaManager = DefaultAfrinaQuotaManager(),
        )

        // Register new developer
        val regRes = portal.registerDeveloper("developer@example.com", "Studio Dev", "Creative Agency", "Pass12345!")
        assertTrue(regRes.isSuccess)
        val dev = regRes.getOrThrow()

        // Authenticate
        val authRes = portal.authenticateDeveloper("developer@example.com", "Pass12345!")
        assertTrue(authRes.isSuccess)

        // Register application
        val appRes = portal.registerApplication(dev.developerId, "Creative Mobile App")
        assertTrue(appRes.isSuccess)

        // Verify product catalog and commercial plans
        val catalog = portal.listProductCatalog()
        assertTrue(catalog.size >= 5)
        val plans = portal.listAvailablePlans()
        assertTrue(plans.size >= 4)
    }

    @Test
    fun testAvatarLipSyncEngine() = runTest {
        val avatarEngine = com.afrina.core.multimodal.avatar.DefaultAvatarLipSyncEngine()
        val req = com.afrina.core.multimodal.avatar.TalkingAvatarRequest(
            tenantNamespace = "master",
            appId = "test-app",
            portraitImageUri = "file:///portrait.png",
            audioSpeechUri = "file:///speech.mp3",
            expression = "SMILE",
        )
        val res = avatarEngine.generateTalkingAvatar(testActor, req)
        assertTrue(res.isSuccess)
        val avatar = res.getOrThrow()
        assertEquals("COMPLETED", avatar.status)
        assertNotNull(avatar.outputVideoUri)
        assertTrue(avatar.lipSyncAccuracyScore > 0.9f)
    }

    @Test
    fun testWebhookManagerSubscriptionAndDispatch() = runTest {
        val wm = com.afrina.core.platform.webhook.DefaultAfrinaWebhookManager()
        val regRes = wm.registerWebhook(
            customerId = "cust-1",
            targetUrl = "https://example.com/api/afrina-callback",
            secretKey = "whsec_supersecret123",
            events = setOf(com.afrina.core.platform.webhook.WebhookEventType.JOB_COMPLETED),
        )
        assertTrue(regRes.isSuccess)
        val sub = regRes.getOrThrow()

        val payload = com.afrina.core.platform.webhook.WebhookEventPayload(
            eventId = "evt-1",
            eventType = com.afrina.core.platform.webhook.WebhookEventType.JOB_COMPLETED,
            customerId = "cust-1",
            jobId = "vjob-100",
            status = "COMPLETED",
            outputAssetUri = "https://cdn.afrina.ai/v100.mp4",
        )
        val receipts = wm.dispatchEvent(payload)
        assertEquals(1, receipts.size)
        assertTrue(receipts.first().isDelivered)
        assertEquals(200, receipts.first().httpStatusCode)
        assertTrue(receipts.first().signatureHmacSha256.isNotBlank())
    }

    @Test
    fun testIndustryPresetEnginePromptGeneration() {
        val engine = com.afrina.core.multimodal.brand.DefaultAfrinaIndustryPresetEngine()
        val presets = engine.listAllPresets()
        assertEquals(4, presets.size)

        val prompt = engine.buildStructuredPrompt(
            com.afrina.core.multimodal.brand.IndustryPresetType.SALON_AND_BEAUTY_SHOWCASE,
            "Bridal hair transformation with floral hairpiece",
            "FaceCard VIP",
        )
        assertTrue(prompt.contains("[FaceCard VIP Showcase]"))
        assertTrue(prompt.contains("Bridal hair transformation"))
    }

    @Test
    fun testFairQueueingAndPromptDeduplicationCache() {
        val fq = com.afrina.core.platform.inference.DefaultAfrinaFairQueueAndCacheEngine()

        // 1. Deduplication Cache
        val key = fq.computeCacheKey("afrina-video-v1", "Tehran aerial", "steps=30")
        assertNull(fq.getCachedAsset(key))
        fq.putCachedAsset(key, "afrina-video-v1", "file:///cached/v1.mp4")
        val cached = fq.getCachedAsset(key)
        assertNotNull(cached)
        assertEquals("file:///cached/v1.mp4", cached?.outputUri)

        // 2. Weighted Fair Queueing (round-robin between customer A and B)
        fq.enqueueJob(com.afrina.core.platform.inference.QueuedInferenceJob("jA1", "custA", "m1", "pA1"))
        fq.enqueueJob(com.afrina.core.platform.inference.QueuedInferenceJob("jA2", "custA", "m1", "pA2"))
        fq.enqueueJob(com.afrina.core.platform.inference.QueuedInferenceJob("jB1", "custB", "m1", "pB1"))

        val first = fq.pollNextJobFairly()
        val second = fq.pollNextJobFairly()
        val third = fq.pollNextJobFairly()

        assertEquals("custA", first?.customerId)
        assertEquals("custB", second?.customerId) // Fairly rotated to customer B!
        assertEquals("custA", third?.customerId)
    }
}
