#include <android/log.h>
#include <dlfcn.h>
#include <elf.h>
#include <fcntl.h>
#include <jni.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <new>

#define LOG_TAG "DirectAudioTrack"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

    constexpr size_t kTrackAllocSize = 0x4000;
    constexpr uint32_t kTrackSentinel = 0xBADDBADD;
    constexpr size_t kSentinelOffset = kTrackAllocSize - sizeof(uint32_t);
    constexpr size_t kAttributionStateSize = 0x200;
    constexpr int kAudioSessionId = 0;
    constexpr int kTransferDefault = 0;

    static const char *kLibAudioclient = "libaudioclient.so";
    static const char *kLibAndroidRuntime = "libandroid_runtime.so";
    static const char *kLibPermission = "libpermission.so";

    static const char *kSymCtor =
            "_ZN7android10AudioTrackC1ERKNS_7content22AttributionSourceStateE";
    static const char *kSymDtor = "_ZN7android10AudioTrackD1Ev";
    static const char *kSymSet =
            "_ZN7android10AudioTrack3setE19audio_stream_type_tj14audio_format_t20audio_channel_mask_tm20audio_output_flags_t"
            "RKNS_2wpINS0_19IAudioTrackCallbackEEEiRKNS_2spINS_7IMemoryEEEb15audio_session_tNS0_13transfer_typeE"
            "PK20audio_offload_info_tRKNS_7content22AttributionSourceStateEPK18audio_attributes_tbfi";
    static const char *kSymWrite = "_ZN7android10AudioTrack5writeEPKvmb";
    static const char *kSymStart = "_ZN7android10AudioTrack5startEv";
    static const char *kSymPause = "_ZN7android10AudioTrack5pauseEv";
    static const char *kSymStop = "_ZN7android10AudioTrack4stopEv";
    static const char *kSymFlush = "_ZN7android10AudioTrack5flushEv";
    static const char *kSymSetVolume = "_ZN7android10AudioTrack9setVolumeEf";
    static const char *kSymGetPosition = "_ZN7android10AudioTrack11getPositionEPj";
    static const char *kSymLatency = "_ZN7android10AudioTrack7latencyEv";
    static const char *kSymGetBufferFrames = "_ZN7android10AudioTrack21getBufferSizeInFramesEv";
    static const char *kSymParcelForJavaObject =
            "_ZN7android19parcelForJavaObjectEP7_JNIEnvP8_jobject";
    static const char *kSymReadFromParcel =
            "_ZN7android7content22AttributionSourceState14readFromParcelEPKNS_6ParcelE";
    static const char *kSymVtable = "_ZTVN7android7content22AttributionSourceStateE";

