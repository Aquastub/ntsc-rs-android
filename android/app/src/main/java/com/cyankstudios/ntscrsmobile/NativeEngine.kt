package com.cyankstudios.ntscrsmobile

internal object NativeEngine {
    init { System.loadLibrary("ntsc_rs_android_native") }
    external fun processRgba(input: ByteArray, width: Int, height: Int, preset: String, intensity: Float): ByteArray?
}
