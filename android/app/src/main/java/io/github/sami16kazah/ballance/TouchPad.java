package io.github.sami16kazah.ballance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import org.libsdl.app.SDLActivity;

/**
 * Touch controls for Ballance, which is played with the keyboard. They sit in the bars beside the game's
 * 4:3 picture on a wide phone screen.
 * <ul>
 * <li>Left: a stick (it follows the finger) = the arrow keys, eight directions: roll the ball, move in menus.</li>
 * <li>Right: OK = Enter; the two curved arrows turn the camera (Shift + Left / Right); VIEW lifts the camera
 * while held (Space).</li>
 * <li>Top: II = Esc (pause / back), Q = skip the tutorial, ABC = Android's keyboard (highscore names).</li>
 * </ul>
 * Keys are held at least {@link #MIN_HOLD_MS}: some of the game's menu scripts miss shorter presses.
 */
final class TouchPad extends View {
    static final long MIN_HOLD_MS = 120;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------------------------------------
    // Keys: several controls may hold one key (the stick and a camera turn both use Left)

    private static final SparseIntArray holders = new SparseIntArray();
    private static final SparseArray<Long> downAt = new SparseArray<>();

    static void keyDown(int code) {
        int n = holders.get(code, 0);
        holders.put(code, n + 1);
        if (n == 0) {
            downAt.put(code, SystemClock.uptimeMillis());
            GameActivity.sendKeyDown(code);
        }
    }

    static void keyUp(int code) {
        int n = holders.get(code, 0);
        if (n <= 0) return;
        holders.put(code, n - 1);
        if (n > 1) return;
        Long t = downAt.get(code);
        long wait = t == null ? 0 : MIN_HOLD_MS - (SystemClock.uptimeMillis() - t);
        if (wait <= 0) GameActivity.sendKeyUp(code);
        else ui.postDelayed(() -> {
            if (holders.get(code, 0) == 0) GameActivity.sendKeyUp(code);
        }, wait);
    }

    /** Lets go of every key (the activity pauses). */
    void releaseAll() {
        for (int i = 0; i < holders.size(); i++)
            if (holders.valueAt(i) > 0) GameActivity.sendKeyUp(holders.keyAt(i));
        holders.clear();
        for (int i = 0; i < touches.size(); i++) touches.valueAt(i).target = NONE;
        touches.clear();
        stickKeys = 0;
        stickSent = 0;
        sector = -1;
        stickActive = false;
        knobX = baseX = restX;
        knobY = baseY = restY;
        for (Button b : buttons) b.pressed = false;
        invalidate();
    }

    // ---------------------------------------------------------------------------------------------
    // Layout

    private static final int NONE = -1, STICK = -2;
    private static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8;

    private static final class Button {
        final String label;
        final int key;          // Android key code sent while held, or 0
        final int action;       // CAM_LEFT / CAM_RIGHT / KEYBOARD, or 0
        float x, y, r;
        boolean pressed;

        Button(String label, int key, int action) {
            this.label = label;
            this.key = key;
            this.action = action;
        }
    }

    private static final int CAM_LEFT = 1, CAM_RIGHT = 2, KEYBOARD = 3;
    private final Button ok = new Button("OK", KeyEvent.KEYCODE_ENTER, 0);
    private final Button lift = new Button("VIEW", KeyEvent.KEYCODE_SPACE, 0);
    private final Button camLeft = new Button("", 0, CAM_LEFT);
    private final Button camRight = new Button("", 0, CAM_RIGHT);
    private final Button pause = new Button("II", KeyEvent.KEYCODE_ESCAPE, 0);
    private final Button skip = new Button("Q", KeyEvent.KEYCODE_Q, 0);
    private final Button keyboard = new Button("ABC", 0, KEYBOARD);
    private final Button[] buttons = {ok, lift, camLeft, camRight, pause, skip, keyboard};

    private float restX, restY, stickR;     // the stick when nobody holds it
    private float baseX, baseY, knobX, knobY;
    private boolean stickActive;
    private int stickKeys;                   // UP/DOWN/LEFT/RIGHT the stick wants
    private int sector = -1;                 // 0..7 counter-clockwise from right, -1 centred

    private static final class Touch {
        int target = NONE;
    }

    private final SparseArray<Touch> touches = new SparseArray<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean keyboardShown;

    TouchPad(Context c) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setHapticFeedbackEnabled(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float u = h / 11f;
        float bar = Math.max(0f, (w - h * 4f / 3f) / 2f);   // beside the game's 4:3 picture
        float lx = Math.max(bar / 2f, 2.4f * u), rx = w - Math.max(bar / 2f, 2.4f * u);
        stickR = 1.9f * u;
        restX = lx;
        restY = h - 2.9f * u;
        baseX = knobX = restX;
        baseY = knobY = restY;
        place(ok, rx, h - 1.7f * u, 1.05f * u);
        place(lift, rx, h - 4.2f * u, 0.9f * u);
        place(camLeft, rx - 1.1f * u, h - 6.4f * u, 0.9f * u);
        place(camRight, rx + 1.1f * u, h - 6.4f * u, 0.9f * u);
        place(pause, w - 0.9f * u, 0.9f * u, 0.62f * u);
        place(skip, 0.9f * u, 0.9f * u, 0.62f * u);
        place(keyboard, 2.4f * u, 0.9f * u, 0.62f * u);
        stroke.setStrokeWidth(Math.max(2f, u * 0.045f));
    }

