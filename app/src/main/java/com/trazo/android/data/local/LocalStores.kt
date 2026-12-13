package com.trazo.android.data.local

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.trazo.android.data.model.ExerciseDetail
import com.trazo.android.data.model.ExerciseImageSlots
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LogSessionRequest
import com.trazo.android.data.model.withoutHealthData
import com.trazo.android.data.model.NextSessionView
import com.trazo.android.data.model.PlanView
import com.trazo.android.data.model.SessionView
import com.trazo.android.data.model.WeekView
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.diagnostics.Diagnostics
import java.io.File
import java.time.LocalDate

/**
 * Tiny JSON-on-disk store. Writes go through a temp file so a crash never leaves a half-written file.
 *
 * With a [cipher] every file is stored encrypted, behind a short marker so the format can be told apart. A plain JSON
 * file written by an earlier version is still read and is encrypted the next time it is written. A file that cannot be
 * decrypted (key lost, data damaged) is deleted and read as missing, so it can never block the app. With [keepUnreadable]
 * (data that exists nowhere else) it is never deleted: it is read as missing, and a later write moves it aside first.
 */
class JsonFileStore(
    private val dir: File, private val gson: Gson = Gson(), private val cipher: LocalCipher? = null,
    private val keepUnreadable: Boolean = false
) {
    @Synchronized
    fun <T> read(name: String, type: java.lang.reflect.Type): T? {
        val file = File(dir, name)
        if (!file.exists()) return null
        val decoded = runCatching { decode(file.readBytes()) }
        val json = decoded.getOrNull()
        if (json == null) {
            if (!keepUnreadable) file.delete() else decoded.exceptionOrNull()?.let { Diagnostics.report(it) }
            return null
        }
        return runCatching { gson.fromJson<T>(json, type) }.getOrNull()
    }

    /** The earlier versions of [name] that were moved aside because they could not be read. */
    @Synchronized
    fun setAside(name: String): List<String> =
        dir.list()?.filter { it.startsWith("$name$ASIDE") }?.sorted().orEmpty()

    private fun isReadable(file: File): Boolean =
        runCatching { JsonParser.parseString(decode(file.readBytes())!!) }.isSuccess

    @Synchronized
    fun write(name: String, value: Any) {
        dir.mkdirs()
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(encode(gson.toJson(value)))
        val current = File(dir, name)
        if (keepUnreadable && current.exists() && !isReadable(current)) {
            check(current.renameTo(File(dir, "$name$ASIDE${System.nanoTime()}"))) { "Cannot keep the unreadable $name" }
        }
        if (!tmp.renameTo(File(dir, name))) { File(dir, name).delete(); tmp.renameTo(File(dir, name)) }
    }

    private fun encode(json: String): ByteArray {
        val bytes = json.toByteArray(Charsets.UTF_8)
        return if (cipher == null) bytes else MAGIC + cipher.encrypt(bytes)
    }

    private fun decode(bytes: ByteArray): String? {
        val encrypted = bytes.size > MAGIC.size && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)
        return when {
            !encrypted -> bytes.toString(Charsets.UTF_8)
            cipher == null -> null
            else -> cipher.decrypt(bytes.copyOfRange(MAGIC.size, bytes.size)).toString(Charsets.UTF_8)
        }
    }

    private companion object {
        const val ASIDE = ".unreadable-"

        /** Not valid at the start of a JSON document, so it never clashes with a legacy plain file. */
        val MAGIC = byteArrayOf(0x54, 0x5A, 0x45, 0x01)
    }

    @Synchronized
    fun delete(name: String) { File(dir, name).delete() }
    fun names(): List<String> = dir.listFiles()?.map { it.name }.orEmpty()

    @Synchronized
    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

/** The public exercise catalog: not tied to an account and not secret, so signing out keeps it. */
class CatalogStore(private val store: JsonFileStore) {
    private var loaded: com.trazo.android.data.model.SavedCatalog? = null

