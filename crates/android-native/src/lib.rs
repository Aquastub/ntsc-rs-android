use jni::{
    objects::{JByteArray, JClass, JString},
    sys::{jbyteArray, jfloat, jint},
    JNIEnv,
};
use ntsc_rs::{ctx, settings::standard::NtscEffect};

/// Process one packed RGBA frame with the original NTSC-RS engine.
/// The input and output are width * height * 4 bytes, in R,G,B,A order.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_cyankstudios_ntscrsmobile_NativeEngine_processRgba(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    width: jint,
    height: jint,
    preset: JString,
    intensity: jfloat,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        process_frame(&mut env, input, width, height, preset, intensity)
    }));
    match result {
        Ok(Ok(output)) => output,
        _ => std::ptr::null_mut(),
    }
}


fn process_frame(
    env: &mut JNIEnv,
    input: JByteArray,
    width: jint,
    height: jint,
    preset: JString,
    intensity: jfloat,
) -> jni::errors::Result<jbyteArray> {
    let width = usize::try_from(width).unwrap_or(0);
    let height = usize::try_from(height).unwrap_or(0);
    let expected = width
        .checked_mul(height)
        .and_then(|n| n.checked_mul(4))
        .unwrap_or(0);
    if width == 0 || height == 0 || expected == 0 || expected > 64 * 1024 * 1024 {
        return Ok(std::ptr::null_mut());
    }
    let mut bytes = env.convert_byte_array(&input)?;
    if bytes.len() != expected {
        return Ok(std::ptr::null_mut());
    }
    let preset: String = env.get_string(&preset)?.into();
    let amount = intensity.clamp(0.0, 1.0);
    let mut effect = NtscEffect::default();
    match preset.as_str() {
        "VHS" => {
            effect.vhs_settings.enabled = true;
            effect.vhs_settings.settings.chroma_loss = 0.000025 * amount;
            effect.snow_intensity = 0.00025 * amount;
            effect.chroma_phase_noise_intensity = 0.001 * amount;
        }
        "Composite" => {
            effect.vhs_settings.enabled = false;
            effect.composite_noise.enabled = true;
            effect.composite_noise.settings.intensity = 0.05 * amount;
            effect.luma_smear = 0.5 * amount;
        }
        "Color Bleed" => {
            effect.vhs_settings.enabled = false;
            effect.chroma_delay_horizontal = 4.0 * amount;
            effect.chroma_phase_error = 0.08 * amount;
        }
        _ => {
            effect.vhs_settings.enabled = true;
            effect.vhs_settings.settings.chroma_loss = 0.000025 * amount;
        }
    }
    // Android's packed ARGB_8888 pixels are passed by Kotlin as RGBA bytes.
    effect.apply_effect_to_buffer::<ntsc_rs::yiq_fielding::Rgbx, u8>(
        ctx::global(),
        (width, height),
        &mut bytes,
        0,
        [1.0, 1.0],
    );
    let output = env.byte_array_from_slice(&bytes)?;
    Ok(output.into_raw())
}
