package app.morphe.patches.youtube.audiofocus

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode

/**
 * Matches PlaybackAudioManager$AudioFocusChangeListener.onAudioFocusChange(int).
 */
object AudioFocusChangeListenerFingerprint : Fingerprint(
    name = "onAudioFocusChange",
    returnType = "V",
    parameters = listOf("I"),
    filters = listOf(
        string("AudioFocus loss; Will %s; shouldResumeOnAudioFocusGain=%b")
    )
)

/**
 * Matches the runnable that requests audio focus via AudioManagerCompat (dri.a).
 */
object PlaybackAudioFocusRequestFingerprint : Fingerprint(
    name = "run",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        string("AudioFocus Requested"),
        methodCall(
            opcode = Opcode.INVOKE_STATIC,
            returnType = "I",
            parameters = listOf("Landroid/media/AudioManager;", "L")
        ),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        string("AudioFocus Granted"),
        string("AudioFocus DENIED")
    )
)

/**
 * Matches Morphe's YouTubePreferenceFragment.initialize() when present in the APK.
 */
object YouTubePreferenceFragmentInitializeFingerprint : Fingerprint(
    definingClass = "Lapp/morphe/extension/youtube/settings/preference/YouTubePreferenceFragment;",
    name = "initialize",
    returnType = "V",
    parameters = emptyList()
)