    @Synchronized
    fun read(): com.trazo.android.data.model.SavedCatalog? {
        loaded?.let { return it }
        val saved = store.read<com.trazo.android.data.model.SavedCatalog>(FILE, com.trazo.android.data.model.SavedCatalog::class.java)
        // Gson leaves a missing field null whatever its type says.
        return saved?.takeIf { (it.items as Any?) != null && it.items.isNotEmpty() }.also { loaded = it }
    }

    @Synchronized
    fun save(catalog: com.trazo.android.data.model.SavedCatalog) {
        store.write(FILE, catalog)
        loaded = catalog
    }

    private companion object { const val FILE = "catalog.json" }
}

/** The one manual plan waiting for a connection. It exists nowhere else, so an unreadable file is never deleted. */
class PendingPlanStore(private val store: JsonFileStore) {
    fun read(): com.trazo.android.data.model.PendingManualPlan? =
        store.read<com.trazo.android.data.model.PendingManualPlan>(FILE, com.trazo.android.data.model.PendingManualPlan::class.java)
            ?.takeIf { (it.request as Any?) != null }

    fun save(plan: com.trazo.android.data.model.PendingManualPlan) = store.write(FILE, plan)
    fun delete() = store.delete(FILE)
    fun clear() = store.clear()

    private companion object { const val FILE = "plan.json" }
}

class CachedWeek(val savedAtMillis: Long, val week: WeekView)
class CachedPlan(val savedAtMillis: Long, val plan: PlanView)
class CachedNext(val savedAtMillis: Long, val next: NextSessionView)

/**
 * Copy of the current week, the next session and the plan summary, only used when the server cannot answer: a gym without
 * signal must not stop a workout. The backend serves the current week alone on purpose; this cache never holds more than
 * that and expires when the week ends and, at the latest, after [ttlMillis].
 */
class PlanCache(
    private val store: JsonFileStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS
) {
    fun saveWeek(week: WeekView) = store.write(WEEK, CachedWeek(now(), week))
    fun savePlan(plan: PlanView) = store.write(PLAN, CachedPlan(now(), plan))
    fun saveNext(next: NextSessionView) = store.write(NEXT, CachedNext(now(), next))

    fun next(): NextSessionView? {
        val cached = store.read<CachedNext>(NEXT, CachedNext::class.java) ?: return null
        val fresh = now() - cached.savedAtMillis in 0..ttlMillis
        if (!fresh) store.delete(NEXT)
        return cached.next.takeIf { fresh }
    }

    fun week(): WeekView? {
        val cached = store.read<CachedWeek>(WEEK, CachedWeek::class.java) ?: return null
        // A sequence plan has no calendar week: its copy only expires with the time limit.
        val end = cached.week.weekEnd?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val fresh = now() - cached.savedAtMillis in 0..ttlMillis && (end == null || !today().isAfter(end))
        if (!fresh) store.delete(WEEK)
        return cached.week.takeIf { fresh }
    }

    fun plan(): PlanView? {
        val cached = store.read<CachedPlan>(PLAN, CachedPlan::class.java) ?: return null
        val fresh = now() - cached.savedAtMillis in 0..ttlMillis
        if (!fresh) store.delete(PLAN)
        return cached.plan.takeIf { fresh }
    }

    fun clear() = store.clear()

    companion object {
        const val DEFAULT_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000
        private const val WEEK = "week.json"
        private const val PLAN = "plan.json"
        private const val NEXT = "next.json"
    }
}

/** What the phone keeps about an exercise of a workout, in the language it was read in. */
class CachedExercise(val savedAtMillis: Long, val language: String, val detail: ExerciseDetail, val images: ExerciseImageSlots?)

/** The exercises of the workouts to come, only used when the server cannot answer. Same time limit as the cached plan. */
class ExerciseCache(
    private val store: JsonFileStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val language: () -> String = { java.util.Locale.getDefault().toLanguageTag() },
    private val ttlMillis: Long = PlanCache.DEFAULT_TTL_MILLIS
) {
    fun save(id: String, detail: ExerciseDetail, images: ExerciseImageSlots?) =
        store.write(name(id), CachedExercise(now(), language(), detail, images))

    fun get(id: String): CachedExercise? {
        val cached = store.read<CachedExercise>(name(id), CachedExercise::class.java) ?: return null
        val fresh = now() - cached.savedAtMillis in 0..ttlMillis && cached.language == language()
        if (!fresh) store.delete(name(id))
        return cached.takeIf { fresh }
    }

    fun clear() = store.clear()

    private fun name(id: String) = "exercise_${id.filter { it.isLetterOrDigit() || it == '-' }}.json"
}

