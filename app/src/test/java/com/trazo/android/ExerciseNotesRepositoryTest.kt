package com.trazo.android

import com.trazo.android.data.api.ExerciseNotesApi
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.model.ExerciseNoteDto
import com.trazo.android.data.model.SaveNoteRequest
import com.trazo.android.data.repo.ExerciseNotesRepository
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response
import java.io.IOException

class ExerciseNotesRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private class FakeApi : ExerciseNotesApi {
        val stored = mutableMapOf<String, String>()
        var offline = false
        var missing = false

        override suspend fun list(): Response<List<ExerciseNoteDto>> {
            if (offline) throw IOException()
            if (missing) return Response.error(404, "".toResponseBody())
            return Response.success(stored.map { ExerciseNoteDto(it.key, it.value) })
        }

        override suspend fun save(exerciseId: String, request: SaveNoteRequest): Response<Unit> {
            if (offline) throw IOException()
            if (request.text.isEmpty()) stored.remove(exerciseId) else stored[exerciseId] = request.text
            return Response.success(Unit)
        }
    }

    @Test
    fun aNoteWrittenOfflineIsSentLater() = runBlocking {
        val api = FakeApi().apply { offline = true }
        val dir = folder.newFolder()
        ExerciseNotesRepository(api, JsonFileStore(dir)).save("bench-press", "  Bench at 3 ")

        api.offline = false
        api.stored["squat"] = "Belt"
        val later = ExerciseNotesRepository(api, JsonFileStore(dir))
        assertEquals("Bench at 3", later.notes.value?.get("bench-press"))
        later.refresh()

        assertEquals("Bench at 3", api.stored["bench-press"])
        assertEquals(mapOf("bench-press" to "Bench at 3", "squat" to "Belt"), later.notes.value)
    }

    @Test
    fun anEmptyTextRemovesTheNote_andSigningOutForgetsEverything() = runBlocking {
        val api = FakeApi().apply { stored["squat"] = "Belt" }
        val notes = ExerciseNotesRepository(api, JsonFileStore(folder.newFolder()))
        notes.refresh()

        notes.save("squat", "")
        assertEquals(emptyMap<String, String>(), api.stored)
        notes.clear()
        assertNull(notes.notes.value)
    }

    @Test
    fun aServerWithoutNotesShowsNothing() = runBlocking {
        val notes = ExerciseNotesRepository(FakeApi().apply { missing = true }, JsonFileStore(folder.newFolder()))
        notes.refresh()
        assertNull(notes.notes.value)
    }
}
