# Agent notes

## Build & test (run on a machine with Android SDK + JDK 17)
- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:assembleDebug` (debug APK; release uses `keystore.properties` / `~/saturn-keys/`)
- `compileSdk`/`targetSdk` 37, NDK 29.0.14206865, only `arm64-v8a` is packaged.
- The wrapper script's `DEFAULT_JVM_OPTS` can break on some non-standard shells; invoking `java -Dorg.gradle.appname=gradlew -jar gradle/wrapper/gradle-wrapper.jar -p . :app:testDebugUnitTest` works as a fallback.

## On-device dictation (tinyasr)
- Default engine is **tinyasr** (`device/TinyAsr.kt`, vendored `app/libs/tinyasr-android-release.aar`), with Android's `SpeechRecognizer` as fallback. Public `Dictation` API lives in `ui/Dictation.kt`.
- tinyasr model packs (38, 30–40 MB) and VAD/tinypar are downloaded on first use from `https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/<file>.gz` into `filesDir/tinyasr/models`. Settings live in SharedPreferences `"dictation"` (`backend` defaults to `"tinyasr"`, plus `pack`, `lang`, `paragraphs`).
- UI: first mic tap downloads the needed model inline in `ui/Composer.kt`; Settings → Dictation (`ui/DictationSheet.kt`) controls engine/pack/language/paragraphs.
- Transcript parser `TinyAsrTranscript` is pure Kotlin and covered by `app/src/test/java/io/github/pimobile/device/TinyAsrTest.kt`.

### Status / next steps
- Code was written on a phone without Android SDK: `TinyAsr.kt` and `Dictation.kt` were compiled against stubs with Kotlin 2.4.10, and transcript/catalog assertions passed in a JVM harness. Compose files only had parser-level checks.
- **Not yet run:** Gradle unit tests, APK build, install, and real on-device dictation test (mic green-dot, model download, stop behavior).
- `Dictation.kt` has watchdogs for tinyasr startup (8 s) and system-recognizer bind (4 s); if the mic doesn't start or the system recognizer never becomes ready, `listening` resets and `onError` fires.
- Installed app on the dev phone was still release 1.2.8 (no tinyasr); Android `SpeechRecognizer` failed with `Bind to system recognition service failed with error 10` — hence the fallback watchdog work.
