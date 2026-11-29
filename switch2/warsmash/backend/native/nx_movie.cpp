// warsmash-nx: see nx_movie.h.
//
// Warcraft III 1.31's movies: 800x368 VP9 at 24 fps, 2,965-5,673 frames, 15-28 MB, no sound stream
// (Movies\audio\<name>.mp3 in the locale's folder holds it). The decoder keeps kSlots pictures ahead
// (~0.9 MB each); a zero-size video chunk (AVI's "same picture again") repeats the last one, so the
// count of pictures matches the AVI's frame count and the timing stays right.
#include "nx_movie.h"

#include <switch.h>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavutil/log.h>
#include <libavutil/pixdesc.h>
#include <libswscale/swscale.h>
}

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <vector>

// breadcrumbs into the log (nx_switchgdx.cpp)
extern "C" void nx_event(const char *what);

namespace nxmovie {

namespace {

constexpr int kSlots = 6;

uint32_t le32(const uint8_t *p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t) p[3] << 24; }
uint16_t le16(const uint8_t *p) { return (uint16_t) (p[0] | p[1] << 8); }

bool is(const uint8_t *p, const char *id) { return memcmp(p, id, 4) == 0; }

struct Packet {
    size_t offset, size;
};

} // namespace

struct Movie {
    std::vector<uint8_t> file;
    std::vector<Packet> packets; // video chunks in order; size 0: the previous picture again
    std::vector<uint8_t> audio;
    int width = 0, height = 0;
    double fps = 0, duration = 0;
    AVCodecID codec = AV_CODEC_ID_NONE;
    uint32_t tag = 0;

    Thread thread{};
    bool threadStarted = false;
    std::atomic<bool> stop{false};
    std::mutex lock;
    std::vector<uint8_t> slots[kSlots];
    int head = 0, count = 0;
    bool done = false;
};

