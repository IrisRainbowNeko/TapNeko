package com.local.phoneagent;

import android.view.Surface;

interface IShellService {
    /** Shizuku calls this when the user service is being torn down. */
    void destroy() = 16777114;

    /** Runs `sh -c command` as the shell user; returns "exit=<code>\n<stdout+stderr>". */
    String exec(String command, long timeoutMs) = 1;

    /**
     * Creates the background virtual display rendering into [surface] (replacing any earlier one).
     * Returns "ok:<displayId>" or "error:<message>".
     */
    String createDisplay(in Surface surface, int width, int height, int dpi) = 2;

    /** Releases the virtual display; apps on it are closed. */
    void releaseDisplay() = 3;
    boolean removeTask(int taskId) = 4;  // like swiping it away in recents

    /**
     * Hands Shizuku's [binder] to each app in [packages] through its Shizuku provider, as Shizuku's server does when
     * an app starts. Returns one "package: result" line per app.
     */
    String sendShizukuBinder(IBinder binder, in List<String> packages) = 5;
}
