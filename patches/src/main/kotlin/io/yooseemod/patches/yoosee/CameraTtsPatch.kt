package io.yooseemod.patches.yoosee

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import io.yooseemod.patches.shared.Constants.COMPATIBILITY_YOOSEE

private const val TTS_CLASS = "Lio/yooseemod/extension/CameraTts;"

@Suppress("unused")
val cameraTtsPatch = patch(
    name = "Yoosee Text-to-Speech Talk",
    description = "Adds a button to the camera live view that speaks typed text through the camera speaker, using the phone's text-to-speech voices.",
    default = true
) {
    compatibleWith(COMPATIBILITY_YOOSEE)

    dependsOn(yooseeModSettingsPatch)

    execute {
        MonitorViewFragmentOnResumeFingerprint.method.addInstructions(
            0,
            "invoke-static { p0 }, $TTS_CLASS->onMonitorResumed(Ljava/lang/Object;)V"
        )

        listOf(
            IntercomMicLoopFingerprint,
            P2pMicLoopFingerprint,
            LegacyMicBufferFingerprint,
            LegacyMicLoopFingerprint
        ).forEach { fingerprint ->
            val method = fingerprint.method
            val (index, read) = method.implementation!!.instructions.withIndex().single {
                (it.value as? ReferenceInstruction)?.reference.toString() ==
                    "Landroid/media/AudioRecord;->read([BII)I"
            }
            read as FiveRegisterInstruction
            method.replaceInstruction(
                index,
                "invoke-static { v${read.registerC}, v${read.registerD}, v${read.registerE}, v${read.registerF} }, " +
                    "$TTS_CLASS->readMic(Landroid/media/AudioRecord;[BII)I"
            )
        }

        // Android 11+ hides TTS engines from apps that do not declare this query.
        resourceXml("AndroidManifest.xml").use { manifest ->
            val queries = manifest.elements("queries").firstOrNull()
                ?: manifest.elements("manifest").first().appendChild("queries")
            queries.appendChild("intent").appendChild("action") {
                setAttribute("android:name", "android.intent.action.TTS_SERVICE")
            }
        }
    }
}
