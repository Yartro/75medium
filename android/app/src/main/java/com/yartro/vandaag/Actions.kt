package com.yartro.vandaag

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback

class SpotifyAction : ActionCallback {
    companion object { val CMD = ActionParameters.Key<String>("cmd") }
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.spotifyCommand(context, parameters[CMD] ?: return)
    }
}

class ToggleTaskAction : ActionCallback {
    companion object { val KEY = ActionParameters.Key<String>("key") }
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.toggleTask(context, parameters[KEY] ?: return)
    }
}

class AddWaterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.addWater(context)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.refreshAll(context, force = true)
    }
}
