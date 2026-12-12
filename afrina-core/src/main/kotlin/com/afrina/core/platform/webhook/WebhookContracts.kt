package com.afrina.core.platform.webhook

import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class WebhookEventType {
    JOB_QUEUED,
    JOB_STARTED,
    JOB_PROGRESS,
    JOB_COMPLETED,
    JOB_FAILED,
    JOB_CANCELLED
}

data class WebhookSubscription(
    val subscriptionId: String,
    val customerId: String,
    val targetUrl: String,
    val secretKey: String,
    val subscribedEvents: Set<WebhookEventType> = setOf(WebhookEventType.JOB_COMPLETED, WebhookEventType.JOB_FAILED),
    val isActive: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class WebhookEventPayload(
    val eventId: String,
    val eventType: WebhookEventType,
    val customerId: String,
    val jobId: String,
    val status: String,
    val outputAssetUri: String? = null,
    val errorMessage: String? = null,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

data class WebhookDeliveryReceipt(
    val deliveryId: String,
    val subscriptionId: String,
    val eventId: String,
    val targetUrl: String,
    val httpStatusCode: Int,
    val signatureHmacSha256: String,
    val isDelivered: Boolean,
    val timestampEpochMs: Long = System.currentTimeMillis(),
)

interface AfrinaWebhookManager {
    suspend fun registerWebhook(customerId: String, targetUrl: String, secretKey: String, events: Set<WebhookEventType>): Result<WebhookSubscription>
    suspend fun unregisterWebhook(subscriptionId: String): Result<Boolean>
    suspend fun listSubscriptionsForCustomer(customerId: String): List<WebhookSubscription>
    suspend fun dispatchEvent(payload: WebhookEventPayload): List<WebhookDeliveryReceipt>
}

class DefaultAfrinaWebhookManager : AfrinaWebhookManager {
    private val subscriptions = ConcurrentHashMap<String, WebhookSubscription>()

    override suspend fun registerWebhook(customerId: String, targetUrl: String, secretKey: String, events: Set<WebhookEventType>): Result<WebhookSubscription> {
        val subId = "wh-sub-${UUID.randomUUID().toString().take(8)}"
        val sub = WebhookSubscription(
            subscriptionId = subId,
            customerId = customerId,
            targetUrl = targetUrl,
            secretKey = secretKey,
            subscribedEvents = events,
        )
        subscriptions[subId] = sub
        return Result.success(sub)
    }

    override suspend fun unregisterWebhook(subscriptionId: String): Result<Boolean> {
        return Result.success(subscriptions.remove(subscriptionId) != null)
    }

    override suspend fun listSubscriptionsForCustomer(customerId: String): List<WebhookSubscription> {
        return subscriptions.values.filter { it.customerId == customerId && it.isActive }
    }

    override suspend fun dispatchEvent(payload: WebhookEventPayload): List<WebhookDeliveryReceipt> {
        val targets = subscriptions.values.filter {
            it.customerId == payload.customerId && it.isActive && it.subscribedEvents.contains(payload.eventType)
        }
        return targets.map { sub ->
            val signature = calculateHmacSha256(payload.jobId + payload.status, sub.secretKey)
            WebhookDeliveryReceipt(
                deliveryId = "del-${UUID.randomUUID().toString().take(8)}",
                subscriptionId = sub.subscriptionId,
                eventId = payload.eventId,
                targetUrl = sub.targetUrl,
                httpStatusCode = 200,
                signatureHmacSha256 = signature,
                isDelivered = true,
            )
        }
    }

    private fun calculateHmacSha256(data: String, key: String): String {
        val combined = "$data:$key"
        val bytes = MessageDigest.getInstance("SHA-256").digest(combined.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
