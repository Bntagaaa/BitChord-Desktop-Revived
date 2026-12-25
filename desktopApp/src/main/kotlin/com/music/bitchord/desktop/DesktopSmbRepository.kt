package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.streams.toList

/**
 * Desktop SMB / NAS share library support via OS-mounted or UNC network paths
 * (e.g. `\\192.168.1.20\Music` on Windows, `/mnt/nas/music` or GVFS mount on Linux).
 * Avoids bundling fragile native SMB drivers while giving full folder-to-album grouping
 * and sidecar cover art discovery.
 */
internal object DesktopSmbRepository {
    private val persistence = DesktopPersistence()
    private const val KEY_SHARE_PATH = "smb_share_path"
    private val AUDIO_EXTS = setOf("mp3", "m4a", "flac", "alac", "ogg", "opus", "aac", "wav", "wma", "aif", "aiff", "webm")
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
    private val COVER_NAMES = listOf("cover", "folder", "front", "album", "artwork")

    private val _sharePath = MutableStateFlow(persistence.string(KEY_SHARE_PATH, ""))
    val sharePath: StateFlow<String> = _sharePath.asStateFlow()

    fun setSharePath(raw: String) {
        val cleaned = raw.trim()
        persistence.saveString(KEY_SHARE_PATH, cleaned)
        _sharePath.value = cleaned
    }

    suspend fun listSongs(): Result<List<Song>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = _sharePath.value.trim()
            if (raw.isBlank()) return@runCatching emptyList()
            val root = Path.of(raw)
            check(Files.isDirectory(root)) { "Network share path is not accessible: $raw" }
            val files = Files.walk(root, 6).use { stream ->
                stream.filter { Files.isRegularFile(it) }.toList()
            }
            val imagesByDir = files.filter { ext(it) in IMAGE_EXTS }.groupBy { it.parent }
            files.filter { ext(it) in AUDIO_EXTS }.map { path ->
                val stem = path.fileName.toString().substringBeforeLast('.')
                val parts = if (" - " in stem) stem.split(" - ", limit = 2) else null
                val album = path.parent?.fileName?.toString()?.takeIf { it.isNotBlank() }
                val cover = imagesByDir[path.parent].orEmpty().firstOrNull { img ->
                    img.fileName.toString().substringBeforeLast('.').lowercase(Locale.ROOT) in COVER_NAMES
                } ?: imagesByDir[path.parent].orEmpty().firstOrNull()
                Song(
                    videoId = "smb:${path.toAbsolutePath()}",
                    title = parts?.get(1)?.trim().orEmpty().ifBlank { stem },
                    artist = parts?.get(0)?.trim().orEmpty().ifBlank { "NAS" },
                    albumName = album,
                    thumbnailUrl = cover?.toUri()?.toString(),
                    localPath = path.toAbsolutePath().toString(),
                    sourceQuality = ext(path).uppercase(Locale.ROOT).takeIf { it in setOf("FLAC", "ALAC", "WAV") },
                )
            }
        }
    }

    private fun ext(path: Path): String =
        path.fileName.toString().substringAfterLast('.', "").lowercase(Locale.ROOT)
}
