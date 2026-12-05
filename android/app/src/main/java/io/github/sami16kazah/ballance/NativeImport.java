package io.github.sami16kazah.ballance;

/** libimport.so (android/jni/ArchiveImport.c): unpacks a Ballance archive with libarchive. */
final class NativeImport {
    static {
        System.loadLibrary("import");
    }

    interface Progress {
        /** Called for each unpacked file (its path in the archive, how many so far). */
        void onFile(String name, int count);
    }

    /**
     * Unpacks archive (a RAR self-extractor such as the game's Setup.exe, a .rar or a .zip) into dest.
     * Windows program files (.exe, .dll, ...) are skipped.
     *
     * @return null on success, else an error message
     */
    static native String extract(String archive, String dest, Progress progress);

    private NativeImport() {
    }
}