// native audio_format_t / audio_channel_mask_t / audio_stream_type_t / output flags
// must match the values passed from the Kotlin wrapper.

    using CtorFn = void (*)(void *self, const void *attributionSource);
    using DtorFn = void (*)(void *self);
    using SetFn = int32_t (*)(void *self, int32_t streamType, uint32_t sampleRate, int32_t format,
            uint32_t channelMask, size_t frameCount, int32_t flags,
            const void *callbackWeak, int32_t notificationFrames,
            const void *sharedBuffer, bool threadCanCallJava, int32_t sessionId,
            int32_t transferType, const void *offloadInfo,
            const void *attributionSource, const void *attributes,
            bool doNotReconnect, float maxRequiredSpeed, int32_t trailing);
    using WriteFn = int64_t (*)(void *self, const void *buffer, size_t size, bool blocking);
    using StatusFn = int32_t (*)(void *self);
    using SetVolumeFn = int32_t (*)(void *self, float volume);
    using GetPositionFn = int32_t (*)(void *self, uint32_t *position);
    using LatencyFn = uint32_t (*)(void *self);
    using GetBufferFramesFn = uint64_t (*)(void *self);
    using ParcelForJavaObjectFn = void *(*)(JNIEnv *env, jobject javaParcel);
    using ReadFromParcelFn = int32_t (*)(void *self, const void *parcel);

    struct AudioAttributesCompat {
        int32_t content_type;
        int32_t usage;
        int32_t source;
        uint32_t flags;
        char tags[256];
    };

    struct DirectTrack {
        void *obj;
        int32_t sampleRate;
    };

    struct AudioSymbols {
        CtorFn ctor = nullptr;
        DtorFn dtor = nullptr;
        SetFn set = nullptr;
        WriteFn write = nullptr;
        StatusFn start = nullptr;
        StatusFn pause = nullptr;
        StatusFn stop = nullptr;
        StatusFn flush = nullptr;
        SetVolumeFn setVolume = nullptr;
        GetPositionFn getPosition = nullptr;
        LatencyFn latency = nullptr;
        GetBufferFramesFn getBufferFrames = nullptr;
        ParcelForJavaObjectFn parcelForJavaObject = nullptr;
        ReadFromParcelFn readFromParcel = nullptr;
        const void *attributionVtable = nullptr;
    };

    static std::mutex g_mutex;
    static AudioSymbols g_syms;
    static bool g_symsReady = false;
    static void *g_attributionState = nullptr;

    static void *try_dlopen_dlsym(const char *lib, const char *symbol) {
        const char *dirs[] = {"/system/lib64/", "/system/lib/"};
        char path[256];
        for (const char *dir: dirs) {
            snprintf(path, sizeof(path), "%s%s", dir, lib);
            void *handle = dlopen(path, RTLD_NOW | RTLD_LOCAL);
            if (!handle) continue;
            void *addr = dlsym(handle, symbol);
            if (addr) {
                LOGI("resolved %s with dlopen(%s)", symbol, path);
                return addr;
            }
        }
        return nullptr;
    }

    static void *resolve_symbol_elf(const char *libFile, const char *symbol) {
        FILE *f = fopen("/proc/self/maps", "r");
        if (!f) return nullptr;
        char line[1024];
        char path[512] = {0};
        uintptr_t loadBias = 0;
        bool found = false;
        unsigned long minOffset = ~0UL;
        while (fgets(line, sizeof(line), f)) {
            unsigned long start = 0, end = 0, offset = 0;
            char perms[8] = {0};
            char localPath[512] = {0};
            if (sscanf(line, "%lx-%lx %7s %lx %*s %*s %511[^\n]", &start, &end, perms, &offset,
                    localPath) != 5)
                continue;
            if (!strstr(localPath, libFile)) continue;
            if (offset < minOffset) {
                minOffset = offset;
                loadBias = (uintptr_t) start - offset;
                strncpy(path, localPath, sizeof(path) - 1);
                found = true;
            }
        }
        fclose(f);
        if (!found) {
            const char *dirs[] = {"/system/lib64/", "/system/lib/"};
            for (const char *dir: dirs) {
                snprintf(path, sizeof(path), "%s%s", dir, libFile);
                if (access(path, R_OK) == 0) {
                    found = true;
                    break;
                }
            }
        }
        if (!found) return nullptr;

        int fd = open(path, O_RDONLY);
        if (fd < 0) return nullptr;
        struct stat st;
        if (fstat(fd, &st) < 0 || st.st_size <= 0) {
            close(fd);
            return nullptr;
        }
        void *map = mmap(nullptr, (size_t) st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
        close(fd);
        if (map == MAP_FAILED) return nullptr;

        const auto *ehdr = static_cast<const Elf64_Ehdr *>(map);
        if (memcmp(ehdr->e_ident, ELFMAG, SELFMAG) != 0 || ehdr->e_ident[EI_CLASS] != ELFCLASS64) {
            munmap(map, (size_t) st.st_size);
            return nullptr;
        }
        const size_t size = (size_t) st.st_size;
        const auto *shdrs = reinterpret_cast<const Elf64_Shdr *>(
                static_cast<const uint8_t *>(map) + ehdr->e_shoff);
        const Elf64_Shdr *dynsym = nullptr;
        const Elf64_Shdr *dynstr = nullptr;
        for (int i = 0; i < ehdr->e_shnum; ++i) {
            const auto &sh = shdrs[i];
            if (sh.sh_type == SHT_DYNSYM) {
                dynsym = &sh;
                if (sh.sh_link < ehdr->e_shnum) dynstr = &shdrs[sh.sh_link];
                break;
            }
        }
        if (!dynsym || !dynstr) {
            munmap(map, size);
            return nullptr;
        }
        if (dynsym->sh_offset + dynsym->sh_size > size || dynstr->sh_offset + dynstr->sh_size > size) {
            munmap(map, size);
            return nullptr;
        }
        const auto *syms = reinterpret_cast<const Elf64_Sym *>(
                static_cast<const uint8_t *>(map) + dynsym->sh_offset);
        const char *strtab = reinterpret_cast<const char *>(
                static_cast<const uint8_t *>(map) + dynstr->sh_offset);
        const size_t count = dynsym->sh_size / sizeof(Elf64_Sym);
        const size_t strSize = dynstr->sh_size;
        void *result = nullptr;
        for (size_t i = 0; i < count; ++i) {
            const auto &sym = syms[i];
            if (sym.st_name == 0 || sym.st_name >= strSize) continue;
            const char *name = strtab + sym.st_name;
            if (strncmp(name, symbol, strSize - sym.st_name) == 0) {
                if (sym.st_value != 0) {
                    result = reinterpret_cast<void *>(loadBias + sym.st_value);
                    break;
                }
            }
        }
        munmap(map, size);
        if (result) LOGI("resolved %s via ELF map (%s)", symbol, libFile);
        return result;
    }

    static void *resolve_symbol(const char *lib, const char *symbol) {
        void *addr = try_dlopen_dlsym(lib, symbol);
        if (!addr) addr = resolve_symbol_elf(lib, symbol);
        return addr;
    }

    static bool ensure_symbols() {
        if (g_symsReady) return true;
        g_syms.ctor = reinterpret_cast<CtorFn>(resolve_symbol(kLibAudioclient, kSymCtor));
        g_syms.dtor = reinterpret_cast<DtorFn>(resolve_symbol(kLibAudioclient, kSymDtor));
        g_syms.set = reinterpret_cast<SetFn>(resolve_symbol(kLibAudioclient, kSymSet));
        g_syms.write = reinterpret_cast<WriteFn>(resolve_symbol(kLibAudioclient, kSymWrite));
        g_syms.start = reinterpret_cast<StatusFn>(resolve_symbol(kLibAudioclient, kSymStart));
        g_syms.pause = reinterpret_cast<StatusFn>(resolve_symbol(kLibAudioclient, kSymPause));
        g_syms.stop = reinterpret_cast<StatusFn>(resolve_symbol(kLibAudioclient, kSymStop));
        g_syms.flush = reinterpret_cast<StatusFn>(resolve_symbol(kLibAudioclient, kSymFlush));
        g_syms.setVolume = reinterpret_cast<SetVolumeFn>(resolve_symbol(kLibAudioclient, kSymSetVolume));
        g_syms.getPosition =
                reinterpret_cast<GetPositionFn>(resolve_symbol(kLibAudioclient, kSymGetPosition));
        g_syms.latency = reinterpret_cast<LatencyFn>(resolve_symbol(kLibAudioclient, kSymLatency));
        g_syms.getBufferFrames =
                reinterpret_cast<GetBufferFramesFn>(resolve_symbol(kLibAudioclient, kSymGetBufferFrames));
        g_syms.parcelForJavaObject = reinterpret_cast<ParcelForJavaObjectFn>(
                resolve_symbol(kLibAndroidRuntime, kSymParcelForJavaObject));
        g_syms.readFromParcel =
                reinterpret_cast<ReadFromParcelFn>(resolve_symbol(kLibPermission, kSymReadFromParcel));
        g_syms.attributionVtable = resolve_symbol(kLibPermission, kSymVtable);
        if (!g_syms.attributionVtable) {
            g_syms.attributionVtable = resolve_symbol(kLibAudioclient, kSymVtable);
        }
        bool ok = g_syms.ctor && g_syms.dtor && g_syms.set && g_syms.write && g_syms.start &&
                g_syms.pause && g_syms.stop && g_syms.flush && g_syms.setVolume &&
                g_syms.getPosition && g_syms.latency && g_syms.getBufferFrames &&
                g_syms.parcelForJavaObject && g_syms.readFromParcel;
        if (!ok) {
            LOGE("symbol resolution failed: ctor=%p set=%p write=%p parcel=%p read=%p", g_syms.ctor,
                    g_syms.set, g_syms.write, g_syms.parcelForJavaObject, g_syms.readFromParcel);
            return false;
        }
        g_symsReady = true;
        return true;
    }

    static bool ensure_attribution_state(JNIEnv *env, jobject javaParcel) {
        if (g_attributionState) return true;
        if (!javaParcel) {
            LOGE("attribution parcel is null");
            return false;
        }
        void *parcel = g_syms.parcelForJavaObject(env, javaParcel);
        if (!parcel) {
            LOGE("parcelForJavaObject returned null");
            return false;
        }
        void *state = nullptr;
        if (posix_memalign(&state, 16, kAttributionStateSize) != 0 || !state) return false;
        memset(state, 0, kAttributionStateSize);
        if (g_syms.attributionVtable) {
            // itanium abi: offset-to-top + typeinfo come before the vtable entries
            *reinterpret_cast<const void **>(state) =
                    static_cast<const uint8_t *>(g_syms.attributionVtable) + 2 * sizeof(void *);
        }
        int32_t rc = g_syms.readFromParcel(state, parcel);
        if (rc != 0) {
            LOGE("readFromParcel failed: %d", rc);
            free(state);
            return false;
        }
        g_attributionState = state;
        LOGI("created attribution source state");
        return true;
    }

    static DirectTrack *handle_from_jlong(jlong handle) {
        return reinterpret_cast<DirectTrack *>(static_cast<intptr_t>(handle));
    }

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeOpen(
        JNIEnv *env, jobject /*thiz*/, jint sampleRate, jint channelMask, jint encoding,
        jint streamType, jint flags, jint frameCount, jobject javaParcel) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!ensure_symbols()) return 0;
    if (!ensure_attribution_state(env, javaParcel)) return 0;
    if (sampleRate <= 0 || frameCount <= 0) return 0;

    void *obj = ::operator new(kTrackAllocSize, std::nothrow);
    if (!obj) return 0;
    memset(obj, 0, kTrackAllocSize);
    *reinterpret_cast<uint32_t *>(static_cast<uint8_t *>(obj) + kSentinelOffset) = kTrackSentinel;

    g_syms.ctor(obj, g_attributionState);
    if (*reinterpret_cast<uint32_t *>(static_cast<uint8_t *>(obj) + kSentinelOffset) !=
            kTrackSentinel) {
        LOGE("AudioTrack ctor overwrote sentinel");
        ::operator delete(obj);
        return 0;
    }

    uint64_t nullWp = 0;
    uint64_t nullSp = 0;
    AudioAttributesCompat attributes{};
    attributes.content_type = 2;  // AUDIO_CONTENT_TYPE_MUSIC
    attributes.usage = 1;         // AUDIO_USAGE_MEDIA
    attributes.source = 0;        // AUDIO_SOURCE_DEFAULT
    attributes.flags = 0;
    int32_t rc = g_syms.set(obj, streamType, (uint32_t) sampleRate, encoding, (uint32_t) channelMask,
            (size_t) frameCount, flags, &nullWp, 0, &nullSp, true, kAudioSessionId,
            kTransferDefault, nullptr, g_attributionState, &attributes, true, 1.0f,
            0);
    if (rc != 0) {
        LOGE("AudioTrack::set failed rc=%d sr=%d fmt=%d ch=%u flags=0x%x frames=%d", rc,
                sampleRate, encoding, (unsigned) channelMask, flags, frameCount);
        g_syms.dtor(obj);
        ::operator delete(obj);
        return 0;
    }
    auto *track = static_cast<DirectTrack *>(calloc(1, sizeof(DirectTrack)));
    if (!track) {
        g_syms.dtor(obj);
        ::operator delete(obj);
        return 0;
    }
    track->obj = obj;
    track->sampleRate = sampleRate;
    LOGI("opened direct AudioTrack sr=%d fmt=%d ch=%u flags=0x%x frames=%d", sampleRate, encoding,
            (unsigned) channelMask, flags, frameCount);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(track));
}

