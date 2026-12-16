package com.rudnam.morning.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import com.rudnam.morning.R

/** Where each alarm sound is, and a preview of it for choosing one. */
object AlarmSounds {
    /** The phone's own alarm sound (or ringtone, on a phone without one). */
    private fun phone(c: Context): Uri? =
        RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    fun uri(c: Context, sound: String): Uri? {
        val raw = when (sound) {
            "marimba" -> R.raw.alarm_marimba
            "bell" -> R.raw.alarm_bell
            "pulse" -> R.raw.alarm_pulse
            else -> return phone(c) // AlarmSound.PHONE
        }
        return Uri.parse("android.resource://${c.packageName}/$raw")
    }

    /** Plays [sound] as an alarm, looping at [volume], or null if it can't be played. */
    fun play(c: Context, sound: String, volume: Float, looping: Boolean = true): MediaPlayer? {
        val uri = uri(c, sound) ?: return null
        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(c, uri)
                isLooping = looping
                setVolume(volume, volume)
                prepare()
                start()
            }
        }.getOrNull()
    }

    private var preview: MediaPlayer? = null

    /** Loops [sound] as it rings, quieter, until [stopPreview]; replaces any preview playing. */
    fun preview(c: Context, sound: String) {
        stopPreview()
        preview = play(c, sound, PREVIEW_VOLUME)
    }

    fun stopPreview() {
        preview?.let { runCatching { it.stop() }; it.release() }
        preview = null
    }

    private const val PREVIEW_VOLUME = 0.5f
}