namespace {

// ---- the AVI ----

struct AviInfo {
    int stream = -1, video = -1, audio = -1;
    uint32_t scale = 0, rate = 0, length = 0, compression = 0;
    int32_t width = 0, height = 0;
    uint16_t audioTag = 0, audioChannels = 0, audioBits = 0;
    uint32_t audioRate = 0;
    size_t moviStart = 0, moviEnd = 0;
};

/// The header chunks between pos and end (hdrl and its strl lists), and where movi is.
void walkHeaders(const std::vector<uint8_t> &f, size_t pos, size_t end, AviInfo &info) {
    const uint8_t *d = f.data();
    while (pos + 8 <= end) {
        const uint8_t *id = d + pos;
        const uint32_t size = le32(d + pos + 4);
        const size_t body = pos + 8;
        const size_t bodyEnd = std::min(end, body + (size_t) size);
        if (is(id, "LIST") && body + 4 <= bodyEnd) {
            if (is(d + body, "movi")) {
                info.moviStart = body + 4;
                info.moviEnd = bodyEnd;
            } else {
                walkHeaders(f, body + 4, bodyEnd, info);
            }
        } else if (is(id, "strh") && body + 36 <= bodyEnd) {
            info.stream++;
            if (is(d + body, "vids") && info.video < 0) {
                info.video = info.stream;
                info.scale = le32(d + body + 20);
                info.rate = le32(d + body + 24);
                info.length = le32(d + body + 32);
            } else if (is(d + body, "auds") && info.audio < 0) {
                info.audio = info.stream;
            }
        } else if (is(id, "strf")) {
            if (info.stream == info.video && info.video >= 0 && body + 20 <= bodyEnd) {
                info.width = (int32_t) le32(d + body + 4);
                info.height = (int32_t) le32(d + body + 8);
                info.compression = le32(d + body + 16);
            } else if (info.stream == info.audio && info.audio >= 0 && body + 16 <= bodyEnd) {
                info.audioTag = le16(d + body);
                info.audioChannels = le16(d + body + 2);
                info.audioRate = le32(d + body + 4);
                info.audioBits = body + 16 <= bodyEnd ? le16(d + body + 14) : 0;
            }
        }
        pos = body + size + (size & 1);
    }
}

/// The movi list's chunks: video packets in order, and the audio stream's bytes.
void walkMovi(Movie &m, size_t pos, size_t end, const AviInfo &info) {
    const uint8_t *d = m.file.data();
    while (pos + 8 <= end) {
        const uint8_t *id = d + pos;
        const uint32_t size = le32(d + pos + 4);
        const size_t body = pos + 8;
        const size_t bodyEnd = std::min(end, body + (size_t) size);
        if (is(id, "LIST")) {
            if (body + 4 <= bodyEnd)
                walkMovi(m, body + 4, bodyEnd, info); // 'rec ' groups
        } else if (id[0] >= '0' && id[0] <= '9' && id[1] >= '0' && id[1] <= '9') {
            const int stream = (id[0] - '0') * 10 + (id[1] - '0');
            if (stream == info.video && id[2] == 'd')
                m.packets.push_back({body, bodyEnd - body});
            else if (stream == info.audio && id[2] == 'w' && id[3] == 'b')
                m.audio.insert(m.audio.end(), d + body, d + bodyEnd);
        }
        pos = body + size + (size & 1);
    }
}

AVCodecID codecFor(uint32_t compression) {
    char c[5] = {(char) (compression & 0xFF), (char) (compression >> 8 & 0xFF), (char) (compression >> 16 & 0xFF),
                 (char) (compression >> 24 & 0xFF), 0};
    for (char &ch : c)
        if (ch >= 'a' && ch <= 'z')
            ch = (char) (ch - 'a' + 'A');
    const char *mpeg4[] = {"DIVX", "DX50", "XVID", "FMP4", "MP4V", "MP4S", "M4S2", "3IV2", "DIV5", "DIV6"};
    for (const char *name : mpeg4)
        if (!strcmp(c, name))
            return AV_CODEC_ID_MPEG4;
    if (!strcmp(c, "VP90"))
        return AV_CODEC_ID_VP9;
    if (!strcmp(c, "VP80"))
        return AV_CODEC_ID_VP8;
    if (!strcmp(c, "H264") || !strcmp(c, "AVC1") || !strcmp(c, "X264"))
        return AV_CODEC_ID_H264;
    if (!strcmp(c, "DIV3") || !strcmp(c, "MP43") || !strcmp(c, "DIV4"))
        return AV_CODEC_ID_MSMPEG4V3;
    return AV_CODEC_ID_NONE;
}

/// A PCM stream as a WAV file, which nx_audio decodes.
std::vector<uint8_t> wavOf(const std::vector<uint8_t> &pcm, int channels, int rate, int bits) {
    std::vector<uint8_t> w(44 + pcm.size());
    auto put32 = [&](size_t at, uint32_t v) {
        for (int i = 0; i < 4; i++)
            w[at + i] = (uint8_t) (v >> (8 * i));
    };
    auto put16 = [&](size_t at, uint16_t v) {
        w[at] = (uint8_t) v;
        w[at + 1] = (uint8_t) (v >> 8);
    };
    memcpy(&w[0], "RIFF", 4);
    put32(4, (uint32_t) (36 + pcm.size()));
    memcpy(&w[8], "WAVEfmt ", 8);
    put32(16, 16);
    put16(20, 1);
    put16(22, (uint16_t) channels);
    put32(24, (uint32_t) rate);
    put32(28, (uint32_t) (rate * channels * bits / 8));
    put16(32, (uint16_t) (channels * bits / 8));
    put16(34, (uint16_t) bits);
    memcpy(&w[36], "data", 4);
    put32(40, (uint32_t) pcm.size());
    memcpy(&w[44], pcm.data(), pcm.size());
    return w;
}

// ---- decoding ----

/// Software formats only: the switch-ffmpeg build also has NVIDIA (nvtegra) hardware decoders, which
/// talk to the GPU's services; they are never chosen here.
AVPixelFormat softwareFormat(AVCodecContext *, const AVPixelFormat *formats) {
    for (; *formats != AV_PIX_FMT_NONE; formats++) {
        const AVPixFmtDescriptor *desc = av_pix_fmt_desc_get(*formats);
        if (desc && !(desc->flags & AV_PIX_FMT_FLAG_HWACCEL))
            return *formats;
    }
    return AV_PIX_FMT_NONE;
}

/// Waits for a free slot; null when the movie is being closed.
uint8_t *acquireSlot(Movie &m) {
    for (;;) {
        if (m.stop)
            return nullptr;
        {
            std::lock_guard<std::mutex> guard(m.lock);
            if (m.count < kSlots)
                return m.slots[(m.head + m.count) % kSlots].data();
        }
        svcSleepThread(2000000); // 2 ms: the player takes one picture every ~42 ms
    }
}

void publishSlot(Movie &m) {
    std::lock_guard<std::mutex> guard(m.lock);
    m.count++;
}

void decodeThread(void *arg) {
    Movie &m = *(Movie *) arg;
    const size_t frameBytes = (size_t) m.width * m.height * 3;
    const AVCodec *codec = avcodec_find_decoder(m.codec);
    AVCodecContext *ctx = codec ? avcodec_alloc_context3(codec) : nullptr;
    AVPacket *packet = av_packet_alloc();
    AVFrame *frame = av_frame_alloc();
    SwsContext *sws = nullptr;
    std::vector<uint8_t> last(frameBytes);
    bool haveLast = false;
    int decoded = 0, failures = 0;
    if (ctx) {
        ctx->width = m.width;
        ctx->height = m.height;
        ctx->codec_tag = m.tag;
        ctx->thread_count = 1;
        ctx->get_format = softwareFormat;
    }
    if (!ctx || !packet || !frame || avcodec_open2(ctx, codec, nullptr) < 0) {
        printf("movie: the decoder could not be opened\n");
    } else {
        nx_event("movie: decoding");
        // Converts every picture the decoder has ready into the queue; false when closing.
        auto drain = [&]() -> bool {
            while (avcodec_receive_frame(ctx, frame) == 0) {
                sws = sws_getCachedContext(sws, frame->width, frame->height, (AVPixelFormat) frame->format, m.width,
                                           m.height, AV_PIX_FMT_RGB24, SWS_BILINEAR, nullptr, nullptr, nullptr);
                uint8_t *slot = sws ? acquireSlot(m) : nullptr;
                if (!slot) {
                    av_frame_unref(frame);
                    return !m.stop && sws; // no converter: drop the picture
                }
                uint8_t *planes[4] = {slot, nullptr, nullptr, nullptr};
                int strides[4] = {m.width * 3, 0, 0, 0};
                sws_scale(sws, frame->data, frame->linesize, 0, frame->height, planes, strides);
                memcpy(last.data(), slot, frameBytes);
                haveLast = true;
                publishSlot(m);
                decoded++;
                av_frame_unref(frame);
            }
            return !m.stop;
        };
        for (const Packet &p : m.packets) {
            if (m.stop)
                break;
            if (p.size == 0) {
                if (haveLast) {
                    uint8_t *slot = acquireSlot(m);
                    if (!slot)
                        break;
                    memcpy(slot, last.data(), frameBytes);
                    publishSlot(m);
                }
                continue;
            }
            if (av_new_packet(packet, (int) p.size) < 0)
                break;
            memcpy(packet->data, m.file.data() + p.offset, p.size);
            const int rc = avcodec_send_packet(ctx, packet);
            av_packet_unref(packet);
            if (rc < 0 && rc != AVERROR(EAGAIN) && failures++ < 5)
                printf("movie: a packet did not decode (%d)\n", rc);
            if (!drain())
                break;
        }
        if (!m.stop) {
            avcodec_send_packet(ctx, nullptr); // flush the pictures the decoder still holds
            drain();
        }
        printf("movie: decoded %d pictures from %u packets\n", decoded, (unsigned) m.packets.size());
    }
    sws_freeContext(sws);
    av_frame_free(&frame);
    av_packet_free(&packet);
    avcodec_free_context(&ctx);
    std::lock_guard<std::mutex> guard(m.lock);
    m.done = true;
}

} // namespace

