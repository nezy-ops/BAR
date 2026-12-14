# BAR — Stage 1: Core Application Engine & System Architecture

BAR is a native Android system-customisation app (Kotlin) that will replace the stock
status bar with a custom system information layer and provide a Dynamic Island.
**Stage 1 is the foundation only:** core engine, Shizuku integration, capability/
permission detection, stock-status-bar management logic, custom-status-bar *data
providers*, the Dynamic Island *event* engine, notification/media/charging integration,
background services, Room + DataStore, error handling and tests. No final UI is designed
in this stage (Stage 2), and the Dynamic Island is not rendered yet (Stage 3).

Target device: Xiaomi Redmi A3 (Android 16, 3 GB RAM, ARM 32-bit userspace) —
`armeabi-v7a` first, `arm64-v8a` also packaged. No root required.

## Architecture (single `app` module, modular packages)

| Package | Responsibility |
|---|---|
| `core/engine` (`BAREngine`) | Central coordinator: owns all subsystems, wires the event bus, records safe history, isolated per-component startup |
| `core/event` (`BAREvent`, `BAREventBus`) | Typed events (type, timestamp, source, payload, processing state), subscription handles with cancel, duplicate suppression |
| `core/errors` (`BARLog`, `BARUncaughtExceptionHandler`) | Sanitised one-line logging (never notification content); crash handler logs then delegates |
| `core/permissions` (`PermissionManager`) | Status/purpose/required/instructions for Shizuku, notification access, overlay, post-notifications, accessibility (future-only). **Nothing is required in Stage 1** |
| `core/capabilities` (`SystemCapabilityManager`) | Honest capability snapshot persisted to Room; `supported=null` means "not knowable from this process", never guessed as yes |
| `shizuku` (`ShizukuManager`, `ShizukuShellExecutor`, `ShellUserService`, `StockStatusBarController`) | Shizuku availability/permission/binder lifecycle + bounded reconnect polls; whitelisted shell user-service; verified stock-bar hide/restore (below) |
| `statusbar/providers` | Real data providers, all receiver/observer/callback driven (no polling): time, battery/charging, connectivity, Wi-Fi, mobile, airplane mode, Bluetooth, location-services state, DND |
| `island` (`DynamicIslandEngine`) | Prioritised, expiring, replaceable queue of notification/music/charging/custom items exposed as a `StateFlow` for Stage 3 rendering |
| `notifications` | `NotificationRegistry` (in-memory only) + `BARNotificationService` (NotificationListenerService) |
| `media` (`MediaMonitor`) | MediaSession monitoring; distinguishes "no sessions" from "notification access required" |
| `data/db`, `data/prefs`, `data/repo` | Room (settings, theme config, notification prefs, exclusions, event history, capabilities, presets; v2 with `MIGRATION_1_2`, no destructive fallback) + DataStore; repository allow-lists what may be persisted |
| `services` | `BARCoreService` (foreground, `specialUse`), `BARSystemEventService`, `BARMediaService`, `BAROverlayService` (minimal Stage 1 diagnostic surface only) |
| `boot` | `BootReceiver` restarts the core service after reboot only if the user had enabled it |

## Shizuku & the stock status bar (verified-method rules)

- Shizuku is **never assumed available**. Without it, BAR runs on ordinary permissions.
- `StockStatusBarController` only ever sends three whitelisted commands through a Shizuku
  shell user-service (`IShellService`):
  `settings get/delete global policy_control` and
  `settings put global policy_control immersive.status=*`.
  Anything mentioning the navigation bar, command chaining, or other keys is refused
  before execution (unit-tested allow-list).
- The original `policy_control` is read and saved (DataStore) **before** any change.
  If it cannot be read, BAR refuses to change anything.
- "Hidden" is reported **only after read-back verification**. If firmware ignores
  `policy_control` visually, the result is `HIDING_UNVERIFIED`/failure with the read-back
  value, and the saved original still allows restore. Restore is likewise read-back verified.
