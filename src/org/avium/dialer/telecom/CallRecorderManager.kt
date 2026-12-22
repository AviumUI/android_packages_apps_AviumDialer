package org.avium.dialer.telecom

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CallRecordingItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedMillis: Long,
    val durationMillis: Long,
    val sizeBytes: Long,
)

object CallRecorderManager {

    private const val TAG = "AviumCallRecorder"
    private val RELATIVE_DIR = "${Environment.DIRECTORY_RECORDINGS}/Call recordings"

    private var recorder: MediaRecorder? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var outputUri: Uri? = null
    private var outputName: String? = null
    private var startMillis: Long = 0L

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var usedMicFallback: Boolean = false
        private set

    val recordingStartMillis: Long
        get() = if (isRecording) startMillis else 0L

    @Synchronized
    fun startRecording(context: Context, peerLabel: String): Result<String> {
        if (isRecording) {
            return Result.success(outputName.orEmpty())
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure(SecurityException("RECORD_AUDIO permission missing"))
        }

        val sanitizedPeer = peerLabel
            .replace(Regex("[^0-9A-Za-z\u4E00-\u9FFF+_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "Call" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = "Call_${sanitizedPeer}_$stamp.m4a"

        // Try true two-way VOICE_CALL first (uses CAPTURE_AUDIO_OUTPUT), then graceful fallbacks.
        val audioSources = listOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )

        var lastError: Throwable? = null
        for (source in audioSources) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.TITLE, displayName.removeSuffix(".m4a"))
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, RELATIVE_DIR)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = runCatching {
                context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (uri == null) {
                lastError = IllegalStateException("MediaStore insert failed")
                continue
            }

            var pfd: ParcelFileDescriptor? = null
            var mr: MediaRecorder? = null
            try {
                pfd = context.contentResolver.openFileDescriptor(uri, "w")
                    ?: throw IllegalStateException("Cannot open output file descriptor")
                mr = MediaRecorder(context.applicationContext).apply {
                    setAudioSource(source)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioSamplingRate(44100)
                    setAudioEncodingBitRate(96000)
                    setOutputFile(pfd.fileDescriptor)
                    prepare()
                    start()
                }
                recorder = mr
                outputPfd = pfd
                outputUri = uri
                outputName = displayName
                startMillis = System.currentTimeMillis()
                usedMicFallback = source != MediaRecorder.AudioSource.VOICE_CALL
                isRecording = true
                Log.i(TAG, "Started call recording ($displayName) using audioSource=$source (micFallback=$usedMicFallback)")
                return Result.success(displayName)
            } catch (t: Throwable) {
                lastError = t
                Log.w(TAG, "AudioSource=$source failed to start recording: ${t.message}")
                runCatching { mr?.reset() }
                runCatching { mr?.release() }
                runCatching { pfd?.close() }
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }

        return Result.failure(lastError ?: IllegalStateException("Unable to start call recording"))
    }

    @Synchronized
    fun stopRecording(context: Context?): String? {
        if (!isRecording && recorder == null) return null
        val mr = recorder
        val pfd = outputPfd
        val uri = outputUri
        val name = outputName
        val durationMs = (System.currentTimeMillis() - startMillis).coerceAtLeast(0L)

        recorder = null
        outputPfd = null
        outputUri = null
        outputName = null
        startMillis = 0L
        usedMicFallback = false
        isRecording = false

        var stoppedCleanly = false
        if (mr != null) {
            stoppedCleanly = runCatching {
                mr.stop()
                true
            }.getOrDefault(false)
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        runCatching { pfd?.close() }

        if (context != null && uri != null) {
            if (stoppedCleanly) {
                val publish = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                    if (durationMs > 0L) {
                        put(MediaStore.Audio.Media.DURATION, durationMs)
                    }
                }
                runCatching { context.contentResolver.update(uri, publish, null, null) }
                Log.i(TAG, "Saved call recording: $name (${durationMs}ms)")
                return name
            } else {
                Log.w(TAG, "Discarding incomplete call recording: $name (${durationMs}ms)")
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
        return null
    }

    fun listRecordings(context: Context): List<CallRecordingItem> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
        )
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
        val args = arrayOf("%Call recordings%")
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        return runCatching {
            val result = ArrayList<CallRecordingItem>()
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                sortOrder,
            )?.use { cursor ->
                val cId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val cName = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val cDate = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val cDur = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val cSize = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(cId)
                    result.add(
                        CallRecordingItem(
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                            displayName = cursor.getString(cName).orEmpty(),
                            dateAddedMillis = cursor.getLong(cDate) * 1000L,
                            durationMillis = cursor.getLong(cDur),
                            sizeBytes = cursor.getLong(cSize),
                        ),
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    fun deleteRecording(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)
}
