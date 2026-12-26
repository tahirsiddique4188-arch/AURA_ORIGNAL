# AURA OS v19.8.1 — Audit Report

Base: AURA_OS_v19_6_1_Fortified_Fixed_Source.zip (versionCode 149, 19.6.1)
Result: versionCode 152, versionName "19.8.1" (in-app version comes from BuildConfig, so OTA and Settings show 19.8.0)

Status: source-level fixes applied and traced by reading. NOT compiled or run
(the audit environment has no Gradle, Android SDK, or network). Build with
`./gradlew assembleRelease` and test on a device before release.

## Root causes and fixes

### Build

| # | Root cause | Location | Fix |
|---|------------|----------|-----|
| B1 | Gradle wrapper 8.11.1 cannot run AGP 9.0.1 (needs Gradle 9.x). Local `./gradlew` fails at sync. CI was unaffected because it installs 9.1.0 itself. | `gradle/wrapper/gradle-wrapper.properties` | Wrapper set to gradle-9.1.0-bin.zip |
| B2 | Release build ships arm64-v8a and armeabi-v7a copies of sherpa-onnx, onnxruntime and Live2DCubismCore native code. | `app/build.gradle.kts` `ndk { abiFilters }` (~L182) | arm64-v8a only. Expect roughly half the native payload. Not measured. 32-bit devices are dropped. |
| B3 | Native libs stored uncompressed in the APK. | `app/build.gradle.kts` `packaging { jniLibs }` (~L251) | `useLegacyPackaging = true` (compressed in APK; extracted at install) |
| B4 | Version bump. | `app/build.gradle.kts` (~L175) | versionCode 150, versionName 19.7.0 |

### Bug 1 — Apps "claimed" but not opened, and R8 hypothesis

| # | Root cause | Location | Fix |
|---|------------|----------|-----|
| 1a | `openAppDynamic` returned success as soon as `startActivity()` returned. Android silently blocks background launches, so the app never reached the foreground while the model reported "Opened X". | `swarm/DeviceActionExecutor.kt` `openAppDynamic` (was ~L128, ~L228, ~L251) | New `launchVerified()` (L123). Polls `AuraAccessibilityService.currentPackageName` for up to 2.5 s. Reports failure if the app did not come forward or if Accessibility is off (cannot confirm). All three launch paths use it (L156, L254, L272). |
| 1b | ProGuard keep rules for `SwarmTask`, `SwarmStep`, `SwarmStatus` referenced classes that do not exist. Dead rules. | `app/proguard-rules.pro` (was L22–24) | Replaced with the real classes: `SwarmTaskState`, `SwarmStepLog`, `SwarmAgentProfile`, `ModelOption`, `VoiceOption`, `OrbStyleOption`, `RemoteStoreConfig`, `AccountSessionState`, `DynamicUpiOrder`. |
| 1c | R8 stripping tool arguments: NOT a cause. Tool args use manual `JsonObject.get`, not Gson reflection. | — | No change needed beyond 1b. |

### Bug 2 — Auto-scroll and cursor after "stop"

| # | Root cause | Location | Fix |
|---|------------|----------|-----|
| 2a | Routine loops tested `scope.isActive` on the engine-wide scope, which never cancels. Exit only happened because `delay()` threw. | `swarm/AutonomousRoutineEngine.kt` loops (L208, L223 and others) | Loops test `currentCoroutineContext().isActive`. |
| 2b | Computer-use engine stop was one global `AtomicBoolean`, read only at the top of each step. A blocked HTTP call (up to 45 s) ignored stop. A new task reset the flag and could un-stop an older run. Stop also fell through to the next model and vision fallback. | `swarm/GeminiMobileComputerUseEngine.kt` (`RunToken` L43, `stopActiveTask` L74, `token` checks) | Per-run `RunToken`. `stopActiveTask` cancels the in-flight OkHttp call (`inFlightCall`). Stop is checked after every HTTP round-trip and between model fallbacks. |
| 2c | Cursor re-appeared after stop: glide and show work posted before a stop ran after `hide()`, then auto-hid after 2.8 s. | `system/AuraAiCursorOverlay.kt` (`hideEpoch` L190, guards L123, L221, L252) | Stop epoch. `hide()` bumps it synchronously. Queued show and glide work from before the stop is discarded on the main thread. |
| 2d | Spoken stop waited for a Gemini round-trip before anything stopped. | `live/AuraLiveForegroundService.kt` `onUserTranscript` (L577), `isStopCommand` | Short-utterance keyword check (EN, বাংলা, हिंदी). Stops routine, computer-use task, swarm, and cursor locally, at once. |

