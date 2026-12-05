package io.github.sami16kazah.ballance;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.system.Os;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.ViewGroup;

import org.libsdl.app.SDLActivity;

import java.io.File;

/**
 * Runs Ballanced (libmain.so: the Ballance player and the NeMo2 engine) through SDL3. Ballance is played
 * with the keyboard only, so {@link TouchPad} lays keys over the picture: the stick sends the arrow keys,
 * the buttons Enter, Esc, Space, Shift + Left/Right and Q.
 */
public class GameActivity extends SDLActivity {
    /** Working directory = the game's Bin folder; the engine's output goes to the log file (crash backtraces too). */
    private static native boolean nativeSetGameDir(String dir, String log);
    /** A line in the game's log. */
    private static native void nativeLog(String line);

    static void log(String line) {
        try {
            nativeLog(line);
        } catch (Throwable ignored) {
        }
    }

    private TouchPad pad;

    @Override
    protected String[] getLibraries() {
        return new String[]{"SDL3", "main"};
    }

    @Override
    protected String[] getArguments() {
        File bin = GameData.binDir(this);
        return new String[]{"--log", new File(bin, "Player.log").getAbsolutePath()};
    }

    /** The screen in landscape, in pixels. */
    private int[] screenSize() {
        DisplayMetrics m = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        return new int[]{Math.max(m.widthPixels, m.heightPixels), Math.min(m.widthPixels, m.heightPixels)};
    }

    @Override
    protected void onCreate(Bundle state) {
        SharedPreferences prefs = getSharedPreferences(SetupActivity.PREFS, MODE_PRIVATE);
        File bin = GameData.binDir(this);
        try {
            // the player's runtime base (Player.ini, CK2_3D.ini, Fonts); the game data is one folder up
            Os.setenv("BALLANCE_BASE", bin.getAbsolutePath() + "/", true);
            // NeMo2's per-user settings stay inside the app's files
            Os.setenv("BALLANCE_USER_CONFIG_HOME", new File(getExternalFilesDir(null), "config").getAbsolutePath(), true);
            Os.setenv("HOME", getFilesDir().getAbsolutePath(), true);
            // the renderer's compiled-shader cache (by default next to the engine library, read-only in an APK)
            File jitCache = new File(getCacheDir(), "CKSdlGpuCache");
            //noinspection ResultOfMethodCallIgnored
            jitCache.mkdirs();
            Os.setenv("CKRE_SDL_GPU_FF_JIT_CACHE", jitCache.getAbsolutePath(), true);
            // landscape only (SDL would otherwise allow any orientation for a resizable window)
            Os.setenv("SDL_ORIENTATIONS", "LandscapeLeft LandscapeRight", true);
            // touches are not mouse clicks: Ballance's menus are keyboard only (the touch pad sends keys)
            Os.setenv("SDL_TOUCH_MOUSE_EVENTS", "0", true);
            int[] size = screenSize();
            GameData.writePlayerIni(this, size[0], size[1], prefs.getBoolean("skipIntro", false));
        } catch (Exception ignored) {
        }
        super.onCreate(state);
        if (mBrokenLibraries || mLayout == null) return;
        nativeSetGameDir(bin.getAbsolutePath(), GameData.logFile(this).getAbsolutePath());
        logStart();
        for (long ms : new long[]{3000, 8000, 15000})
            ui.postDelayed(() -> log("[android] after " + ms / 1000 + " s: " + org.libsdl.app.SDLDiag.state()), ms);
        ui.postDelayed(this::dumpLogcat, 16000);
        if (prefs.getBoolean("touchControls", true)) {
            pad = new TouchPad(this);
            mLayout.addView(pad, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /** The build, the phone and how the previous run ended (Android ends a game that outgrows memory
     *  without a crash report; the next start can still name it). */
    private void logStart() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mem);
            int[] size = screenSize();
            log("[android] build " + GameData.buildName(this) + ", Android " + android.os.Build.VERSION.RELEASE
                    + ", " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", RAM " + (mem.totalMem >> 20)
                    + " MB (" + (mem.availMem >> 20) + " MB free), screen " + size[0] + "x" + size[1]);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                java.util.List<android.app.ApplicationExitInfo> exits = am.getHistoricalProcessExitReasons(null, 0, 1);
                if (!exits.isEmpty()) {
                    android.app.ApplicationExitInfo e = exits.get(0);
                    log("[android] previous run ended " + new java.util.Date(e.getTimestamp()) + ": "
                            + exitReason(e.getReason()) + (e.getReason() == 2 ? " " + e.getStatus() : "")
                            + (e.getDescription() != null ? " (" + e.getDescription() + ")" : "")
                            + ", memory then " + (e.getPss() >> 10) + " MB PSS");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String exitReason(int reason) {
        switch (reason) {
            case 1: return "the game quit";
            case 2: return "killed by a signal";
            case 3: return "LOW MEMORY (Android ended it)";
            case 4: return "Java crash";
            case 5: return "native crash";
            case 6: return "not responding";
            case 9: return "excessive resource use";
            case 10: return "closed by the user";
            default: return "reason " + reason;
        }
    }

    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Android's log of this process (SDL's Java messages, system errors) into the game's log. */
    private void dumpLogcat() {
        new Thread(() -> {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "threadtime",
                        "--pid=" + android.os.Process.myPid()});
                java.util.ArrayDeque<String> lines = new java.util.ArrayDeque<>();
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        lines.add(line);
                        if (lines.size() > 250) lines.removeFirst();
                    }
                }
                log("[android] logcat of this process (last " + lines.size() + " lines):");
                for (String line : lines) log("[logcat] " + line);
            } catch (Throwable e) {
                log("[android] logcat failed: " + e);
            }
        }, "logcat-dump").start();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        log("[android] window focus " + hasFocus);
        super.onWindowFocusChanged(hasFocus);
    }

    @Override
    protected void onResume() {
        log("[android] resume");
        super.onResume();
    }

    @Override
    public void onTrimMemory(int level) {
        log("[android] memory pressure (onTrimMemory " + level + ")");
        super.onTrimMemory(level);
    }

    /** Android's back button is Esc (pause menu / back in the menus). */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) TouchPad.keyDown(KeyEvent.KEYCODE_ESCAPE);
            else if (event.getAction() == KeyEvent.ACTION_UP) TouchPad.keyUp(KeyEvent.KEYCODE_ESCAPE);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onPause() {
        log("[android] pause");
        if (pad != null) pad.releaseAll();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // the engine's globals are not made for a second start in one process: the game runs in its own
        // process (":game"), which ends with it, and the next Play starts clean
        if (isFinishing()) System.exit(0);
    }

    static void sendKeyDown(int code) {
        onNativeKeyDown(code);
    }

    static void sendKeyUp(int code) {
        onNativeKeyUp(code);
    }
}
