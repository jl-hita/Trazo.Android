package com.trazo.android.data.model

/** What the server found in an export of another app (api/v1/history-import). */
data class ImportExercise(val name: String, val sets: Int, val exerciseId: String?)

data class ImportPreview(
    val source: String, val workouts: Int, val sets: Int, val skippedSets: Int, val alreadyImported: Int,
    val from: String?, val to: String?, val exercises: List<ImportExercise>
)

data class ImportChoice(val name: String, val exerciseId: String?)

/** [content] is the CSV file, gzip-compressed and in base64. */
data class ImportRequest(val content: String, val pounds: Boolean, val exercises: List<ImportChoice> = emptyList())

data class ImportResult(val workouts: Int, val sets: Int, val alreadyImported: Int)

data class ImportedSummary(val workouts: Int, val sets: Int, val from: String?, val to: String?)
