# Shut-Up-only fork (experimental)

This build includes only app/minimal. Upstream source remains as reference but is excluded from compilation and packaging. No Island, widgets, generic automations, crash reporting, network permission, Shizuku execution backend or root execution backend are included.

## Compatibility

Package: com.sameerasw.essentials. MainActivity, the launcher aliases and ShutUpShortcutActivity retain their component names. Existing essentials_prefs and shut_up_selected_apps are read in place. The local debug signing certificate matches our November 10 fork (SHA256 147628cf91e2e64a373edd3466beab4d945194fa26e78fb413ffd4a3e5dd664d). A compatible in-place update is intended, but launcher positions and permission state must still be recorded and checked before/after actual installation. No uninstall is required for that compatible local fork; official builds have a different signer.

## Current behaviour

- Explicit per-app developer-options/accessibility rules and existing pinned shortcut IDs.
- Any number of app rules can be added from a searchable list of installed launchable apps or by entering a package name. Each rule has independent Enabled, Disable developer options and Disable accessibility switches. New rules disable developer options only. Removing an app also disables its Essentials shortcut; re-adding the app re-enables it. Start protection through its pinned Essentials shortcut.
- Existing saved rules and their options are loaded in place. The former TrueMoney/Shopee entries are offered, disabled, only when no rule preference exists; a saved empty list stays empty. Diagnostics and ten-second rehearsals use the configured list. Refresh shortcuts updates all configured pinned shortcuts separately from the launcher's limited dynamic shortcut list, so that limit does not restrict configured or pinned apps.
- Dynamic shortcuts include enabled, launchable rules only. Unavailable apps can retain a saved rule but cannot be pinned until they are launchable. Removed rules are checked again when a pending launcher pin request completes. Invalid or stale launch requests are rejected before changing the current protected session.
- Durable write-ahead settings snapshot and a separate preserve-first transport journal for the original ADB/USB and wireless-debugging flags. The journal is retained until every value has been read back after recovery.
- A foreground service runs only during a protected session, with a silent session notification and Restore now action.
- Automatic restore requires an unlocked, continuous HOME visit for five seconds. Biometric UI and other apps do not trigger restore. Elsewhere use Restore now.
- A normal session also has an independent 30-minute deadline, armed before settings change and preserved across re-entry. It restores settings if HOME is never observed and retries a failed restore three times in total, one minute apart, while retaining the journal. Reboot recovery also restores after the post-unlock BOOT_COMPLETED broadcast. The deadline uses an exact alarm, so exact-alarm permission is required. If the alarm cannot be delivered, force-stop or vendor suppression can bypass the deadline and Restore now remains the manual path.
- USB/wireless-debugging disabling rules are rejected, rather than risking the connection. The app never explicitly changes either debugging setting, but it now journals and restores their exact original values during every recovery. Vendor reactions to switching developer options still require physical-device testing.
- No root or Shizuku is used for changing settings; the optional diagnostics can query a live Shizuku binder and report its shell/root UID. WRITE_SECURE_SETTINGS and Usage Access must be granted.

## Verification boundary

Version 75 passes 29 JVM tests covering rule persistence/migration, arbitrary app counts, independent options, update ordering, removal, and the existing recovery policies. `:app:assembleRelease` and `:app:lintRelease` pass (lint retains warnings). The APK's package, version code and signing certificate were verified against v74. No Android device was connected for v75 UI, launcher or session acceptance tests. The device results below describe the earlier build.

Twenty pure Kotlin policy/snapshot/identity/recovery-model tests pass. The debug APK was installed in place on a Xiaomi device running Android 16; its installed hash matched the local build and the rule preferences were unchanged. An actual ten-second rehearsal restored through the independent alarm. TrueMoney reached its authenticated wallet after fingerprint authentication, including a later cold start, with developer options and accessibility disabled and ADB enabled. Cached reopening and rapid re-entry also passed. Controlled HOME tests restored the original settings, cleared the journals and stopped the session notification. Existing TrueMoney and Shopee shortcuts retained their coordinates and were both exercised from the launcher.

