package com.trazo.android.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.api.HistoryImportApi
import com.trazo.android.data.model.ExerciseListItem
import com.trazo.android.data.model.ImportChoice
import com.trazo.android.data.model.ImportPreview
import com.trazo.android.data.model.ImportRequest
import com.trazo.android.data.model.ImportResult
import com.trazo.android.data.model.ImportedSummary
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.net.apiCall
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.common.Labels
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

enum class ImportProblem { Unreadable, TooBig }

data class HistoryImportState(
    val existing: ImportedSummary? = null,
    /** A file is being read or the history saved or removed. */
    val busy: Boolean = false,
    val preview: ImportPreview? = null,
    val pounds: Boolean = false,
    /** What each name of the file will be saved as; null keeps the name. */
    val choices: Map<String, String?> = emptyMap(),
    /** The catalog names of the chosen exercises. */
    val names: Map<String, String> = emptyMap(),
    val done: ImportResult? = null,
    val problem: ImportProblem? = null,
    val error: ApiError? = null,
    /** The name of the file whose exercise is being chosen. */
    val picking: String? = null,
    val query: String = "",
    val results: List<ExerciseListItem> = emptyList()
)

/** Brings the history of another app. The file is read once and kept only in memory until it is imported. */
class HistoryImportViewModel(
    private val api: HistoryImportApi, private val exercises: ExerciseRepository, private val io: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val _state = MutableStateFlow(HistoryImportState())
    val state: StateFlow<HistoryImportState> = _state.asStateFlow()
    private var content: String? = null
    private var searchJob: Job? = null

    fun load() {
        viewModelScope.launchGuarded(R.string.feature_account) {
            (apiCall { api.summary() } as? ApiResult.Success)?.let { result -> _state.update { it.copy(existing = result.value) } }
        }
    }

    /** [open] opens the chosen file; null when the person cancelled. */
    fun read(open: (() -> InputStream?)?) {
        if (open == null || _state.value.busy) return
        content = null
        _state.update { it.copy(busy = true, preview = null, done = null, problem = null, error = null) }
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { fail(ImportProblem.Unreadable) }) {
            val packed = withContext(io) { pack(open) }
            if (packed.first == null) return@launchGuarded fail(packed.second)
            val pounds = _state.value.pounds
            when (val result = apiCall { api.preview(ImportRequest(packed.first!!, pounds)) }) {
                is ApiResult.Success -> {
                    content = packed.first
                    val preview = result.value
                    val choices = preview.exercises.associate { it.name to it.exerciseId }
                    val names = choices.values.filterNotNull().distinct().mapNotNull { id -> exercises.cataloged(id)?.let { id to (it.localizedName ?: Labels.localName(it.nameEs, it.nameEn)) } }.toMap()
                    _state.update { it.copy(busy = false, preview = preview, choices = choices, names = names) }
                }
                is ApiResult.Failure ->
                    if (result.error.kind == ErrorKind.Validation) fail(ImportProblem.Unreadable)
                    else _state.update { it.copy(busy = false, error = result.error) }
            }
        }
    }

    private fun fail(problem: ImportProblem?) = _state.update { it.copy(busy = false, problem = problem ?: ImportProblem.Unreadable) }

    /** The request content, or why there is none. */
    private fun pack(open: () -> InputStream?): Pair<String?, ImportProblem?> = try {
        val packed = ByteArrayOutputStream()
        var total = 0L
        val read = open()?.use { input ->
            GZIPOutputStream(packed).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_FILE_BYTES) break
                    zip.write(buffer, 0, n)
                }
            }
            true
        }
        val encoded = if (read == true) Base64.getEncoder().encodeToString(packed.toByteArray()) else null
        when {
            total > MAX_FILE_BYTES || (encoded?.length ?: 0) > MAX_REQUEST_CHARS -> null to ImportProblem.TooBig
            encoded == null -> null to ImportProblem.Unreadable
            else -> encoded to null
        }
    } catch (e: IOException) {
        null to ImportProblem.Unreadable
    } catch (e: SecurityException) {
        null to ImportProblem.Unreadable
    }

    fun setPounds(pounds: Boolean) = _state.update { it.copy(pounds = pounds) }

    fun import() {
        val file = content ?: return
        val current = _state.value
        if (current.busy || current.preview == null) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { _state.update { it.copy(busy = false, error = ApiError(ErrorKind.Unknown)) } }) {
            val choices = current.choices.map { ImportChoice(it.key, it.value) }
            when (val result = apiCall { api.import(ImportRequest(file, current.pounds, choices)) }) {
                is ApiResult.Success -> {
                    content = null
                    _state.update { it.copy(busy = false, preview = null, done = result.value) }
                    load()
                }
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = result.error) }
            }
        }
    }

    fun delete() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, done = null) }
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { _state.update { it.copy(busy = false, error = ApiError(ErrorKind.Unknown)) } }) {
            when (val result = apiCall { api.delete() }) {
                is ApiResult.Success -> {
                    _state.update { it.copy(busy = false, existing = null) }
                    load()
                }
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = result.error) }
            }
        }
    }

    fun pick(name: String) {
        _state.update { it.copy(picking = name, query = "", results = emptyList()) }
        search("")
    }

    fun closePicker() = _state.update { it.copy(picking = null) }

    fun search(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launchGuarded(R.string.feature_account) {
            (exercises.pickerSearch(query) as? ApiResult.Success)?.let { result -> _state.update { it.copy(results = result.value) } }
        }
    }

    /** Saves the choice of the name being picked; null keeps the name of the file. */
    fun choose(exercise: ExerciseListItem?) = _state.update { s ->
        val name = s.picking ?: return@update s
        s.copy(
            picking = null,
            choices = s.choices + (name to exercise?.id),
            names = if (exercise == null) s.names else s.names + (exercise.id to (exercise.localizedName ?: Labels.localName(exercise.nameEs, exercise.nameEn)))
        )
    }

    private companion object {
        const val MAX_FILE_BYTES = 12L * 1024 * 1024
        /** The server takes 2 MB per request. */
        const val MAX_REQUEST_CHARS = 1_900_000
    }
}
