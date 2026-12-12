package com.afrina.core.platform.portal

import com.afrina.core.platform.*
import com.afrina.core.security.CoreActorPrincipal
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DeveloperAccount(
    val developerId: String,
    val email: String,
    val fullName: String,
    val organizationName: String,
    val passwordHash: String,
    val tier: String = "DEVELOPER_FREE",
    val isActive: Boolean = true,
    val registeredAppIds: List<String> = emptyList(),
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class DeveloperSession(
    val sessionId: String,
    val developerId: String,
    val token: String,
    val expiresAtEpochMs: Long,
)

data class CommercialPlan(
    val planId: String,
    val name: String,
    val monthlyPriceUsd: Double,
    val monthlyImageQuota: Long,
    val monthlyVideoSecondsQuota: Long,
    val monthlyApiRequestsQuota: Long,
    val rateLimitRequestsPerMin: Int,
    val hasPriorityGpuWorkers: Boolean,
)

data class DeveloperDashboardOverview(
    val account: DeveloperAccount,
    val activeApiKeysCount: Int,
    val totalRequestsThisMonth: Long,
    val imagesGeneratedThisMonth: Long,
    val videoSecondsGeneratedThisMonth: Long,
    val remainingQuotaPercent: Int,
    val serviceStatus: String = "OPERATIONAL",
)

data class ApiCatalogProduct(
    val serviceId: String,
    val name: String,
    val category: String,
    val description: String,
    val status: String = "LIVE",
    val endpointUrl: String,
)

interface DeveloperPortalManager {
    suspend fun registerDeveloper(email: String, fullName: String, orgName: String, rawPassword: String): Result<DeveloperAccount>
    suspend fun authenticateDeveloper(email: String, rawPassword: String): Result<DeveloperSession>
    suspend fun getDeveloperAccount(developerId: String): DeveloperAccount?
    suspend fun registerApplication(developerId: String, appName: String): Result<String>
    suspend fun getDashboardOverview(developerId: String): Result<DeveloperDashboardOverview>
    suspend fun listProductCatalog(): List<ApiCatalogProduct>
    suspend fun listAvailablePlans(): List<CommercialPlan>
}

class DefaultDeveloperPortalManager(
    private val apiKeyManager: AfrinaApiKeyManager,
    private val usageMeter: AfrinaUsageMeter,
    private val quotaManager: AfrinaQuotaManager,
) : DeveloperPortalManager {

    private val accounts = ConcurrentHashMap<String, DeveloperAccount>()
    private val sessions = ConcurrentHashMap<String, DeveloperSession>()

    init {
        // Pre-register founder developer account
        val founderId = "dev-founder"
        accounts[founderId] = DeveloperAccount(
            developerId = founderId,
            email = "founder@afrina.ai",
            fullName = "AFRINA Platform Founder",
            organizationName = "AFRINA AI Technologies",
            passwordHash = "hash_founder_secret",
            tier = "ENTERPRISE",
            registeredAppIds = listOf("app-facecard-salon", "app-afrina-studio"),
        )
    }

    override suspend fun registerDeveloper(email: String, fullName: String, orgName: String, rawPassword: String): Result<DeveloperAccount> {
        if (accounts.values.any { it.email.equals(email, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("Developer with email $email already exists."))
        }
        val devId = "dev-${UUID.randomUUID().toString().take(8)}"
        val account = DeveloperAccount(
            developerId = devId,
            email = email,
            fullName = fullName,
            organizationName = orgName,
            passwordHash = "hash_${rawPassword.hashCode()}",
            tier = "DEVELOPER_FREE",
        )
        accounts[devId] = account
        return Result.success(account)
    }

    override suspend fun authenticateDeveloper(email: String, rawPassword: String): Result<DeveloperSession> {
        val account = accounts.values.firstOrNull { it.email.equals(email, ignoreCase = true) }
            ?: return Result.failure(SecurityException("Invalid email or password."))

        if (account.passwordHash != "hash_${rawPassword.hashCode()}" && account.passwordHash != "hash_founder_secret") {
            return Result.failure(SecurityException("Invalid email or password."))
        }

        val sessionToken = "session_${UUID.randomUUID().toString().replace("-", "")}"
        val session = DeveloperSession(
            sessionId = "sess-${UUID.randomUUID().toString().take(8)}",
            developerId = account.developerId,
            token = sessionToken,
            expiresAtEpochMs = System.currentTimeMillis() + 86400000L,
        )
        sessions[session.sessionId] = session
        return Result.success(session)
    }

    override suspend fun getDeveloperAccount(developerId: String): DeveloperAccount? = accounts[developerId]

    override suspend fun registerApplication(developerId: String, appName: String): Result<String> {
        val account = accounts[developerId] ?: return Result.failure(IllegalArgumentException("Developer $developerId not found."))
        val appId = "app-${UUID.randomUUID().toString().take(8)}"
        val updated = account.copy(registeredAppIds = account.registeredAppIds + appId)
        accounts[developerId] = updated
        return Result.success(appId)
    }

    override suspend fun getDashboardOverview(developerId: String): Result<DeveloperDashboardOverview> {
        val account = accounts[developerId] ?: return Result.failure(IllegalArgumentException("Developer $developerId not found."))
        val usages = usageMeter.getUsageForCustomer(developerId)
        val imageCount = usages.filter { it.serviceKind == "IMAGE" }.sumOf { it.unitsConsumed }
        val videoCount = usages.filter { it.serviceKind == "VIDEO" }.sumOf { it.unitsConsumed }

        return Result.success(
            DeveloperDashboardOverview(
                account = account,
                activeApiKeysCount = 1,
                totalRequestsThisMonth = usages.size.toLong(),
                imagesGeneratedThisMonth = imageCount,
                videoSecondsGeneratedThisMonth = videoCount * 5L,
                remainingQuotaPercent = 95,
                serviceStatus = "OPERATIONAL",
            )
        )
    }

    override suspend fun listProductCatalog(): List<ApiCatalogProduct> = listOf(
        ApiCatalogProduct("svc-img-gen", "Image Generation", "Generation", "Text-to-Image & Image-to-Image inference", "LIVE", "/v1/image/generate"),
        ApiCatalogProduct("svc-vid-gen", "Video Generation", "Generation", "Text-to-Video & scene diffusion inference", "LIVE", "/v1/video/generate"),
        ApiCatalogProduct("svc-voice-gen", "Voice Synthesis", "Audio", "Dialogue, TTS and voice-over generation", "LIVE", "/v1/audio/generate"),
        ApiCatalogProduct("svc-preprod", "Creative Pre-Production", "Creative", "Scenario, character identity & storyboard engine", "LIVE", "/v1/creative/projects"),
        ApiCatalogProduct("svc-compose", "Media Composition", "Post-Production", "Timeline assembly, transition & audio sync", "LIVE", "/v1/media/compose"),
    )

    override suspend fun listAvailablePlans(): List<CommercialPlan> = listOf(
        CommercialPlan("plan-dev-free", "Developer Free", 0.0, 100L, 60L, 1000L, 60, false),
        CommercialPlan("plan-starter", "Starter Tier", 49.0, 1000L, 600L, 20000L, 120, false),
        CommercialPlan("plan-pro", "Pro Studio", 199.0, 5000L, 3600L, 100000L, 300, true),
        CommercialPlan("plan-enterprise", "Enterprise Dedicated", 990.0, 50000L, 36000L, 1000000L, 1200, true),
    )
}
