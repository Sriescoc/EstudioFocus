package com.estudio.focus.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService

/** Permite leer que cancion esta sonando. Requiere permiso de acceso a notificaciones. */
class MediaListener : NotificationListenerService()

object NowPlaying {

    class Track(val title: String?, val artist: String?, val playing: Boolean)

    fun read(ctx: Context): Track? {
        return try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val component = ComponentName(ctx, MediaListener::class.java)
            val sessions: List<MediaController> = msm.getActiveSessions(component)
            val controller = sessions.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: sessions.firstOrNull() ?: return null
            val meta: MediaMetadata? = controller.metadata
            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (title.isNullOrBlank()) Track(null, null, playing) else Track(title, artist, playing)
        } catch (e: Exception) {
            null
        }
    }

    fun hasAccess(ctx: Context): Boolean = try {
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        msm.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
        true
    } catch (e: Exception) {
        false
    }
}
