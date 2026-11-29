package com.trazo.android.data.repo

import com.trazo.android.data.api.ExercisesApi
import com.trazo.android.data.api.SubscriptionApi
import com.trazo.android.data.model.*
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.apiCall

data class ExerciseFilters(
    val query: String = "",
    val movementPattern: String? = null,
    val experience: String? = null,
    val equipment: String? = null,
    val muscle: String? = null
) {
    val active: Boolean get() = movementPattern != null || experience != null || equipment != null || muscle != null
}

class ExerciseRepository(
    private val api: ExercisesApi, private val baseUrl: String = "",
    private val offline: com.trazo.android.data.local.ExerciseCache? = null,
    private val io: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO
) {
    private suspend fun <T> disk(block: () -> T): T = kotlinx.coroutines.withContext(io) { block() }

    suspend fun images(id: String): ApiResult<ExerciseImageSlots> {
        val result = apiCall { api.images(id) }
        if (result !is ApiResult.Failure || !result.error.retryable) return result
        return disk { offline?.get(id)?.images }?.let { ApiResult.Success(it) } ?: result
    }

    /** Saves what the exercise screen shows, for the ones not saved yet. It stops at the first one the server cannot answer. */
    suspend fun keepForOffline(ids: List<String>) {
        val cache = offline ?: return
        for (id in ids.distinct()) {
            if (disk { cache.get(id) } != null) continue
            val detail = fetchDetail(id)
            if (detail !is ApiResult.Success) { if (detail is ApiResult.Failure && detail.error.retryable) return else continue }
            val slots = (apiCall { api.images(id) } as? ApiResult.Success)?.value
            disk { cache.save(id, detail.value, slots) }
        }
    }

    /** Public image bytes of one slot (0-3); loaded and cached by the image library. */
    fun imageUrl(id: String, slot: Int): String = "${baseUrl}api/v1/exercises/$id/images/$slot"

    suspend fun search(filters: ExerciseFilters, page: Int, pageSize: Int = 30): ApiResult<ExercisePage> = apiCall {
        api.search(
            q = filters.query.trim().ifEmpty { null },
            movementPattern = filters.movementPattern,
            experience = filters.experience,
            equipment = filters.equipment,
            muscle = filters.muscle,
            page = page,
            pageSize = pageSize
        )
    }

    suspend fun detail(id: String): ApiResult<ExerciseDetail> {
        val result = fetchDetail(id)
        if (result !is ApiResult.Failure || !result.error.retryable) return result
        return disk { offline?.get(id)?.detail }?.let { ApiResult.Success(it) } ?: result
    }

    private suspend fun fetchDetail(id: String): ApiResult<ExerciseDetail> {
        val base = apiCall { api.detail(id) }
        if (base !is ApiResult.Success) return base
        // Keep the catalogue usable against an older backend, but use server-resolved text whenever available.
        return when (val localized = apiCall { api.localizedDetail(id) }) {
            is ApiResult.Success -> ApiResult.Success(base.value.copy(
                localizedName = localized.value.name,
                localizedNameLanguage = localized.value.nameLanguage,
                localizedDescription = localized.value.description,
                localizedInstructions = localized.value.instructions,
                localizedTips = localized.value.tips
            ))
            is ApiResult.Failure -> base
        }
    }
}

/** Counts how often, and from where, the Premium offer is opened. Best effort: a failure is never shown or retried. */
class AnalyticsRepository(private val api: com.trazo.android.data.api.AnalyticsApi) {
    suspend fun paywallViewed(source: String) {
        apiCall { api.paywallView(PaywallViewRequest(source)) }
    }
}

class SubscriptionRepository(private val api: SubscriptionApi) {
    suspend fun status(): ApiResult<SubscriptionStatus> = apiCall { api.status() }

    suspend fun verify(productId: String, purchaseToken: String): ApiResult<SubscriptionStatus> =
        apiCall { api.verify(VerifySubscriptionRequest(productId, purchaseToken)) }
}
