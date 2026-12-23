# Release checklist

## v1.0.0 (planned)

- [x] Android debug APK builds in GitHub Actions.
- [ ] Run game logic and UI tests successfully.
- [ ] Install the APK on a supported Android device; play several sectors and test sonar, sound, pause, restart and exit behavior.
- [ ] Check the merged manifest and APK for secrets and unexpected permissions.
- [ ] Verify dependency and asset licenses; include required third-party notices in any distribution.
- [ ] Configure secure release signing without committing signing keys or passwords.
- [ ] Build and verify the production-signed APK, record its SHA-256 checksum, then create a GitHub release and attach it.

The existing [Actions builds](https://github.com/GouravBi03/Echo/actions/workflows/build-apk.yml) produce debug APKs. Do not present them as production-signed releases.
