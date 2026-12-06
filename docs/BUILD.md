# Build

## macOS backend tests

```bash
.venv/bin/pip install -r requirements.txt
.venv/bin/pytest -q
```

## Android debug APK

On macOS, install JDK 17 and ensure the Android SDK is configured:

```bash
brew install --cask temurin@17
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
java -version
```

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

## Create a local release keystore

Generate a signing keystore outside the repository:

```bash
mkdir -p "$HOME/.android-keystores"
keytool -genkeypair \
  -v \
  -keystore "$HOME/.android-keystores/macdroid-release.jks" \
  -alias macdroid \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

Enter the keystore and key passwords interactively. Do not commit these passwords or the `.jks` file.

Configure the Gradle signing environment only in the current shell:

```bash
export MACDROID_KEYSTORE_PATH="$HOME/.android-keystores/macdroid-release.jks"
read -rsp "Keystore password: " MACDROID_KEYSTORE_PASSWORD; echo
export MACDROID_KEYSTORE_PASSWORD
export MACDROID_KEY_ALIAS="macdroid"
read -rsp "Key password: " MACDROID_KEY_PASSWORD; echo
export MACDROID_KEY_PASSWORD
```

Build and verify the signed release:

```bash
cd android
./gradlew clean assembleRelease
"$ANDROID_HOME/build-tools/36.1.0/apksigner" verify \
  --verbose \
  app/build/outputs/apk/release/app-release.apk
```
