# RSS SwiftTunnel

Android VPN application by Razeen Smart Solution.

## Build a debug APK on GitHub Actions

GitHub requires the `workflow` OAuth scope to push files under `.github/workflows/`.
To enable automated APK builds, open your repository on GitHub and create
`.github/workflows/android-apk.yml` via **Actions → New workflow** (or push it
from a local terminal using a token with `workflow` scope):

```yaml
name: Android APK Build

on:
  push:
    branches: [main]
  workflow_dispatch:

permissions:
  contents: read

concurrency:
  group: android-apk-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    name: Build debug APK
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - name: Checkout source
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'

      - name: Set up Android SDK
        uses: android-actions/setup-android@v4
        with:
          packages: 'platform-tools'

      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v6
        with:
          cache-provider: basic

      - name: Ensure debug keystore exists
        run: |
          if [ ! -f debug.keystore ]; then
            keytool -genkeypair -v -keystore debug.keystore \
              -storepass android -alias androiddebugkey -keypass android \
              -keyalg RSA -keysize 2048 -validity 10000 \
              -dname "CN=Android Debug,O=Android,C=US"
          fi

      - name: Build APK
        run: |
          chmod +x ./gradlew
          ./gradlew assembleDebug --no-daemon

      - name: Upload APK
        uses: actions/upload-artifact@v4
        with:
          name: RSS-SwiftTunnel-debug-APK
          path: app/build/outputs/apk/debug/*.apk
          if-no-files-found: error
          retention-days: 3
```

After a successful run, download the APK from the workflow run's **Artifacts** section.

## Local build

```bash
chmod +x ./gradlew
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/`.


CI uses the Android SDK preinstalled on GitHub-hosted Ubuntu runners.