extern "C" JNIEXPORT jlong JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeWrite(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jobject buffer, jint offset, jint size) {
    DirectTrack *track = handle_from_jlong(handle);
    if (!track || !buffer || offset < 0 || size <= 0) return -22;
    void *ptr = env->GetDirectBufferAddress(buffer);
    jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (!ptr || offset > capacity || size > capacity - offset) {
        LOGE("write range out of bounds (cap=%lld offset=%d size=%d)", (long long) capacity,
                offset, size);
        return -22;
    }
    return g_syms.write(track->obj, static_cast<const uint8_t *>(ptr) + offset, (size_t) size,
            false);
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeStart(JNIEnv *, jobject, jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? g_syms.start(track->obj) : -22;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativePause(JNIEnv *, jobject, jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? g_syms.pause(track->obj) : -22;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeStop(JNIEnv *, jobject, jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? g_syms.stop(track->obj) : -22;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeFlush(JNIEnv *, jobject, jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? g_syms.flush(track->obj) : -22;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeSetVolume(JNIEnv *, jobject,
        jlong handle, jfloat volume) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? g_syms.setVolume(track->obj, volume) : -22;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeGetPositionFrames(JNIEnv *, jobject,
        jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    if (!track) return -22;
    uint32_t pos = 0;
    int32_t rc = g_syms.getPosition(track->obj, &pos);
    if (rc != 0) return -rc;
    return (jint) pos;
}

extern "C" JNIEXPORT jint JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeGetLatencyMs(JNIEnv *, jobject,
        jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? (jint) g_syms.latency(track->obj) : -22;
}

extern "C" JNIEXPORT jlong JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeGetBufferSizeInFrames(JNIEnv *,
        jobject,
        jlong handle) {
    DirectTrack *track = handle_from_jlong(handle);
    return track ? (jlong) g_syms.getBufferFrames(track->obj) : -22;
}

extern "C" JNIEXPORT void JNICALL
Java_paige_navic_playback_direct_DirectAudioTrackNative_nativeRelease(JNIEnv *, jobject,
        jlong handle) {
    std::lock_guard<std::mutex> lock(g_mutex);
    DirectTrack *track = handle_from_jlong(handle);
    if (!track) return;
    if (track->obj) {
        g_syms.dtor(track->obj);
        ::operator delete(track->obj);
    }
    free(track);
}
