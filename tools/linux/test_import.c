// PC test of the Android import helper (android/jni/ArchiveImport.c) without JNI:
//   test_import <archive> <dest>   (tools/test_import.sh builds and runs it)
#include <stdio.h>
#include <stddef.h>

typedef void (*FileCallback)(void *ctx, const char *name, int count);
int ballance_extract(const char *archivePath, const char *dest, FileCallback onFile, void *ctx, char *msg, size_t msgSize);

static void on_file(void *ctx, const char *name, int count)
{
    (void)ctx;
    if (count % 50 == 0) printf("%5d %s\n", count, name);
}

int main(int argc, char **argv)
{
    if (argc != 3) { fprintf(stderr, "usage: %s archive dest\n", argv[0]); return 2; }
    char msg[512];
    int rc = ballance_extract(argv[1], argv[2], on_file, NULL, msg, sizeof(msg));
    printf("%s\n", rc ? msg : "ok");
    return rc ? 1 : 0;
}
