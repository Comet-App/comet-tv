package tv.aniwaves.app.util

import android.media.MediaCodecList
import android.media.MediaDrm
import androidx.media3.common.C

/** Value of the X-Device-Caps header, so the backend can pick a rendition this device can play. */
object DeviceCaps {
    val header: String by lazy {
        val caps = mutableListOf("hls", "dash", "mp4")
        val decoders = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filterNot { it.isEncoder }
                .flatMap { it.supportedTypes.asList() }
                .map { it.lowercase() }
                .toSet()
        }.getOrDefault(emptySet())
        if ("video/avc" in decoders) caps += "h264"
        if ("video/hevc" in decoders) caps += "hevc"
        if ("video/av01" in decoders) caps += "av1"
        if (runCatching { MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID) }.getOrDefault(false)) {
            caps += "widevine"
        }
        caps.joinToString(",")
    }
}
