# Play Console Release Prep — Volume Buttons Mapper v2.0

- **Package Name:** `risk.tech.volumebuttons`
- **Previous Live Version:** `versionCode 7` (`v1.7` on `production`, `alpha`, `internal`)
- **Next Update Version:** `versionCode 8` (`v2.0`)
- **Target SDK / Min SDK:** API 36 (Android 16) / API 28 (Android 9)
- **Release Bundle Output:** `app/build/outputs/bundle/release/app-release.aab`
- **ProGuard Mapping File:** `app/build/outputs/mapping/release/mapping.txt`

## Release Notes (`en-US`, 392 / 500 chars)
```text
Volume Buttons Mapper v2.0 — Major Update:
• New Triggers: Triple Press, Volume Up+Down combos, and Screen-OFF Long & Double Press
• Per-App Profiles & Excluded Apps (e.g. Doomscroll only in chosen apps)
• Multi-Action Macros & Custom URL shortcuts
• Smart Auto-Bypass during Calls, Camera, Alarms & Pocket Detection
• Quick Settings Tile, Live Button Tester, Searchable Picker & JSON Backup
```

## Store Listing Copy
- **Short Description (78 / 80 chars):**
  `Remap volume keys with combos, per-app profiles, macros, flashlight & gestures`

## Play Console Compliance Checklist
- [x] `android:isAccessibilityTool="false"` explicitly declared in `accessibility_service_config.xml`
- [x] Prominent in-app Accessibility disclosure updated to cover foreground-app profile detection (strictly on-device, zero data collection)
- [x] `MainActivity` set to `android:exported="false"`
- [x] R8 minification, resource shrinking, and `proguard-rules.pro` verified (keeps `VolumeMapperTileService`)
- [ ] Sign release `.aab` with your upload keystore (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) before uploading to Play Console