bool readFile(const char *path, uint8_t **data, size_t *size) {
    *data = nullptr;
    *size = 0;
    FILE *f = path ? fopen(path, "rb") : nullptr;
    if (!f)
        return false;
    std::vector<uint8_t> bytes;
    uint8_t chunk[1 << 16];
    size_t n;
    while ((n = fread(chunk, 1, sizeof chunk, f)) > 0)
        bytes.insert(bytes.end(), chunk, chunk + n);
    fclose(f);
    if (bytes.empty())
        return false;
    *data = (uint8_t *) malloc(bytes.size());
    if (!*data)
        return false;
    memcpy(*data, bytes.data(), bytes.size());
    *size = bytes.size();
    return true;
}

Movie *open(const char *path, const char **error) {
    *error = nullptr;
    av_log_set_level(AV_LOG_ERROR);
    auto m = new Movie;
    {
        FILE *f = path ? fopen(path, "rb") : nullptr;
        if (!f) {
            *error = "cannot open the file";
            delete m;
            return nullptr;
        }
        fseek(f, 0, SEEK_END);
        const long length = ftell(f);
        fseek(f, 0, SEEK_SET);
        if (length > 0) {
            m->file.resize((size_t) length);
            if (fread(m->file.data(), 1, m->file.size(), f) != m->file.size())
                m->file.clear();
        }
        fclose(f);
    }
    const std::vector<uint8_t> &f = m->file;
    if (f.size() < 12 || !is(f.data(), "RIFF") || !is(f.data() + 8, "AVI ")) {
        *error = "not an AVI file";
        delete m;
        return nullptr;
    }
    AviInfo info;
    walkHeaders(f, 12, f.size(), info);
    if (info.video < 0 || info.scale == 0 || info.rate == 0 || info.width <= 0 || info.height == 0 ||
        info.moviStart == 0) {
        *error = "no video stream";
        delete m;
        return nullptr;
    }
    m->codec = codecFor(info.compression);
    if (m->codec == AV_CODEC_ID_NONE || !avcodec_find_decoder(m->codec)) {
        *error = "the video's compression has no decoder here";
        delete m;
        return nullptr;
    }
    walkMovi(*m, info.moviStart, info.moviEnd, info);
    if (m->packets.empty()) {
        *error = "the AVI has no pictures";
        delete m;
        return nullptr;
    }
    m->tag = info.compression;
    m->width = info.width;
    m->height = info.height < 0 ? -info.height : info.height;
    m->fps = (double) info.rate / info.scale;
    m->duration = (double) std::max<size_t>(info.length, m->packets.size()) / m->fps;
    if (info.audio >= 0 && !m->audio.empty()) {
        if (info.audioTag == 0x55) {
            // MP3: the chunks together are an MP3 stream
        } else if (info.audioTag == 1 && (info.audioBits == 16 || info.audioBits == 8) && info.audioChannels >= 1 &&
                   info.audioChannels <= 2) {
            m->audio = wavOf(m->audio, info.audioChannels, (int) info.audioRate, info.audioBits);
        } else {
            printf("movie: the AVI's sound (format 0x%x) cannot be played\n", info.audioTag);
            m->audio.clear();
        }
    } else {
        m->audio.clear();
    }
    for (auto &slot : m->slots)
        slot.resize((size_t) m->width * m->height * 3);
    char line[160];
    snprintf(line, sizeof line, "movie: %dx%d, %.2f fps, %u packets, %s sound", m->width, m->height, m->fps,
             (unsigned) m->packets.size(), m->audio.empty() ? "no embedded" : "embedded");
    nx_event(line);
    printf("%s\n", line);
    // At the game thread's priority; core -2 is moved off the game thread's core by nx_threads.cpp's
    // threadCreate wrap. 1 MiB of stack: libavcodec keeps large structures on it.
    s32 priority = 0x2C;
    svcGetThreadPriority(&priority, CUR_THREAD_HANDLE);
    if (R_FAILED(threadCreate(&m->thread, decodeThread, m, nullptr, 0x100000, priority, -2)) ||
        R_FAILED(threadStart(&m->thread))) {
        *error = "no decoder thread";
        delete m;
        return nullptr;
    }
    m->threadStarted = true;
    return m;
}

int width(const Movie *movie) { return movie ? movie->width : 0; }
int height(const Movie *movie) { return movie ? movie->height : 0; }
double fps(const Movie *movie) { return movie ? movie->fps : 0; }
double duration(const Movie *movie) { return movie ? movie->duration : 0; }

const uint8_t *embeddedAudio(const Movie *movie, size_t *size) {
    *size = movie ? movie->audio.size() : 0;
    return *size ? movie->audio.data() : nullptr;
}

int nextFrame(Movie *movie, uint8_t *out) {
    if (!movie)
        return -1;
    std::lock_guard<std::mutex> guard(movie->lock);
    if (movie->count == 0)
        return movie->done ? -1 : 0;
    memcpy(out, movie->slots[movie->head].data(), movie->slots[movie->head].size());
    movie->head = (movie->head + 1) % kSlots;
    movie->count--;
    return 1;
}

void close(Movie *movie) {
    if (!movie)
        return;
    movie->stop = true;
    if (movie->threadStarted) {
        threadWaitForExit(&movie->thread);
        threadClose(&movie->thread);
    }
    delete movie;
}

} // namespace nxmovie
