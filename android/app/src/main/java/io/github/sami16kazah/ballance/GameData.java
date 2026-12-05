package io.github.sami16kazah.ballance;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The imported game: Android/data/io.github.sami16kazah.ballance/files/game. It holds the parts of the
 * player's own Ballance that the engine reads (base.cmo, Database.tdb, 3D Entities, Sounds, Textures, ...)
 * plus the port's runtime files in Bin/ (Player.ini, CK2_3D.ini, open-source fonts). Nothing of the game
 * is part of the APK.
 */
final class GameData {
    /** Folders and files taken from an installation (names compared without case). */
    static final String[] DIRS = {"3D Entities", "Sounds", "Sounds_low", "Textures", "Text"};
    static final String[] FILES = {"base.cmo", "Database.tdb"};
    /** Windows program files of the original game: not used by the port. */
    private static final String[] SKIPPED = {".exe", ".dll", ".bak", ".ocx", ".sys", ".lnk", ".scr"};

    interface Progress {
        void status(String text);
    }

    static File gameDir(Context c) {
        return new File(c.getExternalFilesDir(null), "game");
    }

    static File binDir(Context c) {
        return new File(gameDir(c), "Bin");
    }

    static File logFile(Context c) {
        return new File(c.getExternalFilesDir(null), "ballance.log");
    }

    static String buildName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** What is missing for the game to start, or null when the import is complete. */
    static String missing(File game) {
        if (find(game, "base.cmo") == null) return "base.cmo";
        if (find(game, "Database.tdb") == null) return "Database.tdb";
        File entities = find(game, "3D Entities");
        if (entities == null) return "3D Entities";
        File level = find(entities, "Level");
        if (level == null || find(level, "Level_01.NMO") == null) return "3D Entities/Level/Level_01.NMO";
        if (find(game, "Textures") == null) return "Textures";
        if (find(game, "Sounds") == null) return "Sounds";
        return null;
    }

    /** The child of dir with this name, any case. */
    static File find(File dir, String name) {
        File exact = new File(dir, name);
        if (exact.exists()) return exact;
        String[] names = dir.list();
        if (names == null) return null;
        for (String n : names) if (n.equalsIgnoreCase(name)) return new File(dir, n);
        return null;
    }

