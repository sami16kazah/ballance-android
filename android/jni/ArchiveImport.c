// Game-data import helper for the Android launcher (io.github.sami16kazah.ballance.NativeImport).
// Unpacks an archive of the player's own Ballance copy with libarchive: a RAR self-extractor (Setup.exe),
// a plain .rar or a .zip. Windows program files (.exe, .dll, ...) are skipped: the port does not use them.
#ifndef BALLANCE_IMPORT_NO_JNI
#include <jni.h>
#endif

#include <archive.h>
#include <archive_entry.h>

#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

static int has_suffix(const char *s, const char *suffix)
{
    size_t n = strlen(s), m = strlen(suffix);
    return n >= m && strcasecmp(s + n - m, suffix) == 0;
}

static int skip_entry(const char *name)
{
    static const char *skipped[] = {".exe", ".dll", ".bak", ".ocx", ".sys", ".scr", ".com", ".bat", ".cmd", ".ini", ".lnk"};
    for (size_t i = 0; i < sizeof(skipped) / sizeof(skipped[0]); ++i)
        if (has_suffix(name, skipped[i])) return 1;
    return 0;
}

// Normalises an entry name to a safe relative path: '\' -> '/', no leading '/', no '..' parts.
static int safe_path(const char *in, char *out, size_t size)
{
    size_t o = 0;
    const char *p = in;
    while (*p == '/' || *p == '\\') ++p;
    while (*p) {
        const char *seg = p;
        while (*p && *p != '/' && *p != '\\') ++p;
        size_t len = (size_t)(p - seg);
        if (len == 2 && seg[0] == '.' && seg[1] == '.') return 0;
        if (len > 0 && !(len == 1 && seg[0] == '.')) {
            if (o + len + 2 >= size) return 0;
            if (o) out[o++] = '/';
            memcpy(out + o, seg, len);
            o += len;
        }
        while (*p == '/' || *p == '\\') ++p;
    }
    out[o] = 0;
    return o > 0;
}

static int mkdirs(char *path)
{
    for (char *p = path + 1; *p; ++p) {
        if (*p != '/') continue;
        *p = 0;
        if (mkdir(path, 0775) != 0 && errno != EEXIST) { *p = '/'; return -1; }
        *p = '/';
    }
    return 0;
}

// Start of the embedded archive in a self-extractor: the first RAR or ZIP signature.
static size_t find_archive(const unsigned char *d, size_t n)
{
    static const unsigned char rar[] = {'R', 'a', 'r', '!', 0x1a, 0x07};
    static const unsigned char zip[] = {'P', 'K', 3, 4};
    if (n < 2 || d[0] != 'M' || d[1] != 'Z') return 0;
    for (size_t i = 0; i + 8 < n; ++i) {
        if (d[i] == 'R' && memcmp(d + i, rar, sizeof(rar)) == 0) return i;
        if (d[i] == 'P' && memcmp(d + i, zip, sizeof(zip)) == 0) return i;
    }
    return 0;
}

// Unpacks archivePath into dest. Returns 0 on success, else fills msg. onFile (may be NULL) is called per file.
typedef void (*FileCallback)(void *ctx, const char *name, int count);

