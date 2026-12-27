package io.yooseemod.patches.yoosee

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import io.yooseemod.patches.shared.Constants.COMPATIBILITY_YOOSEE
import io.yooseemod.patches.shared.Constants.EXTENSION_CLASS

@Suppress("unused")
val blockTrackingPatch = patch(
    name = "Block Yoosee Ad & Sensors Tracking",
    description = "Disables ad impression uploads (GwAdManager.uploadAdData) and SensorsData event tracking. Controlled from in-app Mod Settings.",
    default = true
) {
    compatibleWith(COMPATIBILITY_YOOSEE)

    dependsOn(yooseeModSettingsPatch)

    execute {
        // 1. Stop periodic ad telemetry uploads.
        GwAdManagerUploadAdDataFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->isBlockAdTracking()Z
                move-result v0
                if-eqz v0, :skip_morphe_upload_block
                return-void
                :skip_morphe_upload_block
                nop
            """
        )

        // 2. Stop SensorsData analytics event tracking.
        SensorsDataTrackFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->isBlockSensorsTracking()Z
                move-result v0
                if-eqz v0, :skip_morphe_sensors_block
                return-void
                :skip_morphe_sensors_block
                nop
            """
        )
    }
}
