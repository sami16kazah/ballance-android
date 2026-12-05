package org.libsdl.app;

/**
 * Port diagnostics (not part of SDL): the state of SDL's Android activity and of its game thread, for the log.
 * In SDL's package to read its package-private fields.
 */
public final class SDLDiag {
    public static String state() {
        StringBuilder sb = new StringBuilder();
        sb.append("SDL state ").append(SDLActivity.mCurrentNativeState).append(" -> ").append(SDLActivity.mNextNativeState);
        sb.append(", surface ").append(SDLActivity.mSurface == null ? "none"
                : (SDLActivity.mSurface.mIsSurfaceReady ? "ready" : "not ready"));
        sb.append(", resumed ").append(SDLActivity.mIsResumedCalled).append(", focus ").append(SDLActivity.mHasFocus);
        Thread t = SDLActivity.mSDLThread;
        if (t == null) {
            sb.append(", game thread not started");
        } else {
            sb.append(", game thread ").append(t.getState());
            StackTraceElement[] stack = t.getStackTrace();
            for (int i = 0; i < stack.length && i < 12; i++) sb.append("\n    at ").append(stack[i]);
        }
        return sb.toString();
    }

    private SDLDiag() {
    }
}
