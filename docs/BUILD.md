# Build

## macOS backend tests

```bash
.venv/bin/pip install -r requirements.txt
.venv/bin/pytest -q
```

## Android debug APK

```bash
cd android
./gradlew clean assembleDebug
```

Output:

`android/app/build/outputs/apk/debug/app-debug.apk`

## Android release

The project has no embedded signing credentials. A release build can be produced once signing credentials are supplied through Gradle signing configuration:

```bash
cd android
./gradlew assembleRelease
```

Do not add keystore passwords or private key files to source control.
