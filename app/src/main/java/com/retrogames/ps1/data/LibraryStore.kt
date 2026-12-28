package com.retrogames.ps1.data

import android.content.Context
import android.content.SharedPreferences
import com.retrogames.ps1.model.GameEntry
import com.retrogames.ps1.model.GamePlatform
import org.json.JSONArray
import org.json.JSONObject

data class PlatformFolder(
    val uriString: String,
    val platform: GamePlatform
)

class LibraryStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("retro_games_store", Context.MODE_PRIVATE)

    var setupCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SETUP_DONE, value).apply()
        }

    var biosUriString: String?
        get() = prefs.getString(KEY_BIOS_URI, null)
        set(value) {
            prefs.edit().putString(KEY_BIOS_URI, value).apply()
        }

    var biosFileName: String?
        get() = prefs.getString(KEY_BIOS_NAME, null)
        set(value) {
            prefs.edit().putString(KEY_BIOS_NAME, value).apply()
        }

    var lastPlayedUri: String?
        get() = prefs.getString(KEY_LAST_PLAYED, null)
        set(value) {
            prefs.edit().putString(KEY_LAST_PLAYED, value).apply()
        }

    fun getPlatformFolders(): List<PlatformFolder> {
        val raw = prefs.getString(KEY_FOLDERS_V2, null)
        if (!raw.isNullOrBlank()) {
            return try {
                val arr = JSONArray(raw)
                val list = ArrayList<PlatformFolder>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri")
                    val plat = GamePlatform.fromName(obj.optString("platform"))
                    if (uri.isNotBlank()) list.add(PlatformFolder(uri, plat))
                }
                list
            } catch (_: Throwable) {
                emptyList()
            }
        }
        // Seamless migration from v1 PS1-only folder list
        val legacy = prefs.getString(KEY_FOLDERS_LEGACY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(legacy)
            val list = ArrayList<PlatformFolder>(arr.length())
            for (i in 0 until arr.length()) {
                val uri = arr.optString(i)
                if (uri.isNotBlank()) list.add(PlatformFolder(uri, GamePlatform.PS1))
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun addPlatformFolder(uriString: String, platform: GamePlatform) {
        val current = getPlatformFolders().toMutableList()
        current.removeAll { it.uriString == uriString && it.platform == platform }
        current.add(PlatformFolder(uriString, platform))
        val arr = JSONArray()
        for (pf in current) {
            arr.put(
                JSONObject().apply {
                    put("uri", pf.uriString)
                    put("platform", pf.platform.name)
                }
            )
        }
        prefs.edit().putString(KEY_FOLDERS_V2, arr.toString()).apply()
    }

    fun saveGames(games: List<GameEntry>) {
        val arr = JSONArray()
        for (g in games) {
            val obj = JSONObject().apply {
                put("title", g.title)
                put("fileName", g.fileName)
                put("extension", g.extension)
                put("uriString", g.uriString)
                put("platform", g.platform.name)
                if (g.coverUriString != null) put("coverUriString", g.coverUriString)
                put("lastPlayedMs", g.lastPlayedMs)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_GAMES, arr.toString()).apply()
    }

    fun loadGames(): List<GameEntry> {
        val raw = prefs.getString(KEY_GAMES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<GameEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val uri = obj.optString("uriString")
                if (uri.isBlank()) continue
                result.add(
                    GameEntry(
                        title = obj.optString("title", "Retro Game"),
                        fileName = obj.optString("fileName", ""),
                        extension = obj.optString("extension", ""),
                        uriString = uri,
                        coverUriString = obj.optString("coverUriString").takeIf { it.isNotBlank() },
                        platform = GamePlatform.fromName(obj.optString("platform", "PS1")),
                        lastPlayedMs = obj.optLong("lastPlayedMs", 0L)
                    )
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun removeGameFromLibrary(uriString: String): List<GameEntry> {
        val updated = loadGames().filterNot { it.uriString == uriString }
        saveGames(updated)
        if (lastPlayedUri == uriString) lastPlayedUri = null
        return updated
    }

    fun markGamePlayed(uriString: String): List<GameEntry> {
        val now = System.currentTimeMillis()
        lastPlayedUri = uriString
        val updated = loadGames().map {
            if (it.uriString == uriString) it.copy(lastPlayedMs = now) else it
        }
        saveGames(updated)
        return updated
    }

    companion object {
        private const val KEY_SETUP_DONE = "setup_done"
        private const val KEY_BIOS_URI = "bios_uri"
        private const val KEY_BIOS_NAME = "bios_name"
        private const val KEY_FOLDERS_LEGACY = "folder_uris"
        private const val KEY_FOLDERS_V2 = "platform_folders_v2"
        private const val KEY_GAMES = "games_json"
        private const val KEY_LAST_PLAYED = "last_played_uri"
    }
}
