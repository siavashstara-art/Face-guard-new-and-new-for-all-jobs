package com.afrina.core.platform.inference

import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

data class QueuedInferenceJob(
    val jobId: String,
    val customerId: String,
    val modelId: String,
    val prompt: String,
    val priorityWeight: Int = 1,
    val submittedAtEpochMs: Long = System.currentTimeMillis(),
)

data class CachedMediaAsset(
    val cacheKey: String,
    val outputUri: String,
    val modelId: String,
    val cachedAtEpochMs: Long = System.currentTimeMillis(),
    val hitCount: Long = 1L,
)

interface AfrinaFairQueueAndCacheEngine {
    fun computeCacheKey(modelId: String, prompt: String, paramsHash: String): String
    fun getCachedAsset(cacheKey: String): CachedMediaAsset?
    fun putCachedAsset(cacheKey: String, modelId: String, outputUri: String): CachedMediaAsset
    fun enqueueJob(job: QueuedInferenceJob)
    fun pollNextJobFairly(): QueuedInferenceJob?
    fun getQueueDepthForCustomer(customerId: String): Int
}

class DefaultAfrinaFairQueueAndCacheEngine : AfrinaFairQueueAndCacheEngine {
    private val cache = ConcurrentHashMap<String, CachedMediaAsset>()
    private val customerQueues = ConcurrentHashMap<String, ConcurrentLinkedQueue<QueuedInferenceJob>>()
    private val customerOrder = mutableListOf<String>()
    private var roundRobinIndex = 0

    override fun computeCacheKey(modelId: String, prompt: String, paramsHash: String): String {
        val raw = "$modelId:$prompt:$paramsHash"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    override fun getCachedAsset(cacheKey: String): CachedMediaAsset? {
        val entry = cache[cacheKey] ?: return null
        val updated = entry.copy(hitCount = entry.hitCount + 1)
        cache[cacheKey] = updated
        return updated
    }

    override fun putCachedAsset(cacheKey: String, modelId: String, outputUri: String): CachedMediaAsset {
        val entry = CachedMediaAsset(cacheKey = cacheKey, outputUri = outputUri, modelId = modelId)
        cache[cacheKey] = entry
        return entry
    }

    override fun enqueueJob(job: QueuedInferenceJob) {
        synchronized(customerOrder) {
            if (!customerOrder.contains(job.customerId)) {
                customerOrder.add(job.customerId)
            }
        }
        val q = customerQueues.getOrPut(job.customerId) { ConcurrentLinkedQueue() }
        q.add(job)
    }

    override fun pollNextJobFairly(): QueuedInferenceJob? {
        synchronized(customerOrder) {
            if (customerOrder.isEmpty()) return null
            val startingIndex = roundRobinIndex
            do {
                val customerId = customerOrder[roundRobinIndex % customerOrder.size]
                roundRobinIndex++
                val q = customerQueues[customerId]
                val job = q?.poll()
                if (job != null) {
                    return job
                }
            } while (roundRobinIndex % customerOrder.size != startingIndex)
            return null
        }
    }

    override fun getQueueDepthForCustomer(customerId: String): Int {
        return customerQueues[customerId]?.size ?: 0
    }
}
