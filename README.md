# Local Skills

A private, offline Android app where users create, run, and share local AI skills — small declarative workflows that take input, run an on-device model, return structured output, and trigger reminders.

**Core principle:** No skill is built into the app. The app ships the *engine*; skills are user-authored data.

See [PROJECT_PLAN.md](./PROJECT_PLAN.md) for the full design rationale.

## What it does

- **Skill Builder** — author a new skill from a form (metadata, inputs, instruction, output fields, regex patterns, rules, limits) and test it on a sample input before saving.
- **Skill Runner** — pick an installed skill, give it text or an image, get a schema-validated structured result with a deterministic confidence score.
- **Skill Library** — list, enable, share, and delete installed skills. Seed manifests ship in `assets/seeds/` and install on first launch.
- **Share / Import** — export any skill as `AOSL-SKILL/1` text or a `.skill.json` file via the Android share sheet. Imported skills are linted, sandbox-dry-run, and installed disabled until you review them.
- **Rules + Reminders** — declarative expressions (`expiry_date is in 3 days`, `amount > 5000`, `sum(... where ...) > 20000`) sweep daily via WorkManager and post deduped, rate-limited notifications.

## What it doesn't do (deliberately)

- Read SMS, call logs, accessibility events, or notifications.
- Run arbitrary code from manifests — skills are pure declarative data.
- Send anything off-device. No accounts, no cloud, no telemetry of user content.
- Auto-extract on shared content. The user always picks which skill consumes a given input.

## Architecture

```
LocalSkillsApp ─┬─ NotificationChannels.ensureRegistered()
                └─ RuleScheduler.scheduleAll()  → WorkManager periodic RuleSweepWorker

MainActivity → AppNavHost
                ├─ library     → LibraryScreen + SkillSeeder
                ├─ runner/{id} → RunSkillScreen → SkillRunner → ReviewScreen
                ├─ builder     → BuilderScreen + SkillTestHarness + Templates
                └─ export/{id} → ExportSkillScreen → SkillExporter

ShareReceiverActivity → PendingShareHolder → MainActivity (library picker)
ImportReceiverActivity → SkillImporter ─┬─ SkillLinter (allowlist + safety)
                                         ├─ SkillSandbox (dry-run)
                                         └─ SkillInstaller → SkillRepository (IMPORTED, disabled)

Rules: RuleEntity → RuleSweepWorker → RuleEvaluator → DefaultRuleEngine
                                                    → RuleNotifier (DataStore dedupe + 3/day rate-limit)
```

## Stack

| Layer | Choice |
|---|---|
| Language / UI | Kotlin + Jetpack Compose |
| DB | Room |
| Settings / registry | DataStore |
| Background | WorkManager |
| OCR | ML Kit Text Recognition v2 (Latin + Devanagari) |
| Local LLM runtime | Pluggable `ExtractorRuntime`; MediaPipe LLM Inference backed by a downloaded `.task` model, with debug-only `EchoRuntime` fallback |
| DI | Hilt |
| Distribution | APK/App Bundle; model is downloaded on demand into app-private storage |

## Building

Requires Android Studio Ladybug (or newer) with the Android SDK + JDK 17.

Use the checked-in Gradle wrapper:

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

Min SDK is 26, target SDK is 35. Models are excluded from VCS — see `.gitignore`.

## Model download

The settings screen downloads the on-device LLM with one tap. The default model
is a public Qwen 2.5 0.5B Instruct MediaPipe `.task` file. For production, point
the build at a license-compliant, unauthenticated model URL that your app is
allowed to redistribute, and pin its checksum:

```properties
localSkillsModelUrl=https://your-cdn.example.com/models/qwen2.5-0.5b.task
localSkillsModelSha256=<lowercase sha256>
localSkillsModelSizeBytes=<exact byte size>
localSkillsModelDisplayName=Qwen 2.5 0.5B Instruct
```

The downloader checks active internet, checks free storage, supports partial
resume via HTTP Range, validates minimum size, and optionally validates SHA-256.
Large downloads are still user-initiated from Settings; move this to a
foreground-service or WorkManager-backed flow before a public store release.

## Project layout

```
app/
├── src/main/
│   ├── AndroidManifest.xml
│   ├── assets/seeds/                  # bundled starter skills
│   ├── kotlin/com/localskills/app/
│   │   ├── LocalSkillsApp.kt          # Application; channel + scheduler bootstrap
│   │   ├── data/
│   │   │   ├── db/                    # Room: AppDatabase, entities, DAOs
│   │   │   └── repo/                  # SkillRepository, RunRepository
│   │   ├── di/                        # Hilt modules
│   │   ├── engine/
│   │   │   ├── builder/               # ManifestDraft, DraftToManifest, SkillTestHarness
│   │   │   ├── confidence/            # ConfidenceEngine
│   │   │   ├── ocr/                   # OcrEngine + MlKitOcrEngine
│   │   │   ├── rules/                 # Lexer, Parser, AST, Interpreter, Scheduler, Evaluator
│   │   │   ├── runner/                # SkillRunner, SkillSeeder
│   │   │   ├── runtime/               # ExtractorRuntime, MediaPipe engine, model download
│   │   │   └── validation/            # SchemaValidator
│   │   ├── notifications/             # RuleNotifier, NotificationChannels
│   │   ├── skill/manifest/            # SkillManifest + ManifestCodec (AOSL-SKILL/1)
│   │   ├── skill/share/               # Exporter, Importer, Linter, Sandbox, Installer
│   │   ├── ui/
│   │   │   ├── AppNavHost.kt
│   │   │   ├── MainActivity.kt
│   │   │   ├── builder/               # form sections, ViewModel, templates
│   │   │   ├── imports/               # ImportReceiverActivity + screens
│   │   │   ├── library/
│   │   │   ├── runner/
│   │   │   └── share/
│   │   └── work/                      # RuleSweepWorker
│   └── res/
└── src/test/                          # JVM unit tests (manifest, parser, validator, etc.)
```

## Privacy

All processing happens on-device. Raw text, images, and OCR output never leave the phone. See [PRIVACY.md](./PRIVACY.md).

## Status

The app is an alpha/release-candidate codebase: it builds, has a real MediaPipe
LLM runtime, and passes JVM unit tests, but still needs physical-device QA before
public release. See [docs/PRODUCTION_READINESS.md](./docs/PRODUCTION_READINESS.md).

Current validation:

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:assembleDebug`
- `./gradlew :app:assembleRelease`
