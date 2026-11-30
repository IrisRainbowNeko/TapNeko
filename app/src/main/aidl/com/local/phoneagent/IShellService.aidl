package com.local.phoneagent;

interface IShellService {
    /** Shizuku calls this when the user service is being torn down. */
    void destroy() = 16777114;

    /** Runs `sh -c command` as the shell user; returns "exit=<code>\n<stdout+stderr>". */
    String exec(String command, long timeoutMs) = 1;
}
