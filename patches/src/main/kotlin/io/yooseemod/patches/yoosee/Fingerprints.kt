package io.yooseemod.patches.yoosee

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

object YooseeApplicationOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/jwkj/app/YooseeApplication;",
    name = "onCreate",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = emptyList()
)

object SettingFragInitViewCreateFingerprint : Fingerprint(
    definingClass = "Lcom/jwkj/user_center/SettingFrag;",
    name = "initViewCreate",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = emptyList()
)

object GwAdManagerGetPositionIdFingerprint : Fingerprint(
    definingClass = "Lcom/gwell/GWAdSDK/GwAdManager;",
    name = "getPositionId",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "Lcom/gwell/GWAdSDK/entity/GwAdPositionInfo;",
    parameters = listOf("Lcom/gwell/GWAdSDK/GwellAdType;")
)

object GwAdManagerIsShowH5AdFingerprint : Fingerprint(
    definingClass = "Lcom/gwell/GWAdSDK/GwAdManager;",
    name = "isShowH5Ad",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "Z",
    parameters = emptyList()
)

object GwAdManagerUploadAdDataFingerprint : Fingerprint(
    definingClass = "Lcom/gwell/GWAdSDK/GwAdManager;",
    name = "uploadAdData",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = emptyList()
)

object FreeAdButtonInitFingerprint : Fingerprint(
    definingClass = "Lcom/jwkj/widget_ad_free_button/FreeAdButton;",
    name = "b",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Landroid/content/Context;")
)

object SensorsDataTrackFingerprint : Fingerprint(
    definingClass = "Lcom/sensorsdata/analytics/android/sdk/SensorsDataAPI;",
    name = "track",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Lorg/json/JSONObject;")
)
