# Production Readiness

This document is the release gate for Local Skills. The app is buildable and has
real runtime wiring, but it should not be treated as production-ready until the
external QA gates below are completed on physical devices.

## Current Classification

**Status:** alpha / release-candidate codebase.

The project is more than a UI prototype: it has Room persistence, a skill
builder, runner, review flow, share/import flow, rule scheduling, OCR/file
extraction, model download, and a MediaPipe-backed LLM runtime.

It is not yet a production app because the critical mobile behaviors have not
been certified on real hardware.

## Build Gates

Run these before every release candidate:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

The release APK produced without `keystore.properties` is unsigned and must not
be distributed. Configure a real release keystore before shipping:

```properties
storeFile=release/local-skills.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Model Gates

The app currently uses MediaPipe LLM Inference and expects a `.task` model.
GGUF, safetensors, ONNX, and TFLite files are not interchangeable with this
runtime.

Production requirements:

- Use a license-compliant, unauthenticated HTTPS model URL.
- Pin `localSkillsModelSha256`.
- Pin `localSkillsModelSizeBytes`.
- Verify download completion on at least one mid-range physical device.
- Verify MediaPipe loads the downloaded `.task` file.
- Verify inference returns a strict JSON object for each bundled seed skill.
- Verify app restart after model download still reports the model as installed.
- Verify interrupted download resumes or fails with a clear recovery path.

## Device QA Matrix

Minimum physical device coverage:

- Android 8/9 API 26-28: install, app launch, non-model flows.
- Android 10/11 API 29-30: OCR, file picker, WorkManager rule scheduling.
- Android 12/13 API 31-33: notification permission and storage/content URI flows.
- Android 14/15 API 34-35: full model download and inference.
- One low-RAM or older mid-range phone.
- One modern 8 GB+ RAM phone.

For each device:

- Install signed debug or release candidate APK.
- Open Settings and confirm Qwen/model metadata appears.
- Download the model over Wi-Fi.
- Run text-only skill.
- Run image OCR skill.
- Run PDF input.
- Run DOCX input.
- Restart app and rerun a downloaded-model skill.
- Reboot device and verify rule scheduling still works.

## Data And Privacy Gates

Before Play Store or public distribution:

- Replace the placeholder contact in `PRIVACY.md`.
- Prepare Play Store Data Safety answers.
- Disclose that the model download is user-triggered and large.
- Disclose that all user content processing is on-device.
- Confirm no analytics, crash reporter, or ad SDK is added without updating the
  privacy policy.

## Known Production Gaps

- No instrumentation test suite under `app/src/androidTest`.
- No Room migration test with `MigrationTestHelper`.
- Model download is ViewModel-driven, not a foreground-service or WorkManager
  long-running download.
- No pinned default SHA-256 yet.
- No Play App Bundle/signing validation with a production keystore.
- No baseline-profile workflow has been intentionally authored.
- No physical-device OCR/PDF/DOCX/MediaPipe QA evidence is checked into the repo.

## Release Decision

Do not mark a build production-ready until all of the following are true:

- JVM unit tests pass.
- Debug and release builds pass.
- Release build is signed with production key.
- Model download and inference pass on physical device matrix.
- OCR/PDF/DOCX pass on physical files.
- Room migration tests pass.
- Privacy policy and store Data Safety answers are final.