### Bug 3 — Coordinate precision

| # | Root cause | Location | Fix |
|---|------------|----------|-----|
| 3a | Mapping 0–999 to pixels and the gesture path were correct (real window bounds). But the UI tree reported `w`/`h` from `displayMetrics`, which can differ from the real display. Models reasoning in pixels got the wrong frame. | `system/AuraAccessibilityService.kt` `dumpUiTreeJson` (L319) | Report `getRealScreenSize()`. |
| 3b | Heuristics (contact search, chat verify, media results) used `displayMetrics` heights while gestures used real bounds. | `AuraAccessibilityService.kt` (L708, L762, L1157) | Use real screen height. Width and density still from `displayMetrics`. |
| 3c | Snap used node bounds from an earlier screen if the tree refresh failed. Tap clamp allowed x == width. | `AuraAccessibilityService.kt` `tapCoordinatesWithPrecisionSnap` (L1080, L1085) | Clamp to `sw-1`, `sh-1`. If the tree refresh fails, fall back to a raw tap. |

### Bug 4 — Honest tool reporting

| # | Root cause | Location | Fix |
|---|------------|----------|-----|
| 4a | `visual_screen_control` returned `ok = true` as soon as the background loop started. The model could announce completion before anything happened. | `live/AuraLiveForegroundService.kt` (L685) | `ok = false`, `status = "in_progress"`, with explicit wording that the task is not finished. |
| 4b | Unknown tool name set `error` but not `ok = false`. | `AuraLiveForegroundService.kt` `else` branch (L1526) | Explicit `ok = false`. |
| 4c | System prompt said "NEVER say I am blocked" and "ALWAYS invoke", with no rule tying success claims to the tool result. | `live/GeminiLiveClient.kt` system prompt (L466–471) | New TRUTHFUL TOOL REPORTING block: success only when `ok == true` and no `in_progress`; failures must give the real reason (Accessibility off, app not found, permission missing, Android blocked launch). Stale version string updated to 19.7.0. |

### Non-negotiables — confirmed untouched
OTA in-app update (`AuraUpdater.kt`, FileProvider, `REQUEST_INSTALL_PACKAGES`), `QUERY_ALL_PACKAGES`, `CALL_PHONE`, `ANSWER_PHONE_CALLS`, `READ_PHONE_STATE`, `READ_CONTACTS`, `SEND_SMS`, `BIND_ACCESSIBILITY_SERVICE`, `SYSTEM_ALERT_WINDOW`, `AuraIntegrityGuard.kt`, R8 flags, launcher icon, `AuraAutoPermissionEngine`, lock-screen PIN bypass removal, and removed `flagRequestEnhancedWebAccessibility`.

## Known risks and things to test

- `visual_screen_control` now returns `ok = false` while running. The model may sound like it failed until the completion notice arrives. Test the voice flow.
- Dropping `armeabi-v7a` removes 32-bit device support. Confirm acceptable.
- The stop keyword `বন্ধ` / `অফ` can match short commands such as "বন্ধ করো ফ্ল্যাশ লাইট" and will also cancel any running routine.
- `launchVerified` depends on the Accessibility service being connected. Without it, app launches now report "cannot confirm" instead of success. This is more honest but may look like a regression to users who never enabled Accessibility.
- `openAppDynamic` blocks up to 2.5 s. It must never be called on the main thread. All current callers are on IO/tool coroutines (checked).
- Size reduction is unmeasured. Compare APK size after a release build.

