package com.trazo.android.data.api

import com.trazo.android.data.model.ActivityRequest
import com.trazo.android.data.model.BodyData
import com.trazo.android.data.model.CardioActivity
import com.trazo.android.data.model.EnergySummary
import com.trazo.android.data.model.SessionEnergy
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface EnergyApi {
    @GET("api/v1/energy/body") suspend fun body(): Response<BodyData>
    @PUT("api/v1/energy/body") suspend fun saveBody(@Body data: BodyData): Response<BodyData>
    @DELETE("api/v1/energy/body") suspend fun deleteBody(): Response<Unit>
    @GET("api/v1/energy/activities") suspend fun activities(@Query("from") from: String?, @Query("to") to: String? = null, @Query("timeZoneId") timeZoneId: String? = null): Response<List<CardioActivity>>
    @POST("api/v1/energy/activities") suspend fun addActivity(@Body activity: ActivityRequest): Response<CardioActivity>
    @PUT("api/v1/energy/activities/{id}") suspend fun updateActivity(@Path("id") id: String, @Body activity: ActivityRequest): Response<CardioActivity>
    @DELETE("api/v1/energy/activities/{id}") suspend fun deleteActivity(@Path("id") id: String): Response<Unit>
    @GET("api/v1/energy/sessions/{id}") suspend fun session(@Path("id") sessionId: String): Response<SessionEnergy>
    @GET("api/v1/energy/summary") suspend fun summary(@Query("timeZoneId") timeZoneId: String? = null): Response<EnergySummary>
}
