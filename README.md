# RSS SwiftTunnel

Android VPN application by Razeen Smart Solution.

## Build a debug APK

The repository includes a GitHub Actions workflow:

- Workflow: **Android APK Build**
- Trigger: push to `main` or manual dispatch
- Gradle task: `assembleDebug`
- Artifact: `RSS-SwiftTunnel-debug-APK`
- Artifact retention: 3 days

After a successful run, download the APK from the workflow run's **Artifacts** section.

## Local build

```bash
chmod +x ./gradlew
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/`.
