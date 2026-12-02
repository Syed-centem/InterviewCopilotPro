package com.interviewcopilot.core.audio

import android.content.Intent
import android.media.projection.MediaProjection
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaProjectionTokenStore @Inject constructor() {

    @Volatile
    var resultCode: Int? = null
        private set

    @Volatile
    var resultData: Intent? = null
        private set

    @Volatile
    var activeProjection: MediaProjection? = null

    fun saveConsent(code: Int, data: Intent?) {
        resultCode = code
        resultData = data
    }

    fun hasConsent(): Boolean = resultCode != null && resultData != null

    fun clear() {
        runCatching { activeProjection?.stop() }
        activeProjection = null
        resultCode = null
        resultData = null
    }
}
