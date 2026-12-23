package cc.gaoxun.mp3player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.text.Collator
import java.util.Locale

class Song(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val duration: Long,
    val track: Int,
    val added: Long,
) {
    fun matches(query: String) = matchesSearch(query, title, artist, album)

    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(songUri(id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(ContentUris.withAppendedId(ALBUM_ART, albumId))
                .build()
        )
        .build()
}

private val ALBUM_ART: Uri = "content://media/external/audio/albumart".toUri()

fun songUri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

/** Every song on the device's storage except call and voice recordings, filtered and sorted as set by the user. */
fun querySongs(context: Context): List<Song> {
    val columns = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.RELATIVE_PATH,
        MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.TRACK,
        MediaStore.Audio.Media.DATE_ADDED,
    )
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.IS_RECORDING} = 0"
    val settings = Settings(context)
    val minDuration = settings.minSeconds * 1000L
    val songs = ArrayList<Song>()
    context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns, selection, null, null)?.use { c ->
        while (c.moveToNext()) {
            if (c.getLong(5) < minDuration || isRecording(c.getString(6), c.getString(7))) continue
            songs += Song(
                id = c.getLong(0),
                title = c.getString(1).orEmpty(),
                artist = c.getString(2)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                album = c.getString(3)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                albumId = c.getLong(4),
                duration = c.getLong(5),
                track = c.getInt(8),
                added = c.getLong(9),
            )
        }
    }
    val collator = Collator.getInstance(Locale.getDefault())
    val text = nullsLast(Comparator<String> { a, b -> collator.compare(a, b) }) // in the language's own order
    val byTitle = compareBy<Song, String?>(text) { it.title }
    return songs.sortedWith(
        when (settings.sortBy) {
            SortBy.TITLE -> byTitle
            SortBy.ARTIST -> compareBy<Song, String?>(text) { it.artist }.then(byTitle)
            SortBy.ALBUM -> compareBy<Song, String?>(text) { it.album }.thenBy { it.track }.then(byTitle)
            SortBy.NEWEST -> compareByDescending<Song> { it.added }.then(byTitle)
        }
    )
}

fun formatTime(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = total / 60 % 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}
