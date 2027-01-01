package com.trazo.android.data.repo

import com.trazo.android.data.api.ExerciseNotesApi
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.model.SaveNoteRequest
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.net.apiCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [notes] as the person sees them; [pending] still have to reach the server (an empty text is a removal). */
data class SavedNotes(val notes: Map<String, String> = emptyMap(), val pending: Map<String, String> = emptyMap())

/**
 * The person's note for each exercise. A note written without a connection is kept on the phone and sent the next time the notes are
 * read or written. [notes] is null while nothing is known: a server that does not offer them yet shows nothing at all.
 */
class ExerciseNotesRepository(private val api: ExerciseNotesApi, private val store: JsonFileStore) {
    private val mutex = Mutex()
    /** Grows when the account's data is erased: an answer that was on its way must not bring it back. */
    @Volatile private var generation = 0
    private var fresh = false
    private val _notes = MutableStateFlow(read()?.notes)
    val notes: StateFlow<Map<String, String>?> = _notes.asStateFlow()

    /** Reads the notes once per process, after sending what is pending. */
    suspend fun refresh() = mutex.withLock {
        val started = generation
        if (fresh) return@withLock
        send(started)
        val answer = apiCall { api.list() }
        if (answer is ApiResult.Success && started == generation) {
            val pending = read()?.pending.orEmpty()
            keep(SavedNotes(apply(answer.value.associate { it.exerciseId to it.text }, pending), pending))
            fresh = true
        }
    }

    suspend fun save(exerciseId: String, text: String) = mutex.withLock {
        val started = generation
        val change = mapOf(exerciseId to text.trim().take(MAX_LENGTH))
        val saved = read() ?: SavedNotes()
        keep(SavedNotes(apply(saved.notes, change), saved.pending + change))
        send(started)
    }

    fun clear() {
        generation++
        fresh = false
        store.clear()
        _notes.value = null
    }

    private suspend fun send(started: Int) {
        for ((exerciseId, text) in read()?.pending.orEmpty()) {
            val answer = apiCall { api.save(exerciseId, SaveNoteRequest(text)) }
            if (started != generation) return
            // Refused for what it says or for an exercise that is gone: trying again would not help.
            val refused = answer is ApiResult.Failure && answer.error.kind == ErrorKind.Validation
            if (answer is ApiResult.Failure && !refused) return
            val saved = read() ?: return
            keep(saved.copy(pending = saved.pending - exerciseId))
        }
    }

    private fun apply(notes: Map<String, String>, changes: Map<String, String>) =
        (notes + changes).filterValues { it.isNotEmpty() }

    private fun read(): SavedNotes? = store.read<SavedNotes>(FILE, SavedNotes::class.java)
        // Gson leaves a missing field null whatever its type says.
        ?.takeIf { (it.notes as Any?) != null && (it.pending as Any?) != null }

    private fun keep(saved: SavedNotes) {
        store.write(FILE, saved)
        _notes.value = saved.notes
    }

    companion object {
        const val MAX_LENGTH = 200
        private const val FILE = "notes.json"
    }
}
