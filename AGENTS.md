# Sloboard fork notes

- Application id is `slonka.sloboard`, so it installs side-by-side with upstream HeliBoard (`helium314.keyboard`).
- Kotlin packages and namespace stay `helium314.keyboard.*` to keep upstream merges clean.
- SDK lives in `tmp/android-sdk`; point `sdk.dir` there in `local.properties`.
- `tools/release.py` pulls upstream Weblate translations and reapplies the Sloboard name to app-name strings.
- Moving the checkout: update `sdk.dir` in every `local.properties`, then run `git worktree repair`.

## Device installs and app-data backup

- Main settings live in device-protected storage (`/data/user_de/0/<package>/shared_prefs/`), see `DeviceProtectedUtils`.
- Credential-encrypted storage (`/data/user/0/<package>/`) holds dictionaries, clipboard history and the STT library/model.
- Back up both trees before any uninstall on a device.
- `adb exec-out run-as <package> tar -cf - -C /data/user/0/<package> files shared_prefs databases > ce.tar`
- `adb exec-out run-as <package> tar -cf - -C /data/user_de/0/<package> files shared_prefs databases > de.tar`
- Android Auto Backup does not include device-protected storage, so it cannot restore the main settings.
- `pm uninstall -k` keeps the data, but installing a differently signed APK afterwards fails with `UPDATE_INCOMPATIBLE`.
- A full uninstall deletes both trees, so a CE-only backup silently loses all settings.
- Restore both trees after installing, force-stop the app, then re-select the IME.
- Check `lastUpdateTime` from `dumpsys package` to verify an install - `versionName` does not change between builds on this fork.