/**
 * A session log the server has not accepted yet. Without a failure it waits to be sent; with one the server refused it and
 * it stays until the user decides what to do. The failure is kept as plain fields (this class is stored as JSON).
 */
class PendingLog(
    val sessionId: String, val request: LogSessionRequest, val createdAtMillis: Long,
    val failureKind: String? = null, val failureCode: String? = null, val failureMessage: String? = null,
    /** The time zone of the device when the workout ended; null in entries queued by earlier versions (sent with the zone of the moment). */
    val timeZoneId: String? = null
) {
    val isRejected: Boolean get() = failureKind != null

    val failure: ApiError? get() = failureKind?.let { kind ->
        ApiError(ErrorKind.entries.firstOrNull { it.name == kind } ?: ErrorKind.Unknown, failureCode, failureMessage)
    }

    fun rejected(error: ApiError) = PendingLog(sessionId, request, createdAtMillis, error.kind.name, error.code, error.serverMessage, timeZoneId)

    fun waiting() = PendingLog(sessionId, request, createdAtMillis, timeZoneId = timeZoneId)

    /** The same workout without its pain, discomfort and illness marks, for someone who withdrew the consent. */
    fun withoutHealthData() = PendingLog(sessionId, request.withoutHealthData(), createdAtMillis, failureKind, failureCode, failureMessage, timeZoneId)

    /** True for the same finished workout, whatever happened to it since. */
    fun sameAs(other: PendingLog) = sessionId == other.sessionId && createdAtMillis == other.createdAtMillis
}

class PendingLogQueue(private val store: JsonFileStore) {
    private val type = object : TypeToken<List<PendingLog>>() {}.type

    @Synchronized
    fun all(): List<PendingLog> {
        val current = read(FILE)
        // A file that could not be read before (a passing Keystore failure) is merged back as soon as it can be.
        val recovered = store.setAside(FILE).mapNotNull { name -> read(name)?.let { name to it } }
        if (recovered.isEmpty()) return current.orEmpty()
        // One log per session: what is in the current file is newer than what was set aside.
        val merged = (recovered.flatMap { it.second } + current.orEmpty()).associateBy { it.sessionId }.values.toList()
        store.write(FILE, merged)
        recovered.forEach { store.delete(it.first) }
        return merged
    }

    private fun read(name: String): List<PendingLog>? = store.read<List<PendingLog>>(name, type)

    @Synchronized
    fun add(item: PendingLog) {
        // One log per session: the latest replaces an earlier one that was never delivered.
        store.write(FILE, all().filterNot { it.sessionId == item.sessionId } + item)
    }

    /** Removes that workout only: a newer log of the same session stays. */
    @Synchronized
    fun remove(item: PendingLog) {
        val entries = all()
        if (entries.any { it.sameAs(item) }) store.write(FILE, entries.filterNot { it.sameAs(item) })
    }

    /** Stores the new state of a queued workout; nothing happens when it is no longer there. */
    @Synchronized
    fun replace(item: PendingLog) {
        val entries = all()
        if (entries.any { it.sameAs(item) }) store.write(FILE, entries.map { if (it.sameAs(item)) item else it })
    }

    @Synchronized
    fun clear() {
        store.setAside(FILE).forEach { store.delete(it) }
        store.delete(FILE)
    }

    private companion object { const val FILE = "pending_logs.json" }
}

