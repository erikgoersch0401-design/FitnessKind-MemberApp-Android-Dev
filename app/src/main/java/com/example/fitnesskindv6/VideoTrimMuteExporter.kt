package com.example.fitnesskindv6

import android.content.Context
import android.media.*
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Trims a video to [trimStartMs, trimEndMs] and optionally drops its audio track using
 * Android's native MediaExtractor + MediaMuxer (no re-encoding required).
 */
object VideoTrimMuteExporter {

    fun export(
        context: Context,
        inputUri: Uri,
        trimStartMs: Long,
        trimEndMs: Long,
        muteAudio: Boolean
    ): File {
        val outFile = File(context.cacheDir, "fk_video_${System.currentTimeMillis()}.mp4")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        try {
            extractor.setDataSource(context, inputUri, null)

            val trackCount = extractor.trackCount
            val indexMap = mutableMapOf<Int, Int>()
            var maxBufferSize = 1024 * 1024
            var videoTrackIndex = -1

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // Preserve orientation hint from original video metadata
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, inputUri)
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                if (rot != null && rot in listOf(0, 90, 180, 270)) {
                    muxer.setOrientationHint(rot)
                }
            } catch (_: Exception) {
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }

            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val isVideo = mime.startsWith("video/")
                val isAudio = mime.startsWith("audio/")
                if (!isVideo && !(isAudio && !muteAudio)) continue

                extractor.selectTrack(i)
                val dstIdx = muxer.addTrack(format)
                indexMap[i] = dstIdx
                if (isVideo) videoTrackIndex = i
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxBufferSize = max(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }

            if (indexMap.isEmpty()) {
                throw IllegalStateException("Keine kompatible Video-/Audiospur gefunden")
            }

            val startUs = trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = if (trimEndMs > trimStartMs) trimEndMs * 1000L else Long.MAX_VALUE

            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            muxer.start()

            val buffer = ByteBuffer.allocate(maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var basePtsUs = -1L
            val finishedTracks = mutableSetOf<Int>()

            while (finishedTracks.size < indexMap.size) {
                val sampleTrack = extractor.sampleTrackIndex
                if (sampleTrack < 0) break

                val sampleTimeUs = extractor.sampleTime
                val dstTrack = indexMap[sampleTrack]
                if (dstTrack == null) {
                    extractor.advance()
                    continue
                }

                if (sampleTimeUs > endUs) {
                    finishedTracks.add(sampleTrack)
                    extractor.advance()
                    continue
                }

                // Wait until we hit startUs (or first video sync frame right before startUs)
                if (sampleTimeUs < startUs && sampleTrack != videoTrackIndex && basePtsUs < 0L) {
                    extractor.advance()
                    continue
                }

                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) {
                    finishedTracks.add(sampleTrack)
                    extractor.advance()
                    continue
                }

                if (basePtsUs < 0L) {
                    basePtsUs = sampleTimeUs
                }

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = (sampleTimeUs - basePtsUs).coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags

                muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                extractor.advance()
            }

            muxer.stop()
            return outFile
        } catch (e: Exception) {
            if (outFile.exists()) outFile.delete()
            throw e
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}
