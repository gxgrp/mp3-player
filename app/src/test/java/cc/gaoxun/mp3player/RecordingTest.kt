package cc.gaoxun.mp3player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingTest {
    @Test
    fun recordingFoldersAreExcluded() {
        for (path in listOf(
            "MIUI/sound_recorder/call_rec/", "Recordings/Call/", "Sounds/CallRecord/", "Record/Call/",
            "Music/Recordings/Call Recordings/", "录音/通话录音/", "Music/通話/", "録音/", "Call/녹음/",
            "/storage/emulated/0/Recorder/memo.mp3",
        )) assertTrue(path, isRecording(path, "audio/mpeg"))
    }

    @Test
    fun musicAndVoiceFormats() {
        assertFalse(isRecording("Music/Jay Chou/", "audio/mpeg"))
        assertFalse(isRecording("/storage/emulated/0/Download/song.mp3", "audio/mpeg"))
        assertFalse(isRecording("/storage/emulated/0/Records.mp3", "audio/mpeg"))
        assertFalse(isRecording(null, null))
        assertTrue(isRecording("Music/", "audio/amr"))
        assertTrue(isRecording("Music/", "audio/3GPP"))
    }
}
