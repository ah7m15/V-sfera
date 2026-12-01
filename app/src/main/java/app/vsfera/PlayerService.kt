package app.vsfera

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.*

/** Фоновое воспроизведение локальных файлов через foreground service. */
class PlayerService : Service() {
    private var player: MediaPlayer? = null
    private var tracks = listOf<Uri>()
    private var index = 0
    private var prepared = false
    private var wantPlay = false
    private var errors = 0
    private var titles = listOf<String>()
    private lateinit var session: MediaSession

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { if (it < 0) pause() }
            .build()
    }
    // Пауза при отключении наушников
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = pause()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("music", "Музыка", NotificationManager.IMPORTANCE_LOW))
        registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        // Кнопки гарнитуры и экрана блокировки
        session = MediaSession(this, "vsfera")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onSkipToNext() = next()
            override fun onSkipToPrevious() = previous()
            override fun onStop() { quit() }
        })
        session.isActive = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PLAY -> {
                val clip = intent.clipData ?: return quit()
                tracks = (0 until clip.itemCount).map { clip.getItemAt(it).uri }
                titles = intent.getStringArrayListExtra(TITLES) ?: emptyList<String>()
                index = intent.getIntExtra(START, 0).coerceIn(0, tracks.size - 1)
                errors = 0
                show()
                load()
            }
            TOGGLE -> if (wantPlay) pause() else resume()
            NEXT -> next()
            PREV -> previous()
            else -> return quit()
        }
        return START_NOT_STICKY
    }

    private fun load() {
        player?.release()
        prepared = false
        wantPlay = true
        show()
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(attrs)
        // Не даёт процессору уснуть, пока идёт воспроизведение
        p.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
        p.setOnPreparedListener { prepared = true; errors = 0; if (wantPlay) resume() }
        p.setOnCompletionListener { next() }
        p.setOnErrorListener { _, _, _ -> skipBroken(); true }
        try {
            p.setDataSource(this, tracks[index])
            p.prepareAsync()
        } catch (e: Exception) {
            Handler(Looper.getMainLooper()).post { if (player === p) skipBroken() }
        }
    }

    private fun skipBroken() {
        if (++errors >= tracks.size) quit() else next()
    }

    private fun next() {
        if (tracks.isEmpty()) { quit(); return }
        index = (index + 1) % tracks.size
        load()
    }

    private fun previous() {
        if (tracks.isEmpty()) { quit(); return }
        index = (index - 1 + tracks.size) % tracks.size
        load()
    }

    private fun resume() {
        if (tracks.isEmpty()) { quit(); return }
        wantPlay = true
        if (prepared) {
            if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) player?.start()
            else wantPlay = false
        }
        show()
    }

    private fun pause() {
        wantPlay = false
        if (prepared) player?.pause()
        if (tracks.isNotEmpty()) show()
    }

    private fun show() {
        val title = titles.getOrNull(index) ?: "Трек ${index + 1}"
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(if (wantPlay) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
            .build())
        publish(title, wantPlay)
        fun action(label: String, name: String) = Notification.Action.Builder(null, label,
            PendingIntent.getService(this, 0, Intent(this, PlayerService::class.java).setAction(name),
                PendingIntent.FLAG_IMMUTABLE)).build()
        val n = Notification.Builder(this, "music")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText("Трек ${index + 1} из ${tracks.size}")
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action("Назад", PREV))
            .addAction(action(if (wantPlay) "Пауза" else "Играть", TOGGLE))
            .addAction(action("Дальше", NEXT))
            .addAction(action("Стоп", STOP))
            .setStyle(Notification.MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(0, 1, 2))
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, n)
    }

    private fun quit(): Int {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        player?.release()
        player = null
        session.release()
        publish(null, false)
        audio.abandonAudioFocusRequest(focus)
        unregisterReceiver(noisy)
        super.onDestroy()
    }

    companion object {
        var current: String? = null
            private set
        var playing = false
            private set
        var listener: (() -> Unit)? = null

        private fun publish(title: String?, isPlaying: Boolean) {
            current = title
            playing = isPlaying
            listener?.invoke()
        }

        const val PREV = "app.vsfera.PREV"
        const val TITLES = "titles"
        const val START = "start"
        const val PLAY = "app.vsfera.PLAY"
        const val TOGGLE = "app.vsfera.TOGGLE"
        const val NEXT = "app.vsfera.NEXT"
        const val STOP = "app.vsfera.STOP"
    }
}
