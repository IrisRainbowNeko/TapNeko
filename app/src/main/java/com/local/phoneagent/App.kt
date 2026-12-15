package com.local.phoneagent

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Res.app = this
        FreezeGuard.init(this)
    }
}

/**
 * Localized strings for code that has no Context at hand (agent log lines, errors thrown deep in the
 * network code). UI code should use stringResource / context.getString instead.
 */
object Res {
    lateinit var app: Context

    fun str(@StringRes id: Int, vararg args: Any): String = app.getString(id, *args)

    /** True when the app runs in Chinese (the per-app language or the system language). */
    val zh: Boolean get() = app.resources.configuration.locales[0].language == "zh"
}
