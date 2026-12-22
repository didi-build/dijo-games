package build.didi.dijo.tv.launcher

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.lifecycleScope
import build.didi.dijo.tv.BuildConfig
import build.didi.dijo.tv.DijoHost
import build.didi.dijo.tv.HostService
import build.didi.dijo.tv.HostState
import build.didi.dijo.tv.LanAddress
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.music.LauncherMusic
import build.didi.dijo.tv.core.update.CheckPhase
import build.didi.dijo.tv.core.update.UpdateStatus
import build.didi.dijo.tv.core.update.checkButtonLabel
import build.didi.dijo.tv.music.MediaPlayerMusic
import build.didi.dijo.tv.sound.LocalUiSounds
import build.didi.dijo.tv.sound.PoolUiSounds
import build.didi.dijo.tv.ui.TvActions
import build.didi.dijo.tv.ui.TvApp
import build.didi.dijo.tv.ui.UpdateUi
import build.didi.dijo.tv.ui.preview.LocalNarrator
import build.didi.dijo.tv.voice.SpeechNarrator
import build.didi.dijo.tv.update.AppUpdates
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app's one screen (the home-screen tile): the launcher and every game screen, drawn from
 * the night's state ([DijoHost.hub]) whenever it changes. Music plays throughout, launcher and games (D20).
 * Backing out of the launcher closes the app and stops the server (Home keeps it running).
 */
class NativeLauncherActivity : ComponentActivity() {
    private var music: LauncherMusic? = null
    private var narrator: SpeechNarrator? = null
    private var sounds: PoolUiSounds? = null
    private var resumed = false
    private var musicOn = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        HostService.start(this)
        music = MediaPlayerMusic.create(this)?.let { LauncherMusic(it, lifecycleScope) }
        narrator = runCatching { SpeechNarrator(this) }.getOrNull()
        sounds = runCatching { PoolUiSounds(this) { musicOn } }.getOrNull()
        val firstStart = savedInstanceState == null
        setContent {
            val hub = DijoHost.hub
            val revision by hub.revision.collectAsState()
            var tv by remember { mutableStateOf(TvState.EMPTY) }
            LaunchedEffect(revision) { tv = hub.act { TvState.of(it) } }
            // Reactions expire on the clock, not on a change: refresh while a game is up.
            LaunchedEffect(tv.game != null) { while (tv.game != null) { delay(500); tv = hub.act { TvState.of(it) } } }
            var now by remember { mutableLongStateOf(DijoHost.now()) }
            LaunchedEffect(tv.game != null) { while (tv.game != null) withFrameMillis { now = DijoHost.now() } }
            val library by DijoHost.library.collectAsState()
            var address by remember { mutableStateOf(lanAddress()) }
            LaunchedEffect(Unit) { while (true) { delay(5000); address = lanAddress() } }

            val update by AppUpdates.status.collectAsState()
            var checkPhase by remember { mutableStateOf(CheckPhase.IDLE) }
            var musicState by remember { mutableStateOf(musicOn) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(tv.game != null) { music?.setInGame(tv.game != null) }

            // The music toggle mutes the tutorial voice (D33) and the UI sounds (D34) too.
            CompositionLocalProvider(LocalNarrator provides narrator?.takeIf { musicState }, LocalUiSounds provides sounds) { TvApp(
                tv = tv,
                games = library.playable,
                joinUrl = address?.let { "http://$it/" },
                joinAddress = address,
                now = now,
                musicOn = musicState,
                update = UpdateUi(checkButtonLabel(update, checkPhase), (update as? UpdateStatus.ReadyToInstall)?.version),
                intro = firstStart,
                actions = TvActions(
                    onPlay = { game -> scope.launch { hub.act { it.pickGame(game) } } },
                    onClose = { scope.launch { hub.act { it.closeGame() } } },
                    onPlayAgain = { game -> scope.launch { hub.act { it.closeGame(); it.pickGame(game) } } },
                    onToggleMusic = { musicOn = !musicOn; musicState = musicOn; syncMusic() },
                    onCheckUpdates = {
                        if (checkPhase != CheckPhase.CHECKING) scope.launch {
                            checkPhase = CheckPhase.CHECKING
                            checkPhase = if (AppUpdates.checkAndWait()) CheckPhase.UP_TO_DATE else CheckPhase.FAILED
                            delay(4000)
                            checkPhase = CheckPhase.IDLE
                        }
                    },
                    onInstallUpdate = AppUpdates::install,
                    onVoice = { music?.setUnderVoice(it) },
                ),
            ) }
        }
    }

    private fun lanAddress(): String? = LanAddress.current(this)?.also { HostState.lanIp = it }?.let { "$it:${BuildConfig.HTTP_PORT}" }

    /** Music plays while the app is in front (launcher and games) and it isn't muted. */
    private fun syncMusic() {
        if (resumed && musicOn) music?.onShown() else music?.onHidden()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        HostService.start(this)   // idempotent; brings the server back if something stopped it
        AppUpdates.onAppOpened()
        syncMusic()
    }

    override fun onPause() {
        resumed = false
        syncMusic()
        super.onPause()
    }

    override fun onDestroy() {
        music?.release()
        sounds?.release()
        sounds = null
        music = null
        narrator?.release()
        narrator = null
        if (isFinishing) HostService.stop(this)
        super.onDestroy()
    }
}
