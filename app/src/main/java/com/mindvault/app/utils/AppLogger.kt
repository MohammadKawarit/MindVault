package com.mindvault.app.utils

import android.util.Log
import com.mindvault.app.BuildConfig

object AppLogger {

    fun d(tag: String, message: String, tr: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, message, tr)
        }
    }

    fun i(tag: String, message: String, tr: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.i(tag, message, tr)
        }
    }

    fun w(tag: String, message: String, tr: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.w(tag, message, tr)
        }
    }

    fun e(tag: String, message: String, tr: Throwable? = null) {
        Log.e(tag, message, tr) // Always log errors, even in production
    }
}
