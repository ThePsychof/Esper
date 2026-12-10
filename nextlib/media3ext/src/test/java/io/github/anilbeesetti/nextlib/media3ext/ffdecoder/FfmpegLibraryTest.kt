package io.github.anilbeesetti.nextlib.media3ext.ffdecoder

import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class FfmpegLibraryTest {
    @Test
    fun legacyCodecsSelectTheirExactDecoders() {
        assertEquals("mpeg1video", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_MPEG))
        assertEquals("mpeg4", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_MP4V))
        assertEquals("wmv2", FfmpegLibrary.getCodecName("video/x-ms-wmv2"))
        assertEquals("wmav2", FfmpegLibrary.getCodecName("audio/x-ms-wmav2"))
        assertEquals("pcm_dvd", FfmpegLibrary.getCodecName("audio/x-pcm-dvd"))
    }

    @Test
    fun extendedCodecMimeTypesSelectTheirExactDecoders() {
        assertEquals("vc1", FfmpegLibrary.getCodecName("video/wvc1"))
        assertEquals("wmv3", FfmpegLibrary.getCodecName("video/x-ms-wmv3"))
        assertEquals("flv1", FfmpegLibrary.getCodecName("video/x-flv"))
        assertEquals("prores", FfmpegLibrary.getCodecName("video/prores"))
        assertEquals("mp2", FfmpegLibrary.getCodecName(MimeTypes.AUDIO_MPEG_L2))
        assertEquals("wmapro", FfmpegLibrary.getCodecName("audio/x-ms-wmapro"))
        assertEquals("ape", FfmpegLibrary.getCodecName("audio/ape"))
        assertEquals("wavpack", FfmpegLibrary.getCodecName("audio/wavpack"))
    }

    @Test
    fun av1SelectsDav1d() {
        assertEquals("libdav1d", FfmpegLibrary.getCodecName(MimeTypes.VIDEO_AV1))
    }
}
