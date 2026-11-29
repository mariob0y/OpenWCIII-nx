// warsmash-nx: pre-rendered movies on the Switch 2, decoded in-process (the PC launches ffmpeg, which
// the console cannot). The AVI is read whole and split into packets here (no libavformat: it would
// link ffmpeg's network protocols); the pictures are decoded by devkitPro's switch-ffmpeg libavcodec
// (software decoders only: VP9 for Warcraft III 1.30+, MPEG-4 Part 2 for the classic DivX movies)
// on a thread of their own, and converted to RGB888 by libswscale. The sound is not played here:
// 1.30+ keeps it in a separate MP3, and the classic AVI's own MP3 is handed out (embeddedAudio) for
// nx_audio's movie track (nxaudio::trackPlay), whose clock the pictures follow.
#pragma once

#include <cstddef>
#include <cstdint>

namespace nxmovie {

struct Movie;

/// Opens an AVI and starts decoding it. On failure returns null and sets *error.
Movie *open(const char *path, const char **error);
int width(const Movie *movie);
int height(const Movie *movie);
double fps(const Movie *movie);
double duration(const Movie *movie);
/// The AVI's own sound (MP3, or PCM as a WAV) for nxaudio::musicLoad; null (size 0) when silent.
const uint8_t *embeddedAudio(const Movie *movie, size_t *size);
/// Copies the next picture (RGB888, rows from the top, width * height * 3 bytes) into out.
/// 1: copied; 0: not decoded yet; -1: no pictures left.
int nextFrame(Movie *movie, uint8_t *out);
/// Stops the decoder thread and frees everything.
void close(Movie *movie);

/// Reads a whole file (the separate soundtrack) into memory; false if it cannot be read.
bool readFile(const char *path, uint8_t **data, size_t *size);

} // namespace nxmovie
