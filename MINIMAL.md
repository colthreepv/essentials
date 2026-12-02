# Shut-Up-only fork (experimental)

This build includes only app/minimal. Upstream source remains as reference but is excluded from compilation and packaging. No Island, widgets, generic automations, crash reporting, network permission, Shizuku integration or root integration are included.

## Compatibility

Package: com.sameerasw.essentials. MainActivity, the launcher aliases and ShutUpShortcutActivity retain their component names. Existing essentials_prefs and shut_up_selected_apps are read in place. The local debug signing certificate matches our November 10 fork (SHA256 147628cf91e2e64a373edd3466beab4d945194fa26e78fb413ffd4a3e5dd664d). A compatible in-place update is intended, but launcher positions and permission state must still be recorded and checked before/after actual installation. No uninstall is required for that compatible local fork; official builds have a different signer.

## Current behaviour

- Explicit per-app developer-options/accessibility rules and existing pinned shortcut IDs.
- Durable write-ahead settings snapshot, application verification, preserve-first backup on relaunch, retained journal if restore fails.
- A foreground service runs only during a protected session, with a silent session notification and Restore now action.
- Automatic restore requires an unlocked, continuous HOME visit for five seconds. Biometric UI and other apps do not trigger restore. Elsewhere use Restore now.
- USB/wireless-debugging disabling rules are rejected, rather than risking the connection. The app never explicitly changes either debugging setting. Vendor reactions to switching developer options still require physical-device testing.
- No root or Shizuku is used in this scoped implementation. WRITE_SECURE_SETTINGS and Usage Access must be granted.

## Verification boundary

Built on PC; four pure Kotlin session-policy tests pass. NOT installed or tested on the phone. Successful authenticated TrueMoney opening and reopening are unverified. Existing full Essentials could not reliably observe the return-to-launcher event on this phone; the new independent session implementation logs its query result but does not establish that Android event delivery now works.

Before a phone test: capture launcher placement; preserve current signed APK/configuration; verify installed signer; arm independent timed recovery; use update-in-place; test authenticated opening, biometric challenge, quick reentry and native restoration; verify original settings and launcher layout. Restore session journal if needed. Do not call the financial functionality working based on a logged-out home screen.

Build: .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
