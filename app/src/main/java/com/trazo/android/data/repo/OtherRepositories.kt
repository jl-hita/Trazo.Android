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
    private val io: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    private val catalog: com.trazo.android.data.local.CatalogStore? = null
) {
    private suspend fun <T> disk(block: () -> T): T = kotlinx.coroutines.withContext(io) { block() }

    /**
     * Brings the copy of the catalog up to date. Called when the app starts: unchanged, the server answers 304 with no body.
     * Best effort: without a connection the copy there is stays.
     */
    suspend fun syncCatalog() {
        val store = catalog ?: return
        val etag = disk { store.read() }?.etag
        val response = try {
            api.catalog(etag)
        } catch (_: java.io.IOException) {
            return
        }
        val items = response.body()
        if (response.isSuccessful && !items.isNullOrEmpty()) {
            disk { store.save(SavedCatalog(response.headers()["ETag"], items)) }
        }
    }

    /** The search of the manual plan editor: on the phone's copy when there is one, so it also works without a connection. */
    suspend fun pickerSearch(query: String, limit: Int = 20): ApiResult<List<ExerciseListItem>> {
        val saved = catalog?.let { disk { it.read() } }
            ?: return when (val r = search(ExerciseFilters(query = query), page = 1, pageSize = limit)) {
                is ApiResult.Success -> ApiResult.Success(r.value.items)
                is ApiResult.Failure -> r
            }
        val wanted = plain(query.trim())
        return ApiResult.Success(
            saved.items.asSequence()
                .filter { e -> wanted.isEmpty() || listOfNotNull(e.nameEs, e.nameEn, e.localizedName).any { wanted in plain(it) } }
                .sortedWith(compareByDescending<CatalogExercise> { it.selectionPriority }.thenBy { it.nameEs })
                .take(limit)
                .map {
                    ExerciseListItem(
                        it.id, it.nameEs, it.nameEn, "", it.difficulty, it.equipment, it.requiredEquipment.orEmpty(), it.movementPattern,
                        it.primaryMuscles.orEmpty(), it.secondaryMuscles.orEmpty(), it.minimumExperience, it.isUnilateral, it.isBodyweight,
                        it.selectionPriority, it.localizedName
                    )
                }
                .toList()
        )
    }

    /** An exercise of the phone's copy of the catalog, or null while there is no copy of it. */
    suspend fun cataloged(id: String): CatalogExercise? = catalog?.let { disk { it.read() } }?.items?.firstOrNull { it.id == id }

    /** The set techniques a manual plan may use on an exercise. */
    suspend fun allowedTechniques(id: String): ApiResult<List<String>> {
        val saved = catalog?.let { disk { it.read() } }?.items?.firstOrNull { it.id == id }
        if (saved != null) return ApiResult.Success(saved.allowedTechniques.orEmpty())
        return when (val r = detail(id)) {
            is ApiResult.Success -> ApiResult.Success(r.value.allowedTechniques.orEmpty())
            is ApiResult.Failure -> r
        }
    }

    /** Lower case without accents, so "biceps" finds "Bíceps". */
    private fun plain(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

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
