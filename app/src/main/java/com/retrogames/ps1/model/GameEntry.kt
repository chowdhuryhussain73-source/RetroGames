package com.retrogames.ps1.model

enum class GamePlatform(val label: String, val badgeColorHex: String) {
    PS1("PS1", "#7C6CF6"),
    PSP("PSP", "#4F8EF7"),
    SEGA("Sega", "#22B8CF");

    companion object {
        fun fromName(raw: String?): GamePlatform {
            return values().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PS1
        }
    }
}

data class GameEntry(
    val title: String,
    val fileName: String,
    val extension: String,
    val uriString: String,
    val coverUriString: String?,
    val platform: GamePlatform = GamePlatform.PS1,
    val lastPlayedMs: Long = 0L
)
