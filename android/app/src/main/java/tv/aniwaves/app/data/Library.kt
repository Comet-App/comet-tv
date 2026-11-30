package tv.aniwaves.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * On-device library: the watchlist ("My List") and resume points, in SQLite. There are no
 * accounts, so this is the only place user state lives. Anime cards are stored as JSON so the
 * lists render instantly and offline.
 */
class Library(context: Context, private val json: Json) :
    SQLiteOpenHelper(context, "comet.db", null, 1) {

    /** Bumped after every write; the flows below re-query when it changes. */
    private val changes = MutableStateFlow(0)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE watchlist (anime_id INTEGER PRIMARY KEY, card TEXT NOT NULL, added_at INTEGER NOT NULL)"
        )
        db.execSQL(
            """CREATE TABLE progress (
                episode_id TEXT PRIMARY KEY,
                anime_id INTEGER NOT NULL,
                card TEXT NOT NULL,
                episode_number REAL,
                position_sec INTEGER NOT NULL,
                duration_sec INTEGER NOT NULL,
                finished INTEGER NOT NULL,
                updated_at INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE INDEX progress_anime ON progress(anime_id, updated_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- Watchlist ----------------------------------------------------------------------

    fun watchlist(): Flow<List<AnimeCard>> = changes.map {
        readableDatabase.rawQuery("SELECT card FROM watchlist ORDER BY added_at DESC", null)
            .useAll { json.decodeFromString<AnimeCard>(it.getString(0)) }
    }.flowOn(Dispatchers.IO)

    fun inWatchlist(animeId: Int): Flow<Boolean> = changes.map {
        readableDatabase.rawQuery("SELECT 1 FROM watchlist WHERE anime_id = ?", arrayOf("$animeId"))
            .use { it.moveToFirst() }
    }.flowOn(Dispatchers.IO)

    /** Adds the title, or removes it if it's already there. */
    suspend fun toggleWatchlist(card: AnimeCard) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        val removed = db.delete("watchlist", "anime_id = ?", arrayOf("${card.id}"))
        if (removed == 0) {
            db.insertWithOnConflict(
                "watchlist", null,
                ContentValues().apply {
                    put("anime_id", card.id)
                    put("card", json.encodeToString(card))
                    put("added_at", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
        changes.value++
    }

    // ---- Progress -----------------------------------------------------------------------

    /** Newest unfinished episode per title, most recent first. */
    fun continueWatching(limit: Int = 12): Flow<List<ContinueItem>> = changes.map {
        readableDatabase.rawQuery(
            """SELECT card, episode_id, anime_id, episode_number, position_sec, duration_sec, finished, updated_at
               FROM progress p
               WHERE updated_at = (SELECT MAX(updated_at) FROM progress q WHERE q.anime_id = p.anime_id)
                 AND finished = 0
               ORDER BY updated_at DESC LIMIT ?""",
            arrayOf("$limit"),
        ).useAll { ContinueItem(json.decodeFromString(it.getString(0)), it.toProgress(1)) }
    }.flowOn(Dispatchers.IO)

    /** All saved positions for one title, keyed by episode id. */
    fun progressFor(animeId: Int): Flow<Map<String, Progress>> = changes.map {
        readableDatabase.rawQuery(
            """SELECT episode_id, anime_id, episode_number, position_sec, duration_sec, finished, updated_at
               FROM progress WHERE anime_id = ?""",
            arrayOf("$animeId"),
        ).useAll { it.toProgress(0) }.associateBy { it.episodeId }
    }.flowOn(Dispatchers.IO)

    suspend fun progress(episodeId: String): Progress? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            """SELECT episode_id, anime_id, episode_number, position_sec, duration_sec, finished, updated_at
               FROM progress WHERE episode_id = ?""",
            arrayOf(episodeId),
        ).useAll { it.toProgress(0) }.firstOrNull()
    }

    /**
     * Saves a resume point. [card] is the title snapshot for the Continue Watching strip; when
     * it's null (details failed to load) we reuse one stored earlier, else skip the write.
     */
    suspend fun saveProgress(
        card: AnimeCard?,
        animeId: Int,
        episodeId: String,
        episodeNumber: Double?,
        positionSec: Int,
        durationSec: Int,
    ) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        val cardJson = card?.let { json.encodeToString(it) }
            ?: db.rawQuery("SELECT card FROM progress WHERE anime_id = ? LIMIT 1", arrayOf("$animeId"))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            ?: db.rawQuery("SELECT card FROM watchlist WHERE anime_id = ?", arrayOf("$animeId"))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            ?: return@withContext
        val finished = durationSec > 0 && positionSec >= durationSec * FINISHED_AT
        db.insertWithOnConflict(
            "progress", null,
            ContentValues().apply {
                put("episode_id", episodeId)
                put("anime_id", animeId)
                put("card", cardJson)
                if (episodeNumber != null) put("episode_number", episodeNumber)
                put("position_sec", positionSec)
                put("duration_sec", durationSec)
                put("finished", if (finished) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        changes.value++
    }

    private fun Cursor.toProgress(offset: Int) = Progress(
        episodeId = getString(offset),
        animeId = getInt(offset + 1),
        episodeNumber = if (isNull(offset + 2)) null else getDouble(offset + 2),
        positionSec = getInt(offset + 3),
        durationSec = getInt(offset + 4),
        finished = getInt(offset + 5) == 1,
        updatedAt = getLong(offset + 6),
    )

    private inline fun <T> Cursor.useAll(map: (Cursor) -> T): List<T> = use {
        buildList { while (it.moveToNext()) add(map(it)) }
    }

    private companion object {
        /** Past 92% counts as watched, so credits don't leave an episode "in progress". */
        const val FINISHED_AT = 0.92
    }
}

/** Preferences, stored on the device. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _dark = MutableStateFlow(prefs.getBoolean("dark_mode", false))

    /** Live dark-mode flag; the theme collects this so switching is instant. */
    val dark: StateFlow<Boolean> = _dark.asStateFlow()

    var darkMode: Boolean
        get() = _dark.value
        set(value) {
            prefs.edit { putBoolean("dark_mode", value) }
            _dark.value = value
        }

    var autoNext: Boolean
        get() = prefs.getBoolean("auto_next", true)
        set(value) = prefs.edit { putBoolean("auto_next", value) }

    var autoSkipIntro: Boolean
        get() = prefs.getBoolean("auto_skip_intro", false)
        set(value) = prefs.edit { putBoolean("auto_skip_intro", value) }

    var autoSkipOutro: Boolean
        get() = prefs.getBoolean("auto_skip_outro", false)
        set(value) = prefs.edit { putBoolean("auto_skip_outro", value) }

    var defaultAudio: String
        get() = prefs.getString("default_audio", AUDIO_SUB) ?: AUDIO_SUB
        set(value) = prefs.edit { putString("default_audio", value) }

    /** Last stream server picked in the player (a `StreamServer.id`), sent as a preference. */
    var preferredServer: String?
        get() = prefs.getString("preferred_server", null)
        set(value) = prefs.edit { if (value == null) remove("preferred_server") else putString("preferred_server", value) }

    /** Subtitle size: "S", "M" or "L". */
    var subtitleSize: String
        get() = prefs.getString("sub_size", "M") ?: "M"
        set(value) = prefs.edit { putString("sub_size", value) }

    /** Subtitle style: "classic" (outlined) or "bubble" (manga speech bubble). */
    var subtitleStyle: String
        get() = prefs.getString("sub_style", "classic") ?: "classic"
        set(value) = prefs.edit { putString("sub_style", value) }
}
