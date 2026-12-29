package app.morphe.patches.youtube.audiofocus

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.youtube.audiofocus.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val EXTENSION_CLASS = "Lapp/morphe/extension/youtube/audiofocus/IgnoreAudioFocusPatch;"
private const val TRAMPOLINE_NAME = "morphe_ignoreOrRequestAudioFocus"

@Suppress("unused")
val ignoreAudioFocusPatch = bytecodePatch(
    name = "Ignore audio focus",
    description = "Adds a toggleable setting to ignore Android audio focus so YouTube can play alongside audio recording apps like Dolby On.",
    default = true
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    extendWith("extensions/extension.mpe")

    execute {
        // 1. Ignore focus-loss callbacks in PlaybackAudioManager$AudioFocusChangeListener.
        //    Verified: apst.onAudioFocusChange(int) has locals v0..v15, p0=v16, p1=v17;
        //    original instruction 0 overwrites v0 from p0, so using v0 here is verifier-safe.
        val listenerMethod = AudioFocusChangeListenerFingerprint.method
        listenerMethod.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->shouldIgnoreAudioFocus()Z
                move-result v0
                if-eqz v0, :cond_normal_focus
                return-void
            """,
            ExternalLabel("cond_normal_focus", listenerMethod.getInstruction(0))
        )

        // 2. Redirect PlaybackAudioManager's requestAudioFocus call to a private static trampoline
        //    on the same class. This preserves the exact argument registers and move-result register
        //    at the call site (avoiding register clobber / VerifyError when arg == result register).
        val requestMatch = PlaybackAudioFocusRequestFingerprint
        val requestClass = requestMatch.classDef
        val requestMethod = requestMatch.method
        val invokeIndex = requestMatch.instructionMatches[1].index
        val invokeInsn = requestMethod.getInstruction<FiveRegisterInstruction>(invokeIndex)
        val origRef = (invokeInsn as ReferenceInstruction).reference as MethodReference
        val paramTypes = origRef.parameterTypes.map { it.toString() }

        val trampolineMethod = ImmutableMethod(
            requestClass.type,
            TRAMPOLINE_NAME,
            paramTypes.map { ImmutableMethodParameter(it, null, null) },
            origRef.returnType,
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(3, emptyList(), null, null)
        ).toMutable()

        trampolineMethod.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->shouldIgnoreAudioFocus()Z
                move-result v0
                if-eqz v0, :cond_call_orig
                const/4 v0, 0x1
                return v0
                :cond_call_orig
                invoke-static {p0, p1}, ${origRef.definingClass}->${origRef.name}(${paramTypes.joinToString("")})${origRef.returnType}
                move-result v0
                return v0
            """
        )
        requestClass.methods.add(trampolineMethod)

        val trampolineRef = ImmutableMethodReference(
            requestClass.type,
            TRAMPOLINE_NAME,
            origRef.parameterTypes,
            origRef.returnType
        )
        requestMethod.replaceInstruction(
            invokeIndex,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                invokeInsn.registerCount,
                invokeInsn.registerC,
                invokeInsn.registerD,
                invokeInsn.registerE,
                invokeInsn.registerF,
                invokeInsn.registerG,
                trampolineRef
            )
        )

        // 3. Inject a toggleable SwitchPreference into Morphe's YouTube settings screen when available.
        //    Inserted immediately after super.initialize() so p0 is guaranteed to be 'this'
        //    (not reused for a caught Exception) and getPreferenceScreen() is already inflated.
        val fragmentMethod = YouTubePreferenceFragmentInitializeFingerprint.methodOrNull
        if (fragmentMethod != null) {
            val superIndex = fragmentMethod.instructions.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            if (superIndex >= 0) {
                fragmentMethod.addInstructions(
                    superIndex + 1,
                    """
                        invoke-static {p0}, $EXTENSION_CLASS->injectPreference(Landroid/preference/PreferenceFragment;)V
                    """
                )
            }
        }
    }
}
