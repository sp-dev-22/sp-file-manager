package com.somdatt.spfilemanager.data

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.Locale

/** One label/value row for the Video Info dialog. */
data class InfoLine(val label: String, val value: String)

/**
 * Reads technical details (resolution, codec, FPS, bitrate, audio
 * channels…) with the framework MediaExtractor + MediaMetadataRetriever.
 * No Media3. Call from a background dispatcher; every failure degrades to
 * fewer rows instead of an error.
 */
object MediaInfo {

    fun load(file: File): List<InfoLine> {
        val lines = mutableListOf<InfoLine>()
        lines.add(InfoLine("Name", file.name))
        lines.add(InfoLine("Path", file.absolutePath))
        try {
            lines.add(InfoLine("Size", Format.size(file.length())))
        } catch (e: Exception) {
            // Ignore.
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        var rotation = 0
        var bitrate = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            rotation = retriever
                .extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
                )?.toIntOrNull() ?: 0
            bitrate = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            // Some containers cannot be probed; extractor may still work.
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Ignore.
            }
        }

        var videoMime: String? = null
        var audioMime: String? = null
        var frameRate: Float? = null
        var videoBitrate: Int? = null
        var audioChannels: Int? = null
        var sampleRate: Int? = null
        var audioBitrate: Int? = null

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                when {
                    mime.startsWith("video/") && videoMime == null -> {
                        videoMime = mime
                        if (width <= 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = format.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (height <= 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = format.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            frameRate = try {
                                format.getFloat(MediaFormat.KEY_FRAME_RATE)
                            } catch (e: Exception) {
                                format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                            }
                        }
                        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            videoBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE)
                        }
                    }
                    mime.startsWith("audio/") && audioMime == null -> {
                        audioMime = mime
                        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            audioChannels =
                                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            audioBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Keep whatever the retriever found.
        } finally {
            try {
                extractor.release()
            } catch (e: Exception) {
                // Ignore.
            }
        }

        if (durationMs > 0) {
            lines.add(InfoLine("Duration", Format.duration(durationMs)))
        }
        if (width > 0 && height > 0) {
            val rotated = if (rotation == 90 || rotation == 270) {
                " (rotated $rotation°)"
            } else ""
            lines.add(InfoLine("Resolution", "$width × $height$rotated"))
        }
        videoMime?.let { lines.add(InfoLine("Video codec", codecName(it))) }
        frameRate?.takeIf { it > 0f }?.let {
            val fpsText = if (it == it.toInt().toFloat()) {
                it.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", it)
            }
            lines.add(InfoLine("Frame rate", "$fpsText fps"))
        }
        val totalBitrate = when {
            bitrate > 0 -> bitrate
            videoBitrate != null || audioBitrate != null ->
                (videoBitrate ?: 0).toLong() + (audioBitrate ?: 0).toLong()
            else -> 0L
        }
        if (totalBitrate > 0) {
            lines.add(InfoLine("Bitrate", formatBitrate(totalBitrate)))
        }
        audioMime?.let { lines.add(InfoLine("Audio codec", codecName(it))) }
        audioChannels?.let {
            val label = when (it) {
                1 -> "1 (Mono)"
                2 -> "2 (Stereo)"
                else -> it.toString()
            }
            lines.add(InfoLine("Audio channels", label))
        }
        sampleRate?.let {
            lines.add(
                InfoLine(
                    "Sample rate",
                    String.format(Locale.US, "%.1f kHz", it / 1000f)
                )
            )
        }
        return lines
    }

    private fun formatBitrate(bitsPerSecond: Long): String = when {
        bitsPerSecond >= 1_000_000 ->
            String.format(Locale.US, "%.2f Mbps", bitsPerSecond / 1_000_000f)
        bitsPerSecond >= 1_000 ->
            String.format(Locale.US, "%.0f kbps", bitsPerSecond / 1_000f)
        else -> "$bitsPerSecond bps"
    }

    /** "video/avc" -> "H.264 (video/avc)" for the common codecs. */
    private fun codecName(mime: String): String {
        val friendly = when (mime.lowercase(Locale.ROOT)) {
            "video/avc" -> "H.264"
            "video/hevc" -> "H.265 / HEVC"
            "video/x-vnd.on2.vp8" -> "VP8"
            "video/x-vnd.on2.vp9" -> "VP9"
            "video/av01" -> "AV1"
            "video/mp4v-es" -> "MPEG-4"
            "video/3gpp" -> "H.263"
            "audio/mp4a-latm" -> "AAC"
            "audio/mpeg" -> "MP3"
            "audio/opus" -> "Opus"
            "audio/vorbis" -> "Vorbis"
            "audio/flac" -> "FLAC"
            "audio/amr-wb", "audio/amr" -> "AMR"
            "audio/raw" -> "PCM"
            else -> null
        }
        return if (friendly != null) "$friendly ($mime)" else mime
    }
}

/** One synced lyrics line; [timeMs] is -1 for untimed plain-text lines. */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * Sidecar .lrc lyrics: for "song.mp3" it looks for "song.lrc" in the same
 * folder. Supports [mm:ss.xx] timestamps (several per line), ignores
 * metadata tags like [ti:...], and falls back to plain lines.
 */
object Lyrics {

    private val timeTag = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun loadFor(audioFile: File): List<LyricLine> {
        val parent = audioFile.parentFile ?: return emptyList()
        val base = audioFile.name.substringBeforeLast('.', audioFile.name)
        val candidates = listOf(
            File(parent, "$base.lrc"),
            File(parent, "$base.LRC"),
            File(parent, "${audioFile.name}.lrc"),
        )
        val lrc = candidates.firstOrNull { it.isFile } ?: return emptyList()
        val rawLines = try {
            // Lyrics files are small; cap the read to stay low-RAM friendly.
            if (lrc.length() > 512 * 1024) return emptyList()
            lrc.readLines(Charsets.UTF_8)
        } catch (e: Exception) {
            return emptyList()
        }
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<LyricLine>()
        for (raw in rawLines) {
            val matches = timeTag.findAll(raw).toList()
            val text = raw.replace(timeTag, "").trim()
            if (matches.isEmpty()) {
                // Skip metadata tags such as [ti:Title] / [ar:Artist].
                if (text.isNotEmpty() && !text.startsWith("[")) {
                    plain.add(LyricLine(-1L, text))
                }
                continue
            }
            if (text.isEmpty()) continue
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val fractionMs = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }
                timed.add(
                    LyricLine(minutes * 60_000 + seconds * 1_000 + fractionMs, text)
                )
            }
        }
        return if (timed.isNotEmpty()) {
            timed.sortedBy { it.timeMs }
        } else {
            plain
        }
    }
}
