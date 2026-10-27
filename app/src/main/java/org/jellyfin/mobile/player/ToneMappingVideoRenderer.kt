package org.jellyfin.mobile.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaFormat
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.effect.SingleInputVideoGraph
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.PlaybackVideoGraphWrapper
import androidx.media3.exoplayer.video.VideoFrameReleaseControl
import androidx.media3.exoplayer.video.VideoSink

/**
 * Tone-maps HDR video to SDR on the GPU for decoders that can't do it themselves.
 *
 * Only some decoders honour the request from [ToneMappingCodecAdapterFactory] (Qualcomm's do, Samsung's
 * Exynos decoders don't). This renderer sends the decoded video through media3's video graph, which
 * converts HDR to SDR with OpenGL. Video that the decoder already tone-mapped passes through unchanged.
 */
class ToneMappingVideoRenderer(builder: Builder) : MediaCodecVideoRenderer(builder) {
    private var isDecoderOutputSdr = false

    init {
        // The video graph is only used while video effects are set, even if there are none
        setVideoEffects(emptyList())
    }

    @SuppressLint("RestrictedApi")
    override fun createPlaybackVideoGraphWrapper(
        context: Context,
        videoFrameReleaseControl: VideoFrameReleaseControl,
    ): PlaybackVideoGraphWrapper = PlaybackVideoGraphWrapper.Builder(context, videoFrameReleaseControl)
        .setEnablePlaylistMode(true)
        .setClock(clock)
        // By default media3 loads the video graph by reflection, which breaks once R8 shrinks the release build
        .setVideoGraphFactory(SingleInputVideoGraph.Factory())
        .build()
        .apply { setRequestOpenGlToneMapping(true) }

    override fun onOutputFormatChanged(format: Format, mediaFormat: MediaFormat?) {
        isDecoderOutputSdr = mediaFormat != null &&
            mediaFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER) &&
            mediaFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER) == MediaFormat.COLOR_TRANSFER_SDR_VIDEO
        super.onOutputFormatChanged(format, mediaFormat)
    }

    override fun changeVideoSinkInputStream(
        videoSink: VideoSink,
        inputType: Int,
        format: Format,
        firstFrameReleaseInstruction: Int,
    ) {
        // Describe what the decoder really outputs, so that tone-mapped video isn't tone-mapped again
        val sinkFormat = when {
            isDecoderOutputSdr && ColorInfo.isTransferHdr(format.colorInfo) -> {
                format.buildUpon().setColorInfo(ColorInfo.SDR_BT709_LIMITED).build()
            }
            else -> format
        }
        super.changeVideoSinkInputStream(videoSink, inputType, sinkFormat, firstFrameReleaseInstruction)
    }
}
