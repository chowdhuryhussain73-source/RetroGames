package com.retrogames.ps1.data

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import com.retrogames.ps1.model.GameEntry
import com.retrogames.ps1.model.GamePlatform
import java.util.Locale

object Ps1Scanner {

    private val PS1_BASE = setOf("cue", "chd", "iso", "bin")
    private val PSP_EXT = setOf("iso", "cso", "chd", "pbp")
    private val SEGA_EXT = setOf("md", "gen", "smd", "bin", "sms", "gg", "cue", "chd", "cdi", "gdi", "zip")
    private val COVER_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

    fun allowedExtensions(platform: GamePlatform, allowPbpForPs1: Boolean): Set<String> {
        return when (platform) {
            GamePlatform.PS1 -> if (allowPbpForPs1) PS1_BASE + "pbp" else PS1_BASE
            GamePlatform.PSP -> PSP_EXT
            GamePlatform.SEGA -> SEGA_EXT
        }
    }

    fun scanPlatformFolders(
        context: Context,
        folders: List<PlatformFolder>,
        allowPbpForPs1: Boolean,
        previousGames: List<GameEntry>
    ): List<GameEntry> {
        val previousByUri = previousGames.associateBy { it.uriString }
        val discovered = LinkedHashMap<String, GameEntry>()
        val resolver = context.contentResolver

        for (pf in folders) {
            val treeUri = try {
                Uri.parse(pf.uriString)
            } catch (_: Throwable) {
                continue
            }
            val rootDocId = try {
                DocumentsContract.getTreeDocumentId(treeUri)
            } catch (_: Throwable) {
                continue
            }
            scanDirectory(
                resolver = resolver,
                treeUri = treeUri,
                parentDocId = rootDocId,
                platform = pf.platform,
                depth = 0,
                maxDepth = 2,
                allowedExtensions = allowedExtensions(pf.platform, allowPbpForPs1),
                previousByUri = previousByUri,
                outGames = discovered
            )
        }

        return discovered.values.sortedWith(
            compareBy<GameEntry> { it.platform.ordinal }.thenBy { it.title.lowercase(Locale.ROOT) }
        )
    }

    private fun scanDirectory(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        platform: GamePlatform,
        depth: Int,
        maxDepth: Int,
        allowedExtensions: Set<String>,
        previousByUri: Map<String, GameEntry>,
        outGames: MutableMap<String, GameEntry>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        val dirFiles = ArrayList<Triple<String, String, String>>()
        val subDirs = ArrayList<String>()

        var cursor: Cursor? = null
        try {
            cursor = resolver.query(childrenUri, projection, null, null, null)
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < maxDepth) subDirs.add(docId)
                    } else {
                        dirFiles.add(Triple(docId, name, mime))
                    }
                }
            }
        } catch (_: Throwable) {
            return
        } finally {
            cursor?.close()
        }

        val coversByBase = HashMap<String, String>()
        val cueBases = HashSet<String>()

        for ((docId, name, _) in dirFiles) {
            val dot = name.lastIndexOf('.')
            if (dot <= 0) continue
            val base = name.substring(0, dot).lowercase(Locale.ROOT)
            val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
            if (ext in COVER_EXTENSIONS) {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                coversByBase[base] = docUri.toString()
            } else if (ext == "cue") {
                cueBases.add(base)
            }
        }

        for ((docId, name, _) in dirFiles) {
            val dot = name.lastIndexOf('.')
            if (dot <= 0) continue
            val rawBase = name.substring(0, dot)
            val lowerBase = rawBase.lowercase(Locale.ROOT)
            val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
            if (ext !in allowedExtensions) continue

            // Deduplicate: prefer .cue over companion .bin for disc-based games
            if (ext == "bin" && lowerBase in cueBases) continue

            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val uriStr = docUri.toString()
            val dedupeKey = "${platform.name}::$lowerBase::$ext"
            if (outGames.containsKey(dedupeKey)) continue

            val prev = previousByUri[uriStr]
            outGames[dedupeKey] = GameEntry(
                title = rawBase.replace('_', ' ').trim().ifEmpty { rawBase },
                fileName = name,
                extension = ext,
                uriString = uriStr,
                coverUriString = coversByBase[lowerBase],
                platform = platform,
                lastPlayedMs = prev?.lastPlayedMs ?: 0L
            )
        }

        for (subId in subDirs) {
            scanDirectory(
                resolver = resolver,
                treeUri = treeUri,
                parentDocId = subId,
                platform = platform,
                depth = depth + 1,
                maxDepth = maxDepth,
                allowedExtensions = allowedExtensions,
                previousByUri = previousByUri,
                outGames = outGames
            )
        }
    }

    fun validateGameFileExists(
        context: Context,
        uriString: String,
        extension: String,
        platform: GamePlatform,
        allowPbpForPs1: Boolean
    ): Boolean {
        if (extension.lowercase(Locale.ROOT) !in allowedExtensions(platform, allowPbpForPs1)) return false
        return isDocumentReadable(context, uriString)
    }

    fun isDocumentReadable(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Throwable) {
            return false
        }
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun getDisplayName(context: Context, uri: Uri): String {
        var cursor: Cursor? = null
        return try {
            cursor = context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getString(0) ?: uri.lastPathSegment ?: "Selected File"
            } else {
                uri.lastPathSegment ?: "Selected File"
            }
        } catch (_: Throwable) {
            uri.lastPathSegment ?: "Selected File"
        } finally {
            cursor?.close()
        }
    }
}
