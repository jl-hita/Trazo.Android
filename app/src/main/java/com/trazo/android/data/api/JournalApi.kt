package com.trazo.android.data.api

import com.trazo.android.data.model.Achievements
import com.trazo.android.data.model.JournalDetail
import com.trazo.android.data.model.JournalPage
import com.trazo.android.data.model.PeriodStats
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface JournalApi {
    @GET("api/v1/plans/journal")
    suspend fun journal(
        @Query("take") take: Int, @Query("cursor") cursor: String?, @Query("from") from: String?, @Query("to") to: String?
    ): Response<JournalPage>

    @GET("api/v1/plans/journal/{id}") suspend fun workout(@Path("id") id: String): Response<JournalDetail>
    @GET("api/v1/plans/statistics") suspend fun statistics(@Query("period") period: String, @Query("anchor") anchor: String?): Response<PeriodStats>
    @GET("api/v1/plans/achievements") suspend fun achievements(): Response<Achievements>
}