    private static boolean skipped(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String s : SKIPPED) if (n.endsWith(s)) return true;
        return false;
    }

    private static boolean wanted(String name, boolean dir) {
        for (String w : dir ? DIRS : FILES) if (w.equalsIgnoreCase(name)) return true;
        return false;
    }

    static void deleteTree(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static void copy(InputStream in, File out) throws IOException {
        File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create " + parent);
        try (OutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Import from an archive (the game's Setup.exe, a .rar or a .zip)

    static void importArchive(Context c, Uri uri, Progress p) throws Exception {
        File game = gameDir(c);
        File work = new File(c.getExternalFilesDir(null), "import-tmp");
        File archive = new File(c.getCacheDir(), "import.archive");
        deleteTree(work);
        try {
            p.status("Reading the archive...");
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("cannot open the file");
                copy(in, archive);
            }
            if (!work.mkdirs()) throw new IOException("cannot create " + work);
            String error = NativeImport.extract(archive.getAbsolutePath(), work.getAbsolutePath(),
                    (name, count) -> {
                        if (count % 10 == 0) p.status("Unpacking (" + count + " files)\n" + name);
                    });
            if (error != null) throw new IOException(error);
            File root = findRoot(work, 4);
            if (root == null) throw new IOException("no base.cmo in the archive: is it Ballance?");
            p.status("Moving the game files into place...");
            deleteTree(game);
            if (!game.mkdirs()) throw new IOException("cannot create " + game);
            File[] items = root.listFiles();
            if (items != null) for (File f : items) {
                if (!wanted(f.getName(), f.isDirectory())) continue;
                File dest = new File(game, f.getName());
                if (!f.renameTo(dest)) throw new IOException("cannot move " + f.getName());
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            archive.delete();
            deleteTree(work);
        }
    }

    /** The folder holding base.cmo, searched breadth first. */
    private static File findRoot(File dir, int depth) {
        ArrayDeque<File[]> queue = new ArrayDeque<>();
        queue.add(new File[]{dir, new File(Integer.toString(depth))});
        while (!queue.isEmpty()) {
            File[] e = queue.poll();
            File d = e[0];
            int left = Integer.parseInt(e[1].getPath());
            File cmo = find(d, "base.cmo");
            if (cmo != null && cmo.isFile()) return d;
            if (left == 0) continue;
            File[] children = d.listFiles();
            if (children != null) for (File ch : children)
                if (ch.isDirectory()) queue.add(new File[]{ch, new File(Integer.toString(left - 1))});
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Import from a folder (an installed or unpacked Ballance), through the storage access framework

    private static final String[] COLS = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE};

    private static List<String[]> children(ContentResolver r, Uri tree, String docId) {
        List<String[]> out = new ArrayList<>();
        Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor cur = r.query(uri, COLS, null, null, null)) {
            while (cur != null && cur.moveToNext())
                out.add(new String[]{cur.getString(0), cur.getString(1), cur.getString(2)});
        }
        return out;
    }

    private static boolean isDir(String[] k) {
        return DocumentsContract.Document.MIME_TYPE_DIR.equals(k[2]);
    }

    static void importFolder(Context c, Uri tree, Progress p) throws Exception {
        ContentResolver r = c.getContentResolver();
        p.status("Looking for base.cmo...");
        // breadth first: the picked folder may be the game, or hold it a few levels down
        ArrayDeque<Object[]> queue = new ArrayDeque<>();
        queue.add(new Object[]{DocumentsContract.getTreeDocumentId(tree), 4});
        String rootId = null;
        while (!queue.isEmpty() && rootId == null) {
            Object[] e = queue.poll();
            List<String[]> kids = children(r, tree, (String) e[0]);
            for (String[] k : kids)
                if (!isDir(k) && "base.cmo".equalsIgnoreCase(k[1])) rootId = (String) e[0];
            if (rootId == null && (int) e[1] > 0)
                for (String[] k : kids) if (isDir(k)) queue.add(new Object[]{k[0], (int) e[1] - 1});
        }
        if (rootId == null) throw new IOException("no base.cmo in that folder: choose the Ballance folder");
        File game = gameDir(c);
        File work = new File(c.getExternalFilesDir(null), "import-tmp");
        deleteTree(work);
        long[] copied = {0};
        for (String[] k : children(r, tree, rootId)) {
            if (!wanted(k[1], isDir(k))) continue;
            File out = new File(work, k[1]);
            if (isDir(k)) copyTree(r, tree, k[0], out, copied, p);
            else copyDoc(r, tree, k[0], out, copied, p);
        }
        deleteTree(game);
        if (!work.renameTo(game)) throw new IOException("cannot move the files into " + game);
    }

    private static void copyTree(ContentResolver r, Uri tree, String docId, File dest, long[] copied, Progress p)
            throws IOException {
        if (!dest.isDirectory() && !dest.mkdirs()) throw new IOException("cannot create " + dest);
        for (String[] k : children(r, tree, docId)) {
            File out = new File(dest, k[1]);
            if (isDir(k)) copyTree(r, tree, k[0], out, copied, p);
            else if (!skipped(k[1])) copyDoc(r, tree, k[0], out, copied, p);
        }
    }

    private static void copyDoc(ContentResolver r, Uri tree, String docId, File out, long[] copied, Progress p)
            throws IOException {
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        try (InputStream in = r.openInputStream(doc)) {
            if (in == null) throw new IOException("cannot read " + out.getName());
            copy(in, out);
        }
        copied[0] += out.length();
        p.status("Copying game files (" + (copied[0] >> 20) + " MB)\n" + out.getName());
    }

    // ---------------------------------------------------------------------------------------------
    // The port's own files next to the game

    /** Copies the APK's runtime assets (fonts, CK2_3D.ini) into the game folder when this build is new. */
    static void installRuntime(Context c) throws IOException {
        File game = gameDir(c);
        File marker = new File(game, ".runtime-build");
        String build = buildName(c);
        if (marker.isFile() && build.equals(readText(marker).trim()) && new File(binDir(c), "CK2_3D.ini").isFile()) return;
        // Fonts/ next to Bin/ (where the engine looks for its bundled fonts) and Bin/CK2_3D.ini
        copyAssets(c.getAssets(), "runtime", game);
        writeText(marker, build + "\n");
    }

    private static void copyAssets(AssetManager am, String path, File dest) throws IOException {
        String[] list = am.list(path);
        if (list == null || list.length == 0) {
            try (InputStream in = am.open(path)) {
                copy(in, dest);
            }
            return;
        }
        for (String name : list) copyAssets(am, path + "/" + name, new File(dest, name));
    }

    /** The file's text (its last 4 MB), read to its end: the size Android reports for a file another
     *  process is writing can be out of date. */
    static String readText(File f) {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            byte[] b = out.toByteArray();
            int from = Math.max(0, b.length - (4 << 20));
            return new String(b, from, b.length - from, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    static void writeText(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create " + parent);
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Player.ini for this phone: the screen's size, windowed (the Android window is always the whole
     * screen) and the launcher's choices. Other keys the player wrote are kept.
     */
    static void writePlayerIni(Context c, int width, int height, boolean skipIntro) throws IOException {
        File ini = new File(binDir(c), "Player.ini");
        String text = ini.isFile() ? readText(ini) : "";
        text = setIni(text, "Startup", "LogMode", "1");
        text = setIni(text, "Startup", "Verbose", "1");   // step-by-step log while the port is new
        text = setIni(text, "Graphics", "Rasterizer", "sdlgpu");
        text = setIni(text, "Graphics", "BitsPerPixel", "32");
        text = setIni(text, "Graphics", "Width", Integer.toString(width));
        text = setIni(text, "Graphics", "Height", Integer.toString(height));
        text = setIni(text, "Graphics", "FullScreen", "0");
        text = setIni(text, "Window", "Borderless", "0");
        text = setIni(text, "Window", "ClipCursor", "0");
        text = setIni(text, "Game", "SkipOpening", skipIntro ? "1" : "0");
        text = setIni(text, "Game", "UnlockWidescreen", "1");
        text = setIni(text, "Game", "UnlockHighResolution", "1");
        writeText(ini, text);
    }

    /** text with "key = value" in [section] (added when missing). */
    static String setIni(String text, String section, String key, String value) {
        String[] lines = text.isEmpty() ? new String[0] : text.split("\r?\n", -1);
        List<String> out = new ArrayList<>();
        boolean inSection = false, done = false;
        int sectionEnd = -1;
        for (String line : lines) {
            String t = line.trim();
            if (t.startsWith("[") && t.endsWith("]")) {
                if (inSection && !done) sectionEnd = out.size();
                inSection = t.substring(1, t.length() - 1).trim().equalsIgnoreCase(section);
            } else if (inSection && !done) {
                int eq = t.indexOf('=');
                if (eq > 0 && t.substring(0, eq).trim().equalsIgnoreCase(key)) {
                    out.add(key + " = " + value);
                    done = true;
                    continue;
                }
            }
            out.add(line);
        }
        if (!done) {
            if (inSection) {
                // the section is the last one: add before its trailing blank lines
                int at = out.size();
                while (at > 0 && out.get(at - 1).trim().isEmpty()) at--;
                out.add(at, key + " = " + value);
            } else if (sectionEnd >= 0) {
                int at = sectionEnd;
                while (at > 0 && out.get(at - 1).trim().isEmpty()) at--;
                out.add(at, key + " = " + value);
            } else {
                if (!out.isEmpty() && !out.get(out.size() - 1).trim().isEmpty()) out.add("");
                out.add("[" + section + "]");
                out.add(key + " = " + value);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(out.get(i));
        }
        String s = sb.toString();
        return s.endsWith("\n") ? s : s + "\n";
    }

    private GameData() {
    }
}
