# Shut-Up-only fork (experimental)

This build includes only app/minimal. Upstream source remains as reference but is excluded from compilation and packaging. No Island, widgets, generic automations, crash reporting, network permission, Shizuku execution backend or root execution backend are included.

## Compatibility

Package: com.sameerasw.essentials. MainActivity, the launcher aliases and ShutUpShortcutActivity retain their component names. Existing essentials_prefs and shut_up_selected_apps are read in place. The local debug signing certificate matches our November 10 fork (SHA256 147628cf91e2e64a373edd3466beab4d945194fa26e78fb413ffd4a3e5dd664d). A compatible in-place update is intended, but launcher positions and permission state must still be recorded and checked before/after actual installation. No uninstall is required for that compatible local fork; official builds have a different signer.

## Current behaviour

- Explicit per-app developer-options/accessibility rules and existing pinned shortcut IDs.
- Durable write-ahead settings snapshot and a separate preserve-first transport journal for the original ADB/USB and wireless-debugging flags. The journal is retained until every value has been read back after recovery.
- A foreground service runs only during a protected session, with a silent session notification and Restore now action.
- Automatic restore requires an unlocked, continuous HOME visit for five seconds. Biometric UI and other apps do not trigger restore. Elsewhere use Restore now.
- A normal session also has an independent 30-minute deadline, armed before settings change and preserved across re-entry. It restores settings if HOME is never observed and retries a failed restore three times in total, one minute apart, while retaining the journal. Reboot recovery also restores after the post-unlock BOOT_COMPLETED broadcast. The deadline uses an exact alarm, so exact-alarm permission is required. If the alarm cannot be delivered, force-stop or vendor suppression can bypass the deadline and Restore now remains the manual path.
- USB/wireless-debugging disabling rules are rejected, rather than risking the connection. The app never explicitly changes either debugging setting, but it now journals and restores their exact original values during every recovery. Vendor reactions to switching developer options still require physical-device testing.
- No root or Shizuku is used for changing settings; the optional diagnostics can query a live Shizuku binder and report its shell/root UID. WRITE_SECURE_SETTINGS and Usage Access must be granted.

## Verification boundary

Built on PC; twenty pure Kotlin policy/snapshot/identity/recovery-model tests pass. NOT installed or tested on the phone. Successful authenticated TrueMoney opening and reopening are unverified. Existing full Essentials could not reliably observe the return-to-launcher event on this phone; the new independent session implementation logs its query result but does not establish that Android event delivery now works.

Before a phone test: capture launcher placement; preserve current signed APK/configuration; verify installed signer; arm independent timed recovery; use update-in-place; test authenticated opening, biometric challenge, quick reentry and native restoration; verify original settings and launcher layout. Restore session journal if needed. Do not call the financial functionality working based on a logged-out home screen.

Build: .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest

## Diagnostics and rehearsal

Diagnostics show effective permissions, recent usage-event delivery, current settings, recovery journal, own notification availability, exact-alarm availability and optional Shizuku binder/permission/UID. Shizuku UID2000 is shell/ADB, not root; UID0 identifies root. Shizuku is not required for the direct Write Secure Settings path. No NotificationListener reads other applications' notifications.

A user-confirmed rehearsal really changes the chosen rule for approximately ten seconds without launching TrueMoney. It refuses to overlap an active journal and requires secure settings, Usage Access, visible session notifications and exact-alarm permission. Before mutations it journals originals, stores the original ADB/wireless flags in separate session and test journals and arms an Android exact alarm. The alarm receiver is independent of the session service/ADB/Shizuku; a matching-token in-process callback is a fifteen-second fallback. Normal sessions additionally arm the 30-minute deadline, but rehearsals do not. Android force-stop cancels scheduled alarms; timing and vendor behavior still require physical-device verification. Reboot during a rehearsal is handled after BOOT_COMPLETED. A failed restore retains recovery data. PASS is recorded only when an applied rehearsal is restored by the independent alarm. Restore by the in-process fallback, manual action, reboot or session deadline reports DEGRADED or ABORTED, and PASS does not establish that authenticated TrueMoney works.

Existing Essentials-owned pinned shortcut IDs can be inspected and explicitly refreshed without a new pin request. Direct TrueMoney app icons bypass this app. Launcher coordinates/folders cannot be obtained from Android ShortcutManager; no code moves icons. Existing rule preferences are reused in place; no automatic shortcut rewrites occur on opening the app.
