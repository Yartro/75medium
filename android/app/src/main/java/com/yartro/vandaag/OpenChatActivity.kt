package com.yartro.vandaag

import android.app.Activity
import android.app.ActivityOptions
import android.os.Build
import android.os.Bundle

/**
 * Onzichtbaar tussenscherm: opent het juiste WhatsApp-gesprek via de tik-actie van de melding.
 * Nodig omdat een widget zo'n PendingIntent niet zelf mag starten.
 */
class OpenChatActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = intent.getStringExtra(EXTRA_KEY)
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: "com.whatsapp"
        val pi = key?.let { ListenerService.CONTENT_INTENTS[it] }
        val opened = pi != null && runCatching {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) {
                opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            pi.send(this, 0, null, null, null, null, opts.toBundle())
        }.isSuccess
        if (!opened) packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_KEY = "key"
        const val EXTRA_PKG = "pkg"
    }
}
