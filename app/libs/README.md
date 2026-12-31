# Bundled libraries

## tinyasr-android-release.aar

On-device speech recognition (tinyasr) JNI libraries (`libtinyasr.so`, `libtinyasr_jni.so`)
and Kotlin wrapper for arm64-v8a and x86_64, 16 KB page aligned.

- Source: https://github.com/imgndragon/tinyasr-android/releases/download/v0.1.0/tinyasr-android-release.aar
- Version: 0.1.0
- SHA-256: `d47164d7ec6cc9d6ebe22f8a44298678ac4ba2c32085d90e89076fd07dcdc36d`
- Upstream engine: https://github.com/dkaraush/tinyasr (Apache-2.0)
- Models are not bundled; downloaded on first use from
  https://huggingface.co/TelegramMessenger/TinyASR (see `device/TinyAsr.kt`).
