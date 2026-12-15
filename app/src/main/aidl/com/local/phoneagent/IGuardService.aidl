package com.local.phoneagent;

/** See GuardService: keeps chosen apps' processes out of the cached-apps freezer. */
interface IGuardService {
    /** Shizuku calls this when the user service is being torn down. */
    void destroy() = 16777114;

    /** Starts (or retargets) the guard for [packages]. Returns "ok". */
    String start(in List<String> packages) = 1;

    /** Stops guarding; processes already marked stay unfrozen for their lifetime. */
    void stop() = 2;

    /** One line for logs and the eval harness. */
    String status() = 3;
}
