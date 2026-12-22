package com.clickpod.player.data

/**
 * Classifies Android system alert sounds (always hidden) and call/voice/phone audio recordings
 * (hidden by default unless the user turns Settings → Recordings → On).
 */
object RecordingFilter {

    private val systemAlertSegments = listOf(
        "/ringtones/",
        "/notifications/",
        "/alarms/",
        "/ui/"
    )

    private val recordingFolderKeywords = listOf(
        "recordings/",
        "/recordings",
        "call recordings",
        "call_recordings",
        "callrecording",
        "call_rec",
        "callrec",
        "call_records",
        "phonerecord",
        "phone_record",
        "phone record",
        "sound_recorder",
        "soundrecorder",
        "sound recorder",
        "voice recorder",
        "voicerecorder",
        "voice_recorder",
        "voice notes",
        "voicenotes",
        "voice_notes",
        "audiorecorder",
        "audio_recorder",
        "audio recorder",
        "whatsapp voice notes",
        "cubeacr",
        "cubecallrecorder",
        "boldbeast",
        "callrecorder",
        "/call/",
        "/calls/",
        "/record/",
        "/records/",
        "/recorder/",
        "/recorded/",
        "/acr/"
    )

    private val recordingBucketExact = setOf(
        "recordings",
        "recording",
        "call recordings",
        "call recording",
        "call_recordings",
        "call_rec",
        "callrec",
        "call",
        "calls",
        "phonerecord",
        "phone record",
        "voice recorder",
        "sound recorder",
        "sound_recorder",
        "audio recorder",
        "recorder",
        "voice notes",
        "voicenotes",
        "whatsapp voice notes",
        "cubeacr",
        "callrecorder"
    )

    private val recordingFilenamePrefixRegex = Regex(
        """^(call[\s_-]?rec(?:ording)?|call\s+recording|voice[\s_-]?note|ptt-\d|rec(?:ord(?:ing)?)?[\s_-]?\d{4,})""",
        RegexOption.IGNORE_CASE
    )

    fun isSystemAlertSound(
        isRingtone: Boolean,
        isNotification: Boolean,
        isAlarm: Boolean,
        relativePath: String?,
        fullPath: String?
    ): Boolean {
        if (isRingtone || isNotification || isAlarm) return true
        val combined = normalizePath(relativePath, fullPath)
        return systemAlertSegments.any { combined.contains(it) }
    }

    fun isCallOrVoiceRecording(
        isRecordingFlag: Boolean,
        relativePath: String?,
        fullPath: String?,
        bucketName: String?,
        albumName: String?,
        displayName: String?
    ): Boolean {
        if (isRecordingFlag) return true

        val combinedPath = normalizePath(relativePath, fullPath)
        if (combinedPath.isNotBlank() && recordingFolderKeywords.any { combinedPath.contains(it) }) {
            return true
        }

        val bucket = bucketName?.trim()?.lowercase().orEmpty()
        if (bucket.isNotBlank() && bucket in recordingBucketExact) {
            return true
        }

        val album = albumName?.trim()?.lowercase().orEmpty()
        if (album.isNotBlank() && album in recordingBucketExact) {
            return true
        }

        val fileName = displayName?.trim().orEmpty()
        if (fileName.isNotBlank() && recordingFilenamePrefixRegex.containsMatchIn(fileName)) {
            return true
        }

        return false
    }

    private fun normalizePath(relativePath: String?, fullPath: String?): String {
        val parts = buildList {
            if (!relativePath.isNullOrBlank()) add("/${relativePath.replace('\\', '/').trim('/')}/")
            if (!fullPath.isNullOrBlank()) add("/${fullPath.replace('\\', '/').trim('/')}/")
        }
        return parts.joinToString(" ").lowercase()
    }
}
