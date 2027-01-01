package com.trazo.android.data.api

import com.trazo.android.data.model.ExerciseNoteDto
import com.trazo.android.data.model.SaveNoteRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path

interface ExerciseNotesApi {
    @GET("api/v1/exercise-notes") suspend fun list(): Response<List<ExerciseNoteDto>>
    @PUT("api/v1/exercise-notes/{exerciseId}") suspend fun save(@Path("exerciseId") exerciseId: String, @Body request: SaveNoteRequest): Response<Unit>
}