- Known limitation: whether HyperOS/Android 16 on the Redmi A3 honours `policy_control`
  at all can only be confirmed on the device with the Shizuku server running. Stage 1
  implements and tests the mechanism; it does not claim the bar hides on that firmware.

## Privacy

All processing is local: no network calls, no accounts, no cloud backend.
Notification titles/text live only in the in-memory registry (never for
`VISIBILITY_SECRET` notifications), are never logged, and never enter Room — event
history stores an allow-list of safe fields only (enforced in `BARRepository`).

## Permissions (Stage 1)

| Permission | Required? | Why |
|---|---|---|
| `POST_NOTIFICATIONS` (13+) | No | Shows the core foreground-service notification |
| `FOREGROUND_SERVICE` / `_SPECIAL_USE` | — (system-type declarations) | Core service while the user has BAR running |
| `SYSTEM_ALERT_WINDOW` | No | Stage 3 overlay surface; granted by the user in Settings, only used when the overlay is started |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | No | Connectivity/Wi-Fi providers |
| `BLUETOOTH` (≤30) / `BLUETOOTH_CONNECT` | No | Bluetooth provider may report "unknown" until granted; BAR does not request it in Stage 1 |
| `ACCESS_NOTIFICATION_POLICY` | No | DND interruption-filter read |
| `RECEIVE_BOOT_COMPLETED` | No | Restart core after reboot if previously enabled |
| Notification access (user setting) | No | NotificationListenerService + other apps' media sessions |
| Shizuku (user grant) | No | Only for the stock-bar hide/restore attempt |
| Accessibility | **Not used** | BAR declares no accessibility service; NotificationListenerService is the mechanism |

## Build

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions (`.github/workflows/android.yml`) runs the unit tests, builds the debug
APK, and uploads it as the `BAR-stage1-debug-apk` artifact.

## Testing

- **Unit tests** (`app/src/test`): event bus delivery/dedup/cancellation, policy_control
  whitelist + parsing + shell output parsing, battery/provider/DND maths, island queue
  priority/expiry/replacement, notification prioritisation, media primary selection,
  repository history allow-list, log sanitisation, permission classification.
  Verified locally on 14 Dec 2026: `./gradlew testDebugUnitTest assembleDebug` —
  BUILD SUCCESSFUL, **25 unit tests, 0 failures**, debug APK produced
  (`com.nezyops.bar.debug`, minSdk 26, targetSdk 36, `armeabi-v7a` + `arm64-v8a`).
- **Instrumented tests** (`androidTest`): Room in-memory round-trips for all entities and
  the v1→v2 migration declaration. `assembleDebugAndroidTest` verified locally on
  14 Dec 2026 (compiles/packages green); actually *running* them needs a device/emulator:
  `./gradlew connectedDebugAndroidTest` on the Redmi A3.
- **Manual device checks still needed** (cannot be done in CI): Shizuku server start +
  permission prompt, shell user-service binding on Android 16 / 32-bit, whether
  `policy_control` visibly hides the stock bar on HyperOS, notification-access
  onboarding, media sessions from other apps, overlay permission flow, and HyperOS
  battery-saver behaviour for the core service.

## Stage map

- Stage 2: complete BAR interface and navigation
- Stage 3: Dynamic Island rendering, animations and interactions
- Stage 4: custom status bar rendering and system integration
- Stage 5: themes, visual customisation and advanced settings
- Stage 6: performance optimisation, device compatibility and final testing

## Known limitations (Stage 1)

- `policy_control` hiding is firmware-dependent and unverified on the Redmi A3 until
  tested on-device with Shizuku.
- The Shizuku shell user-service runs via `app_process`; on this 32-bit device its
  binding must be verified on-device (failures surface as explicit executor errors).
- Wi-Fi SSID needs location permission to be readable; otherwise reported as unknown.
- Mobile signal level needs `READ_PHONE_STATE`, which Stage 1 deliberately does not request.
- HyperOS may delay/kill background services despite foreground-service declaration.
- The overlay service is a plain started service in Stage 1 (diagnostic surface only).
