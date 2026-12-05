package io.github.sami16kazah.ballance;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/**
 * Launcher. The game data is not part of the APK: on the first start the player picks their own copy of
 * Ballance, either the archive it came in (the Setup.exe self-extractor, a .rar or a .zip) or an installed
 * or unpacked Ballance folder. The parts the engine reads are copied to
 * Android/data/io.github.sami16kazah.ballance/files/game; the Windows programs are skipped.
 */
public class SetupActivity extends Activity {
    private static final int PICK_ARCHIVE = 1, PICK_FOLDER = 2;
    static final String PREFS = "launcher";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView status;
    private View[] buttons = new View[0];
    private volatile boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (GameData.missing(GameData.gameDir(this)) == null) launcher();
        else importScreen(null);
    }

    private LinearLayout page() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(48, 32, 48, 32);
        TextView title = new TextView(this);
        title.setText("Ballance");
        title.setTextSize(28);
        title.setTextColor(Color.rgb(230, 190, 120));
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(24, 26, 32));
        scroll.addView(root);
        setContentView(scroll);
        return root;
    }

    private TextView text(LinearLayout root, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.rgb(220, 220, 220));
        t.setPadding(0, 12, 0, 12);
        root.addView(t);
        return t;
    }

    private Button button(LinearLayout root, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 12;
        root.addView(b, lp);
        return b;
    }

    private void importScreen(String error) {
        LinearLayout root = page();
        text(root, "The game data is not included in this app. Choose your own copy of Ballance:\n\n"
                + "• the game's archive: the Setup.exe it came as (a self-extracting RAR), or a .rar / .zip "
                + "of the Ballance folder;\n"
                + "• or an installed or unpacked Ballance folder (the one holding base.cmo, \"3D Entities\", "
                + "Sounds and Textures).\n\n"
                + "Copy it to the phone first (for example to Download). About 100 MB are copied into the app; "
                + "the Windows .exe/.dll files are skipped and nothing is run.", 15);
        Button archive = button(root, "Choose Setup.exe / .rar / .zip", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, PICK_ARCHIVE);
        });
        Button folder = button(root, "Choose the Ballance folder", v ->
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER));
        buttons = new View[]{archive, folder};
        status = text(root, error != null ? "Import failed: " + error : "", 14);
        if (error != null) status.setTextColor(Color.rgb(255, 120, 100));
    }

    private void launcher() {
        LinearLayout root = page();
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        text(root, "Touch controls: the stick on the left rolls the ball (and moves through menus), "
                + "OK = Enter, the arrow buttons turn the camera (Shift + Left/Right), the eye lifts the view "
                + "(Space), II = Esc (pause / back), Q skips the tutorial, the keyboard button opens the "
                + "keyboard for highscore names. Android's back button is Esc too.", 14);
        Button play = button(root, "Play", v -> play());
        CheckBox skip = new CheckBox(this);
        skip.setText("Skip the intro (Atari and Ballance logos)");
        skip.setTextColor(Color.rgb(220, 220, 220));
        skip.setChecked(prefs.getBoolean("skipIntro", false));
        skip.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("skipIntro", on).apply());
        root.addView(skip);
        CheckBox pad = new CheckBox(this);
        pad.setText("Show the touch controls (turn off when playing with a gamepad or keyboard)");
        pad.setTextColor(Color.rgb(220, 220, 220));
        pad.setChecked(prefs.getBoolean("touchControls", true));
        pad.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("touchControls", on).apply());
        root.addView(pad);
        Button again = button(root, "Import the game data again", v -> importScreen(null));
        buttons = new View[]{play, again};
        text(root, "Bug reports: the log of the last run is\nAndroid/data/" + getPackageName() + "/files/ballance.log\n"
                + "(the run before it: ballance.prev.log).\nBuild " + GameData.buildName(this), 12);
        status = text(root, "", 14);
        lastRun(root);
    }

    /** How the last game run ended and the end of its log, with a button that copies the whole log. */
    private void lastRun(LinearLayout root) {
        File log = GameData.logFile(this);
        if (!log.isFile()) return;
        String ended = gameExit();
        String text = GameData.readText(log);
        String[] lines = text.split("\n");
        StringBuilder tail = new StringBuilder();
        for (int i = Math.max(0, lines.length - 30); i < lines.length; i++) tail.append(lines[i]).append('\n');
        button(root, "Copy the log (to paste it in a bug report)", v -> {
            android.content.ClipboardManager cb = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            File prev = new File(log.getParentFile(), "ballance.prev.log");
            String all = (ended != null ? ended + "\n" : "") + "=== ballance.log ===\n" + text
                    + (prev.isFile() ? "\n=== ballance.prev.log ===\n" + GameData.readText(prev) : "");
            if (all.length() > 200_000) all = all.substring(all.length() - 200_000);
            cb.setPrimaryClip(android.content.ClipData.newPlainText("ballance.log", all));
            android.widget.Toast.makeText(this, "Log copied", android.widget.Toast.LENGTH_SHORT).show();
        });
        TextView t = text(root, (ended != null ? ended + "\n\n" : "") + "End of the last log:\n" + tail, 10);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
    }

    /** The end of the last game process (":game"), as Android recorded it, or null. */
    private String gameExit() {
        if (android.os.Build.VERSION.SDK_INT < 30) return null;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            for (android.app.ApplicationExitInfo e : am.getHistoricalProcessExitReasons(null, 0, 8)) {
                if (e.getProcessName() == null || !e.getProcessName().endsWith(":game")) continue;
                String[] reasons = {"?", "the game quit (exit code " + e.getStatus() + ")", "killed by signal " + e.getStatus(),
                        "LOW MEMORY", "Java crash", "native crash", "not responding", "?", "?", "excessive resource use",
                        "closed by the user"};
                int r = e.getReason();
                return "Last game run ended " + new java.util.Date(e.getTimestamp()) + ": "
                        + (r >= 0 && r < reasons.length ? reasons[r] : "reason " + r)
                        + (e.getDescription() != null ? " (" + e.getDescription() + ")" : "");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        // back from the game: show how it ended
        if (!busy && GameData.missing(GameData.gameDir(this)) == null) launcher();
    }

    private void play() {
        try {
            GameData.installRuntime(this);
        } catch (Exception e) {
            status.setText("Cannot prepare the game folder: " + e.getMessage());
            return;
        }
        startActivity(new Intent(this, GameActivity.class));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null || busy) return;
        final Uri uri = data.getData();
        final boolean archive = req == PICK_ARCHIVE;
        busy = true;
        for (View b : buttons) b.setEnabled(false);
        status.setTextColor(Color.rgb(220, 220, 220));
        status.setText("Importing...");
        new Thread(() -> {
            String error = null;
            try {
                GameData.Progress p = s -> ui.post(() -> status.setText(s));
                if (archive) GameData.importArchive(this, uri, p);
                else GameData.importFolder(this, uri, p);
                File game = GameData.gameDir(this);
                String missing = GameData.missing(game);
                if (missing != null) throw new Exception("the copy has no " + missing);
                GameData.installRuntime(this);
            } catch (Throwable e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String err = error;
            ui.post(() -> {
                busy = false;
                if (err == null) launcher();
                else importScreen(err);
            });
        }, "import").start();
    }
}
