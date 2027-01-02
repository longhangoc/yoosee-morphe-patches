package io.yooseemod.patches.yoosee

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import io.yooseemod.patches.shared.Constants.COMPATIBILITY_YOOSEE

private const val TTS_CLASS = "Lio/yooseemod/extension/CameraTts;"

@Suppress("unused")
val cameraTtsPatch = patch(
    name = "Yoosee Text-to-Speech Talk",
    description = "Adds a function next to Talk in the camera live view that speaks typed text through the camera speaker, using the phone's text-to-speech voices.",
    default = true
) {
    compatibleWith(COMPATIBILITY_YOOSEE)

    dependsOn(yooseeModSettingsPatch)

    execute {
        MonitorViewFragmentOnResumeFingerprint.method.addInstructions(
            0,
            "invoke-static { p0 }, $TTS_CLASS->onMonitorResumed(Ljava/lang/Object;)V"
        )

        val itemsMethod = InitMonitorFunctionItemsFingerprint.method
        val (returnIndex, returnItems) = itemsMethod.implementation!!.instructions.withIndex()
            .single { it.value.opcode == Opcode.RETURN_OBJECT }
        val itemsRegister = (returnItems as OneRegisterInstruction).registerA
        itemsMethod.addInstructions(
            returnIndex,
            """
                move/from16 v0, p2
                invoke-static { v$itemsRegister, v0 }, $TTS_CLASS->addFunctionItem(Ljava/util/List;Z)V
            """
        )

        ClickFunctionItemFingerprint.method.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p1 }, $TTS_CLASS->onFunctionClick(Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :not_tts
                return-void
                :not_tts
                nop
            """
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

        // The native libraries of ONNX Runtime are in the downloaded voice pack, where Android does not look for them.
        mutableClassDefBy("Lai/onnxruntime/OnnxRuntime;").methods.forEach { method ->
            method.implementation?.instructions?.withIndex()?.filter {
                (it.value as? ReferenceInstruction)?.reference.toString() ==
                    "Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V"
            }?.forEach { (index, load) ->
                method.replaceInstruction(
                    index,
                    "invoke-static { v${(load as FiveRegisterInstruction).registerC} }, " +
                        "Lio/yooseemod/extension/VieNeu;->loadLibrary(Ljava/lang/String;)V"
                )
            }
        }

        // Solid speech bubble with a "T", in the size and colour of the app's other function icons.
        resourceFile("res/drawable/ic_morphe_tts.xml").writeText(
            """
                <vector xmlns:android="http://schemas.android.com/apk/res/android"
                    android:width="24dp" android:height="24dp"
                    android:viewportWidth="24" android:viewportHeight="24">
                    <path android:fillColor="#FF1A1A1A" android:fillType="evenOdd"
                        android:pathData="M5,3H19A3,3 0 0 1 22,6V15A3,3 0 0 1 19,18H12.5L8.3,21.5A0.8,0.8 0 0 1 7,20.9V18H5A3,3 0 0 1 2,15V6A3,3 0 0 1 5,3ZM8,6.5V8.5H11V14.5H13V8.5H16V6.5Z" />
                </vector>
            """.trimIndent()
        )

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