class DraftSet(
    val exerciseId: String, val setNumber: Int, val weight: String, val reps: String, val rir: String, val done: Boolean,
    /** 0 for the main set (and for drafts written before segments existed). */
    val segment: Int = 0
)
class WorkoutDraft(
    val sessionId: String, val sets: List<DraftSet>, val savedAtMillis: Long,
    /** The answers about each muscle; absent in drafts written before they existed. */
    val muscles: Map<String, com.trazo.android.data.model.MuscleFeedbackRequest>? = null,
    /** Discomfort reported by exercise id: "mild" or "strong". */
    val discomfort: Map<String, String>? = null,
    /** The session as it was being trained, so it can be taken up again without the server or the cached week. */
    val session: SessionView? = null,
    /** What was answered when finishing, for a workout taken back to be corrected. */
    val form: DraftForm? = null,
    /** The next weights answered in this workout. */
    val loadAnswers: List<com.trazo.android.data.model.LoadAnswerRequest>? = null
) {
    /** Something was noted. A weight alone does not count: it comes filled in with the target. */
    val started: Boolean
        get() = sets.any { it.done || it.reps.isNotBlank() || it.rir.isNotBlank() } || muscles != null || discomfort != null || form != null || loadAnswers != null
}

/** The answers of the finish dialog; all optional. */
class DraftForm(
    val reason: String? = null, val sessionRpe: Double? = null, val pain: Boolean = false, val notes: String? = null,
    val performedOn: String? = null
) {
    fun withoutHealthData() = DraftForm(reason?.takeIf { it != "Illness" }, sessionRpe, false, notes, performedOn)
}

/** The sets typed so far in a workout, so an interrupted session (app killed, call received) is not lost. */
class WorkoutDraftStore(private val store: JsonFileStore, private val now: () -> Long = System::currentTimeMillis) {
    fun save(
        sessionId: String, sets: List<DraftSet>,
        muscles: Map<String, com.trazo.android.data.model.MuscleFeedbackRequest> = emptyMap(), discomfort: Map<String, String> = emptyMap(),
        session: SessionView? = null, form: DraftForm? = null,
        loadAnswers: List<com.trazo.android.data.model.LoadAnswerRequest> = emptyList()
    ) = store.write(
        name(sessionId),
        WorkoutDraft(sessionId, sets, now(), muscles.ifEmpty { null }, discomfort.ifEmpty { null }, session, form, loadAnswers.ifEmpty { null })
    )

    /** The sessions started in the last [maxAgeMillis] and never finished, the latest first. */
    fun unfinished(maxAgeMillis: Long = PlanCache.DEFAULT_TTL_MILLIS): List<SessionView> =
        store.names().filter { it.startsWith("draft_") && it.endsWith(".json") }
            .mapNotNull { load(it.removePrefix("draft_").removeSuffix(".json")) }
            .filter { it.started && now() - it.savedAtMillis in 0..maxAgeMillis }
            .sortedByDescending { it.savedAtMillis }
            .mapNotNull { it.session }

    /** For someone who withdrew the consent for health data: the unfinished workouts stay, without their discomfort marks. */
    fun forgetHealthData() = store.names().filter { it.startsWith("draft_") }.forEach { file ->
        val draft = store.read<WorkoutDraft>(file, WorkoutDraft::class.java) ?: return@forEach
        if (draft.discomfort != null || draft.form != null) {
            store.write(file, WorkoutDraft(draft.sessionId, draft.sets, draft.savedAtMillis, draft.muscles, session = draft.session, form = draft.form?.withoutHealthData(), loadAnswers = draft.loadAnswers))
        }
    }
    /** A draft written by a build whose fields were renamed (or that is damaged) is dropped instead of crashing the session. */
    fun load(sessionId: String): WorkoutDraft? {
        val draft = store.read<WorkoutDraft>(name(sessionId), WorkoutDraft::class.java) ?: return null
        val valid = runCatching {
            draft.sets.all { (it as Any?) is DraftSet && (it.exerciseId as String?) != null && (it.weight as String?) != null && (it.reps as String?) != null && (it.rir as String?) != null } &&
                draft.session?.let { s -> (s.id as String?) != null && (s.title as String?) != null && (s.exercises as List<ExerciseView>?) != null } != false
        }.getOrDefault(false)
        if (!valid) { delete(sessionId); return null }
        return draft
    }
    fun delete(sessionId: String) = store.delete(name(sessionId))
    fun clear() = store.clear()
    private fun name(sessionId: String) = "draft_${sessionId.filter { it.isLetterOrDigit() || it == '-' }}.json"
}
