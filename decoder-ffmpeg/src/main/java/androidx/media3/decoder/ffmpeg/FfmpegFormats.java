package androidx.media3.decoder.ffmpeg;

import androidx.annotation.Nullable;
import androidx.media3.common.util.UnstableApi;

/**
 * Formats this module decodes that Media3 has no name for: Monkey's Audio (APE) and WavPack. The
 * app's own extractors give their tracks these MIME types and the initialization data below, the
 * same data FFmpeg's own readers (libavformat's ape.c and wvdec.c) hand its decoders.
 *
 * <p>Not part of Media3: added for the app (see README.md).
 */
@UnstableApi
public final class FfmpegFormats {

  /**
   * Monkey's Audio. Initialization data: [0] FFmpeg's 6-byte "extra data" (file version,
   * compression level and format flags, each 16-bit little-endian), [1] the bits per sample, one
   * byte. Each sample is one APE frame as FFmpeg's reader packs it: the frame's block count and
   * its bit offset ("skip"), each 32-bit little-endian, then the frame's bytes.
   */
  public static final String AUDIO_APE = "audio/x-ape";

  /**
   * WavPack. No initialization data: each sample is one frame, its blocks (from the one flagged
   * initial to the one flagged final) with their 32-byte headers, as FFmpeg's reader packs it.
   */
  public static final String AUDIO_WAVPACK = "audio/x-wavpack";

  /**
   * How many frames a decoder of this format keeps, decoded and to decode: {@code standard} (16,
   * Media3's number) for most, fewer for APE. An APE frame lasts 0.2 to 27 seconds (the "insane"
   * level), and decodes to up to 9 MB; 16 of those would hold minutes of audio and run out of
   * memory. Two keep the next frame decoding while one plays.
   */
  public static int getBufferCount(@Nullable String mimeType, int standard) {
    return AUDIO_APE.equals(mimeType) ? APE_BUFFERS : standard;
  }

  private static final int APE_BUFFERS = 2;

  private FfmpegFormats() {}
}
