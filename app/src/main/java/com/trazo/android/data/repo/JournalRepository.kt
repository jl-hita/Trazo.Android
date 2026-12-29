package com.trazo.android.data.repo

import com.trazo.android.data.api.JournalApi
import com.trazo.android.data.model.Achievements
import com.trazo.android.data.model.JournalDetail
import com.trazo.android.data.model.JournalPage
import com.trazo.android.data.model.PeriodStats
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.apiCall
import java.time.YearMonth

/** Reads of the user's own history. Nothing is kept on the phone: what is shown is what the server has now. */
class JournalRepository(private val api: JournalApi) {
    suspend fun page(cursor: String? = null): ApiResult<JournalPage> = apiCall { api.journal(PAGE, cursor, null, null) }

    suspend fun month(month: YearMonth): ApiResult<JournalPage> =
        apiCall { api.journal(MONTH, null, month.atDay(1).toString(), month.atEndOfMonth().toString()) }

    suspend fun workout(id: String): ApiResult<JournalDetail> = apiCall { api.workout(id) }
    suspend fun statistics(period: String, anchor: String? = null): ApiResult<PeriodStats> = apiCall { api.statistics(period, anchor) }
    suspend fun achievements(): ApiResult<Achievements> = apiCall { api.achievements() }

    private companion object {
        const val PAGE = 20
        /** The server's limit: more workouts than a month can reasonably hold. */
        const val MONTH = 62
    }
}
