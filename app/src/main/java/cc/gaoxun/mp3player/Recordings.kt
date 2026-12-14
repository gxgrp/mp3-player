package cc.gaoxun.mp3player

import java.util.Locale

// Recorder apps save under folders such as MIUI/sound_recorder/call_rec, Recordings/Call, Sounds/CallRecord or 录音.
private val RECORDING_FOLDER = Regex("record|call_?rec|通话|通話|录音|錄音|録音|녹음|통화", RegexOption.IGNORE_CASE)
private val VOICE_TYPES = setOf("audio/amr", "audio/amr-wb", "audio/3gpp", "audio/3gpp2")

/** Whether a file at [path] (its folder path or full path) with [mimeType] is a call or voice recording. */
fun isRecording(path: String?, mimeType: String?): Boolean {
    if (mimeType?.lowercase(Locale.ROOT) in VOICE_TYPES) return true
    val folder = path?.substringBeforeLast('/', "") ?: return false
    return RECORDING_FOLDER.containsMatchIn(folder)
}