## Test checklist
1. `./gradlew assembleRelease` on Gradle 9.1.0 succeeds.
2. Release APK installs; OTA check still downloads and installs in-app.
3. "Open WhatsApp" with Accessibility on opens it, and the reply says so only then. With Accessibility off, the reply names the missing permission.
4. Start YouTube Shorts auto-scroll, say "stop" once: scrolling halts within about 1 s, cursor hides, and does not reappear.
5. Start a visual screen task, say "stop": HTTP call is cancelled and the task ends without trying other models.
6. Live voice: a failed tool is reported with its real reason; a running task is described as in progress.
7. Live Bengali/Hindi and English voice all work; Live2D avatar and KWS load on arm64 devices.

## v19.8.0 changes (on top of v19.7.0)

- Version: versionCode 151, versionName 19.8.0. Live prompt identity updated to 19.8.0.
- Stop command: matching changed from single words to whole-utterance phrases. Single words such as "বন্ধ" or "অফ" inside longer commands no longer stop running routines. Bengali combining marks are preserved during normalization (`\\p{M}`).

## Still NOT done (needs device logs before changing)

- Tap precision overhaul: post-tap screen-change verification, retry logic, and snap-radius tuning. These change core tap behaviour and must be tested on a real phone against logs first.
- Long-task checkpoints and per-step logging.
- APK size measurement and the 32-bit device trade-off decision.

## v19.8.1 deep audit (static, cross-file)

Method: no Kotlin compiler, Android SDK or network in the audit sandbox, so checks were static.
Checks run on the full tree: bracket balance in every .kt file, every project import resolved
to a declared class/function/property, every changed call site compared with its declaration,
and every Android 11–15 API touched by the code checked against minSdk 30 / targetSdk 35.

Findings and fixes:

| # | Finding | Location | Fix |
|---|---------|----------|-----|
| D1 | COMPILE ERROR: stop path used `GeminiMobileComputerUseEngine` without an import. | `live/AuraLiveForegroundService.kt` onUserTranscript (~L580) | Fully qualified name, as the rest of the file uses. |
| D2 | Android 14+: camera vision runs from this service, but the service only declared microphone and dataSync types. Camera access from a background service is refused without the camera type. | `AuraLiveForegroundService.kt` promoteToForeground; `AndroidManifest.xml` service type and `FOREGROUND_SERVICE_CAMERA` permission | Declared `camera` type and permission. Camera type is passed to startForeground only when CAMERA is already granted (startForeground throws otherwise). |
| D3 | Stale user-visible notification title "AURA OS v6.0". | `AuraLiveForegroundService.kt` promoteToForeground | Uses BuildConfig.VERSION_NAME. |
| D4 | minSdk was 24; requested Android 11+. | `app/build.gradle.kts` | minSdk 30. Checked: every API newer than 30 (getSystemService(Class), RECEIVER_NOT_EXPORTED, RoleManager, NotificationManager channels) is already behind an SDK_INT guard. |
| D5 | Version bump. | `app/build.gradle.kts`, live prompt | versionCode 152, versionName 19.8.1. |

Verified and left unchanged:
- All PendingIntents use FLAG_IMMUTABLE.
- Dynamic receiver registration passes RECEIVER_NOT_EXPORTED on API 33+.
- Each startForeground type matches its manifest declaration.
- POST_NOTIFICATIONS and READ_MEDIA_* are requested at runtime (Android 13).
- Checker result: one bracket-count mismatch in `brain/GoogleEcosystemClient.kt`. It is a checker false positive (a string template nests quotes inside `${}`), and it is the same in the original ZIP.

Not verified (needs a real build and device):
- Actual compilation and APK size.
- Runtime behaviour of camera vision on Android 14/15 after the foreground-type change.
- Tap precision (still not changed; see the "Still NOT done" list).