int ballance_extract(const char *archivePath, const char *dest, FileCallback onFile, void *ctx, char *msg, size_t msgSize)
{
    msg[0] = 0;
    int fd = open(archivePath, O_RDONLY);
    struct stat st;
    void *map = MAP_FAILED;
    if (fd < 0 || fstat(fd, &st) != 0) {
        snprintf(msg, msgSize, "cannot open %s: %s", archivePath, strerror(errno));
        goto done;
    }
    map = mmap(NULL, (size_t)st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    if (map == MAP_FAILED) {
        snprintf(msg, msgSize, "cannot map %s: %s", archivePath, strerror(errno));
        goto done;
    }
    size_t offset = find_archive((const unsigned char *)map, (size_t)st.st_size);

    struct archive *a = archive_read_new();
    archive_read_support_format_rar(a);
    archive_read_support_format_rar5(a);
    archive_read_support_format_zip(a);
    archive_read_support_format_tar(a);
    archive_read_support_filter_all(a);
    if (archive_read_open_memory(a, (const char *)map + offset, (size_t)st.st_size - offset) != ARCHIVE_OK) {
        snprintf(msg, msgSize, "not a supported archive: %s", archive_error_string(a));
        archive_read_free(a);
        goto done;
    }
    struct archive_entry *entry;
    int count = 0, r;
    char rel[1024], out[2048];
    static char buf[1 << 16];
    while ((r = archive_read_next_header(a, &entry)) == ARCHIVE_OK || r == ARCHIVE_WARN) {
        const char *name = archive_entry_pathname(entry);
        if (!name || !safe_path(name, rel, sizeof(rel))) continue;
        snprintf(out, sizeof(out), "%s/%s", dest, rel);
        if (archive_entry_filetype(entry) == AE_IFDIR) {
            strncat(out, "/", sizeof(out) - strlen(out) - 1);
            mkdirs(out);
            continue;
        }
        if (archive_entry_filetype(entry) != AE_IFREG || skip_entry(rel)) continue;
        mkdirs(out);
        FILE *f = fopen(out, "wb");
        if (!f) {
            snprintf(msg, msgSize, "cannot write %s: %s", out, strerror(errno));
            break;
        }
        la_ssize_t n;
        while ((n = archive_read_data(a, buf, sizeof(buf))) > 0) {
            if (fwrite(buf, 1, (size_t)n, f) != (size_t)n) { n = -2; break; }
        }
        fclose(f);
        if (n < 0) {
            snprintf(msg, msgSize, "%s: %s", rel, n == -2 ? "disk full?" : archive_error_string(a));
            break;
        }
        ++count;
        if (onFile) onFile(ctx, rel, count);
    }
    if (!msg[0] && r != ARCHIVE_EOF)
        snprintf(msg, msgSize, "archive error: %s", archive_error_string(a));
    if (!msg[0] && count == 0)
        snprintf(msg, msgSize, "the archive holds no game files");
    archive_read_free(a);

done:
    if (map != MAP_FAILED) munmap(map, (size_t)st.st_size);
    if (fd >= 0) close(fd);
    return msg[0] ? -1 : 0;
}

#ifndef BALLANCE_IMPORT_NO_JNI
struct JavaProgress {
    JNIEnv *env;
    jobject progress;
    jmethodID onFile;
};

static void java_on_file(void *ctx, const char *name, int count)
{
    struct JavaProgress *p = (struct JavaProgress *)ctx;
    jstring js = (*p->env)->NewStringUTF(p->env, name);
    (*p->env)->CallVoidMethod(p->env, p->progress, p->onFile, js, count);
    (*p->env)->DeleteLocalRef(p->env, js);
}

JNIEXPORT jstring JNICALL
Java_io_github_sami16kazah_ballance_NativeImport_extract(JNIEnv *env, jclass cls, jstring jarchive, jstring jdest,
                                                          jobject progress)
{
    (void)cls;
    const char *archivePath = (*env)->GetStringUTFChars(env, jarchive, NULL);
    const char *dest = (*env)->GetStringUTFChars(env, jdest, NULL);
    char msg[512];
    struct JavaProgress p = {env, progress, NULL};
    if (progress) {
        jclass pc = (*env)->GetObjectClass(env, progress);
        p.onFile = (*env)->GetMethodID(env, pc, "onFile", "(Ljava/lang/String;I)V");
    }
    int rc = ballance_extract(archivePath, dest, p.onFile ? java_on_file : NULL, &p, msg, sizeof(msg));
    (*env)->ReleaseStringUTFChars(env, jarchive, archivePath);
    (*env)->ReleaseStringUTFChars(env, jdest, dest);
    return rc ? (*env)->NewStringUTF(env, msg) : NULL;
}
#endif
