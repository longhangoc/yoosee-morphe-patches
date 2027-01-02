extension {
    name = "extensions/extension.mpe"
}

android {
    namespace = "io.yooseemod.extension"
    defaultConfig.minSdk = 24 // the same as Yoosee, and what ONNX Runtime needs
}

dependencies {
    // Only its Java classes end up in the patches. The native libraries come with the voice pack, so the version
    // must match tools/vieneu/build_voice_pack.py. Later versions send telemetry.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
}