    private static void place(Button b, float x, float y, float r) {
        b.x = x;
        b.y = y;
        b.r = r;
    }

    // ---------------------------------------------------------------------------------------------
    // Touches

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                Touch t = new Touch();
                touches.put(e.getPointerId(i), t);
                begin(t, e.getX(i), e.getY(i));
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    Touch t = touches.get(e.getPointerId(i));
                    if (t != null && t.target == STICK) moveStick(e.getX(i), e.getY(i));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                int i = e.getActionIndex();
                Touch t = touches.get(e.getPointerId(i));
                if (t != null) end(t);
                touches.remove(e.getPointerId(i));
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < touches.size(); i++) end(touches.valueAt(i));
                touches.clear();
                break;
            default:
                break;
        }
        invalidate();
        // every touch stays here: the game takes no touch input (and a lost first finger would take the
        // rest of the gesture away from the controls)
        return true;
    }

    private void begin(Touch t, float x, float y) {
        Button hit = null;
        float best = Float.MAX_VALUE;
        for (Button b : buttons) {
            float d = (float) Math.hypot(x - b.x, y - b.y);
            if (d < b.r * 1.25f && d < best) {
                best = d;
                hit = b;
            }
        }
        if (hit != null) {
            t.target = indexOf(hit);
            press(hit);
            return;
        }
        if (x < getWidth() * 0.45f && !stickActive) {
            t.target = STICK;
            stickActive = true;
            // the drawn stick, or a new one where the finger landed
            if (Math.hypot(x - restX, y - restY) < stickR * 1.3f) {
                baseX = restX;
                baseY = restY;
            } else {
                baseX = Math.max(stickR, Math.min(getWidth() - stickR, x));
                baseY = Math.max(stickR, Math.min(getHeight() - stickR, y));
            }
            moveStick(x, y);
        }
    }

    private int indexOf(Button b) {
        for (int i = 0; i < buttons.length; i++) if (buttons[i] == b) return i;
        return NONE;
    }

    private void end(Touch t) {
        if (t.target == STICK) {
            stickActive = false;
            sector = -1;
            setStickKeys(0);
            knobX = baseX = restX;
            knobY = baseY = restY;
        } else if (t.target >= 0) {
            release(buttons[t.target]);
        }
        t.target = NONE;
    }

    private void moveStick(float x, float y) {
        float dx = x - baseX, dy = y - baseY;
        float d = (float) Math.hypot(dx, dy);
        float k = d > stickR ? stickR / d : 1f;
        knobX = baseX + dx * k;
        knobY = baseY + dy * k;
        if (d < stickR * 0.28f) {
            sector = -1;
        } else {
            double angle = Math.toDegrees(Math.atan2(-dy, dx));   // counter-clockwise from right
            if (angle < 0) angle += 360;
            // stay in the current direction until the finger is clearly in the next one
            boolean keep = false;
            if (sector >= 0) {
                double diff = Math.abs(((angle - sector * 45 + 540) % 360) - 180);
                keep = diff < 22.5 + 8;
            }
            if (!keep) sector = (int) Math.round(angle / 45.0) % 8;
        }
        int[] keysBySector = {RIGHT, UP | RIGHT, UP, UP | LEFT, LEFT, DOWN | LEFT, DOWN, DOWN | RIGHT};
        setStickKeys(sector < 0 ? 0 : keysBySector[sector]);
    }

    private static final int[] DIRS = {UP, DOWN, LEFT, RIGHT};
    private static final int[] DIR_KEYS = {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT};
    private int stickSent;          // the directions the stick holds now
    private boolean turning;        // a camera turn is playing: the stick waits

    private void setStickKeys(int keys) {
        stickKeys = keys;
        applyStick();
    }

    private void applyStick() {
        int want = turning ? 0 : stickKeys;
        for (int i = 0; i < DIRS.length; i++) {
            boolean had = (stickSent & DIRS[i]) != 0, has = (want & DIRS[i]) != 0;
            if (has && !had) keyDown(DIR_KEYS[i]);
            else if (!has && had) keyUp(DIR_KEYS[i]);
        }
        stickSent = want;
    }

    // ---------------------------------------------------------------------------------------------
    // Buttons

    private void press(Button b) {
        b.pressed = true;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (b.key != 0) keyDown(b.key);
        else if (b.action == CAM_LEFT || b.action == CAM_RIGHT) turnCamera(b.action == CAM_LEFT);
        else if (b.action == KEYBOARD) toggleKeyboard();
    }

    private void release(Button b) {
        b.pressed = false;
        if (b.key != 0) keyUp(b.key);
    }

    /** Ballance turns the camera by 90 degrees on Shift + Left / Right. The stick's arrows let go meanwhile. */
    private void turnCamera(boolean left) {
        if (turning) return;
        turning = true;
        applyStick();
        final int arrow = left ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        ui.postDelayed(() -> keyDown(KeyEvent.KEYCODE_SHIFT_LEFT), MIN_HOLD_MS + 10);
        ui.postDelayed(() -> keyDown(arrow), MIN_HOLD_MS + 60);
        ui.postDelayed(() -> keyUp(arrow), MIN_HOLD_MS + 260);
        ui.postDelayed(() -> keyUp(KeyEvent.KEYCODE_SHIFT_LEFT), MIN_HOLD_MS + 320);
        ui.postDelayed(() -> {
            turning = false;
            applyStick();
        }, 2 * MIN_HOLD_MS + 340);
    }

    private void toggleKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (!keyboardShown) {
            // SDL's hidden text field: the keyboard's letters reach the game as key presses
            SDLActivity.showTextInput(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0, 0, 1, 1);
            keyboardShown = true;
        } else {
            if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
            keyboardShown = false;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Drawing

    @Override
    protected void onDraw(Canvas c) {
        // the stick
        fill.setColor(Color.argb(55, 255, 255, 255));
        stroke.setColor(Color.argb(130, 255, 255, 255));
        c.drawCircle(baseX, baseY, stickR, fill);
        c.drawCircle(baseX, baseY, stickR, stroke);
        for (int i = 0; i < 4; i++) {
            // direction marks
            double a = Math.toRadians(90 * i);
            float mx = baseX + (float) Math.cos(a) * stickR * 0.8f, my = baseY - (float) Math.sin(a) * stickR * 0.8f;
            triangle(c, mx, my, stickR * 0.11f, a, Color.argb(120, 255, 255, 255));
        }
        fill.setColor(stickActive ? Color.argb(170, 255, 220, 150) : Color.argb(110, 255, 255, 255));
        c.drawCircle(knobX, knobY, stickR * 0.42f, fill);

        for (Button b : buttons) {
            fill.setColor(b.pressed ? Color.argb(160, 255, 220, 150) : Color.argb(60, 255, 255, 255));
            stroke.setColor(Color.argb(150, 255, 255, 255));
            c.drawCircle(b.x, b.y, b.r, fill);
            c.drawCircle(b.x, b.y, b.r, stroke);
            if (b.action == CAM_LEFT || b.action == CAM_RIGHT) {
                curvedArrow(c, b, b.action == CAM_LEFT);
            } else {
                text.setColor(Color.argb(220, 255, 255, 255));
                text.setTextSize(b.r * (b.label.length() > 2 ? 0.48f : 0.62f));
                if (b == lift) {
                    triangle(c, b.x, b.y - b.r * 0.38f, b.r * 0.2f, Math.PI / 2, Color.argb(220, 255, 255, 255));
                    c.drawText(b.label, b.x, b.y + b.r * 0.38f, text);
                } else {
                    c.drawText(b.label, b.x, b.y - (text.descent() + text.ascent()) / 2, text);
                }
            }
        }
    }

    private final Path path = new Path();
    private final RectF arc = new RectF();

    /** A filled triangle pointing in direction a (radians, counter-clockwise from right). */
    private void triangle(Canvas c, float x, float y, float s, double a, int color) {
        path.reset();
        path.moveTo(x + (float) Math.cos(a) * s, y - (float) Math.sin(a) * s);
        path.lineTo(x + (float) Math.cos(a + 2.4) * s, y - (float) Math.sin(a + 2.4) * s);
        path.lineTo(x + (float) Math.cos(a - 2.4) * s, y - (float) Math.sin(a - 2.4) * s);
        path.close();
        fill.setColor(color);
        c.drawPath(path, fill);
    }

    private final Paint arrowLine = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The camera-turn symbol: the upper half of a circle with an arrowhead at its left end (turn left,
     *  like U+21B6) or its right end (turn right, U+21B7). */
    private void curvedArrow(Canvas c, Button b, boolean left) {
        float r = b.r * 0.48f;
        float cy = b.y + r * 0.25f;
        arc.set(b.x - r, cy - r, b.x + r, cy + r);
        arrowLine.setStyle(Paint.Style.STROKE);
        arrowLine.setStrokeWidth(b.r * 0.12f);
        arrowLine.setColor(Color.argb(220, 255, 255, 255));
        c.drawArc(arc, 200, 140, false, arrowLine);      // screen angles: clockwise from 3 o'clock
        double end = Math.toRadians(left ? 200 : 340);
        float ex = b.x + (float) Math.cos(end) * r, ey = cy + (float) Math.sin(end) * r;
        // along the arc, away from it: counter-clockwise at the left end, clockwise at the right end
        double screen = left ? end - Math.PI / 2 : end + Math.PI / 2;
        triangle(c, ex, ey, b.r * 0.24f, -screen, Color.argb(220, 255, 255, 255));
    }
}
