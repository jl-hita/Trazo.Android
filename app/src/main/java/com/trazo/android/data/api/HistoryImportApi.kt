package com.trazo.android.data.api

import com.trazo.android.data.model.ImportPreview
import com.trazo.android.data.model.ImportRequest
import com.trazo.android.data.model.ImportResult
import com.trazo.android.data.model.ImportedSummary
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST

interface HistoryImportApi {
    @GET("api/v1/history-import") suspend fun summary(): Response<ImportedSummary>
    @POST("api/v1/history-import/preview") suspend fun preview(@Body request: ImportRequest): Response<ImportPreview>
    @POST("api/v1/history-import") suspend fun import(@Body request: ImportRequest): Response<ImportResult>
    @DELETE("api/v1/history-import") suspend fun delete(): Response<Unit>
}