On this device the polling loop stopped on returning HOME and resumed when Essentials was brought forward, even though the HOME event existed in UsageStats. Adding Essentials to the Android battery-optimization exemption list allowed the next HOME test to run continuously and restore after five seconds, clearing its journal and session notification. This is a device setup requirement observed in that test, not proof against every vendor restriction or reboot. Check `adb shell dumpsys deviceidle whitelist` for the package; the tested setup command was `adb shell dumpsys deviceidle whitelist +com.sameerasw.essentials`.

Restored accessibility settings do not prove that a service has bound again. Verify the enabled services, binding services and bound services in `adb shell dumpsys accessibility`; do not equate a restored toggle with an operational password-manager service. During device testing Bitwarden once remained in the binding state until its existing app was opened. Subsequent protection/recovery cycles, including the final TrueMoney and Shopee tests, returned it to the bound state. Recovery after a future cold start of the password-manager process is not guaranteed by these tests.

Before a phone test: capture launcher placement; preserve current signed APK/configuration; verify installed signer; arm independent timed recovery; use update-in-place; test authenticated opening, biometric challenge, quick reentry and native restoration; verify original settings and launcher layout. Restore session journal if needed. Do not call the financial functionality working based on a logged-out home screen.

Build: .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease

## Releases and Obtainium

Release APKs are built and signed locally with the same certificate as the installed fork (SHA256 147628cf…664d), then uploaded with `gh release create v<versionCode>-shutup app/build/outputs/apk/release/app-release.apk`. The keystore never goes to CI. Its backup is the Vaultwarden item "Android signing key - Essentials fork (debug.keystore)". GitHub Actions is disabled on this fork, so inherited upstream workflows never run.

Release signing reads `~/.android/debug.keystore` explicitly, or the path set in `ESSENTIALS_KEYSTORE`. This avoids using an unrelated debug key generated under Linux's XDG configuration directory. Verify the release APK with `apksigner verify --print-certs` before upload; the certificate SHA256 must be `147628cf91e2e64a373edd3466beab4d945194fa26e78fb413ffd4a3e5dd664d`.

For each release, increment `versionCode` and set `versionName` to `<versionCode>-shutup`, matching tag `v<versionCode>-shutup`. Obtainium tracks https://github.com/colthreepv/essentials and must never track sameerasw/essentials: the official signer differs and an update would require uninstalling, losing rules, permissions and pinned shortcuts.

## Diagnostics and rehearsal

Diagnostics show effective permissions, recent usage-event delivery, current settings, recovery journal, own notification availability, exact-alarm availability and optional Shizuku binder/permission/UID. Shizuku UID2000 is shell/ADB, not root; UID0 identifies root. Shizuku is not required for the direct Write Secure Settings path. No NotificationListener reads other applications' notifications.

A user-confirmed rehearsal really changes the chosen rule for approximately ten seconds without launching TrueMoney. It refuses to overlap an active journal and requires secure settings, Usage Access, visible session notifications and exact-alarm permission. Before mutations it journals originals, stores the original ADB/wireless flags in separate session and test journals and arms an Android exact alarm. The alarm receiver is independent of the session service/ADB/Shizuku; a matching-token in-process callback is a fifteen-second fallback. Normal sessions additionally arm the 30-minute deadline, but rehearsals do not. Android force-stop cancels scheduled alarms; timing and vendor behavior still require physical-device verification. Reboot during a rehearsal is handled after BOOT_COMPLETED. A failed restore retains recovery data. PASS is recorded only when an applied rehearsal is restored by the independent alarm. Restore by the in-process fallback, manual action, reboot or session deadline reports DEGRADED or ABORTED, and PASS does not establish that authenticated TrueMoney works.

Existing Essentials-owned pinned shortcut IDs can be inspected and explicitly refreshed without a new pin request. Direct TrueMoney app icons bypass this app. Launcher coordinates/folders cannot be obtained from Android ShortcutManager; no code moves icons. Existing rule preferences are reused in place; no automatic shortcut rewrites occur on opening the app.
