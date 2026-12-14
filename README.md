# BAR — Stage 3: Complete Frontend, UI/UX & Customisation System

BAR is a native Android system-customisation app (Kotlin). **Stage 1** built the core
engine. **Stage 2** added the integration/middleware layer (`BARFacade`). **Stage 3 adds
the complete frontend** on top of both — it does not replace them.

## Stage 3: what was added

New package `ui/` (Android Views built programmatically around an existing
`android.app.Activity` — no new UI dependency, keeps the APK light for the Redmi A3):

| Area | What |
|---|---|
| `MainActivity` | Five equal bottom tabs — **Home · Island · Status Bar · Themes · Settings** — with selected-state pill, back-to-Home navigation, and tab state preserved (all five screens stay alive). All data comes through Stage 2 `BARFacade`; app-level Enable/Disable BAR stays the Stage 1 core-service start/stop. |
| `ui/theme` | **Global theme engine.** `BARVisualTheme` is a complete design system (colours, effects, shape, spacing, depth, animation), not a background colour. Four genuinely different systems: **Neumorphism** (soft raised/recessed monochromatic surfaces, light-direction edges), **Glassmorphism** (translucent panels, bright thin borders, glow, gradient wash), **Liquid Glass** (deeper translucency + a *simulated* diagonal reflective highlight — Android has no physical refraction API used here, and the UI says so), **Apple Modern** (flat, spacious, pill/rounded, strong hierarchy; exact presets **Snow #F5F5F7 · Midnight #1D1D1F · Silver #AAAAAA · Electric Blue #007AFF**). Built-in presets per system + default BAR palette (`#0B0D10`/`#55C8FF`/…). |
| `ui/theme` (store) | Local-only DataStore storage (`bar_frontend`): custom themes, active theme id, frontend-only prefs. Themes persist across restarts; **export/import as local text via clipboard**; duplicate/rename/edit/delete/reset. No accounts, no cloud. |
| `ui/screens/ThemesScreen` | Four system cards with live mini-previews, per-system presets (**Preview** vs **Apply**), My Themes management, and a **Custom Theme Builder** (colours/effects/shape/animation sliders + live preview + Save/Apply/Reset/Cancel). Applying a theme restyles every screen, card, button, the bottom nav, dialogs/menus we build, and both previews. |
| `ui/preview` | `BARPreviewEngine` (pure): simulated Island states (Idle/Notification/Music/Charging/Expanded/Timer/Incoming call/Multiple) are always labelled **SIMULATED PREVIEW**; real content from `BARFacade` is labelled **LIVE**. Preview chips never send real events. |
| `ui/screens/HomeScreen` | Real device info, Shizuku/notification-access/overlay/stock-bar/services states (unknown shown as unknown), live Island + custom status-bar previews, feature overview, quick actions (Enable/Disable BAR, customise shortcuts, Themes, Permissions). |
| `ui/screens/IslandScreen` | Preview state chips; shape sliders with numeric values + reset (corner radius saves via `BARFacade`); appearance (colours via a real colour picker, transparency, blur, border, shadow, glow, brightness, presets); animation (global on/off + duration via facade, per-type preview toggles); behaviour (auto-expansion, priority, durations, multiple-event modes, tap/long-press/swipe/dismissal); modules — notifications (real list), music (real session + Play/Pause/Next/Previous through the facade), charging (real battery), timers (**simulated only, labelled** — no timer backend yet), calls (**unavailable, labelled** — Android call data is not exposed to BAR). |
| `ui/screens/StatusBarScreen` | Live preview (real clock + real battery, updates every second); Left/Centre/Right/Hidden section assignment per element, move-up/down ordering, spacing/icon/text size/padding/height/alignment; clock (12/24h, seconds, date, validated custom format, font, size); battery (icon style, percentage + charging via facade, colour, low-battery warning on the *real* level); network (Wi-Fi/mobile/signal/Bluetooth/DND/location toggles — network *type* is not exposed by Android to BAR and is **not faked**); appearance; stock-bar integration (**Check compatibility / Check Shizuku / Hide / Restore / Verify**) with confirmations and verified read-back messages only. |
| `ui/screens/SettingsScreen` | Collapsible categories: **General** (Enable BAR, start-on-boot follows it, system language, theme shortcut, default screen, island/notification toggles), **Permissions** (real states + correct next step per kind; Shizuku prompt, system settings, runtime notification permission), **Behaviour** (battery-optimisation guidance, restart services), **Appearance** (global design style, accent picker, Android 12+ system dynamic colour, light/dark/system, animation), **Performance** (**Performance / Balanced / High Quality** modes + reduce animations/blur/battery-saving — caps blur/shadow/gradient/depth in rendering), **Storage and data** (real local counts, export/import settings text, reset preferences, clear event history), **About BAR** (real version, device compatibility, licences, diagnostics). No account settings. |
| `ui/frontend` | `BARFrontendPrefs`: frontend-only values with no Stage 2 field (Island shape beyond corner radius, status-bar layout, performance mode, default tab…). Values that *do* have a Stage 2 field save through `BARFacade.updateSettings`. Pure encode/decode, locally persisted. |

**Honest boundaries in Stage 3**

- Simulated previews are labelled and never trigger system operations; live previews use `BARFacade` snapshots.
- Timers = simulated only (no timer backend). Calls = unavailable (no call data exposed). Network type/connectivity detail = not shown/faked.
- Blur/glass effects are capped by Performance mode; a live overlay window with real background blur is a later rendering stage — previews show transparency/border/shadow honestly.
- Stock-bar hide/restore still only report success from the Stage 1 controller's verified read-back. **Restore is always reachable from the Status Bar tab.**
- Everything stays local: no accounts, login, registration, cloud, Firebase/Supabase, subscriptions, or mandatory internet.
- Stage 4 has **not** been started.

Build: `./gradlew testDebugUnitTest assembleDebug` (debug APK: redmi A3 ABIs `armeabi-v7a` + `arm64-v8a`).

---

BAR is a native Android system-customisation app (Kotlin) that will replace the stock
status bar with a custom system information layer and provide a Dynamic Island.
**Stage 1 is the foundation only:** core engine, Shizuku integration, capability/
permission detection, stock-status-bar management logic, custom-status-bar *data
providers*, the Dynamic Island *event* engine, notification/media/charging integration,
background services, Room + DataStore, error handling and tests. No final UI is designed
in Stage 1, and the Dynamic Island is not rendered yet (Stage 3). Stage 2 (above)
connects all of it behind `BARFacade` without building that UI.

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
APK, and uploads it as the `BAR-stage2-debug-apk` artifact.

## Testing

- **Unit tests** (`app/src/test`): event bus delivery/dedup/cancellation, policy_control
  whitelist + parsing + shell output parsing, battery/provider/DND maths, island queue
  priority/expiry/replacement, notification prioritisation, media primary selection,
  repository history allow-list, log sanitisation, permission classification.
  Verified locally on 14 Dec 2026: `./gradlew testDebugUnitTest assembleDebug` —
  BUILD SUCCESSFUL, **25 unit tests, 0 failures**, debug APK produced
  (`com.nezyops.bar.debug`, minSdk 26, targetSdk 36, `armeabi-v7a` + `arm64-v8a`).
- **Stage 2 unit tests** (added in this stage, 62 new, JVM only): error translation,
  configuration validation/persistence/migration/import-export/reset, event-bridge
  mapping/lifecycle/media classification/dedup/filtering/sanitisation, feature
  availability, central state derivation, frontend mappers, and `BARFacade`/use-case
  behaviour against **fake repositories — simulated backends, not on-device tests**.
  Verified locally on 14 Dec 2026: `./gradlew testDebugUnitTest assembleDebug
  assembleDebugAndroidTest` — BUILD SUCCESSFUL, **87 unit tests total, 0 failures**,
  debug APK 3.4 MB (`com.nezyops.bar.debug`, versionName `0.2.0-stage2`).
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

- Stage 2: application integration & middleware layer (this stage)
- Stage 3: complete BAR interface and navigation / Dynamic Island rendering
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
