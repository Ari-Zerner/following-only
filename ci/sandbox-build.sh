set -euo pipefail
cd /vercel/work
if ! java -version 2>&1 | grep -q '"17'; then
  if command -v apt-get >/dev/null; then sudo apt-get update -qq && sudo apt-get install -y -qq openjdk-17-jdk-headless unzip >/dev/null
  else sudo dnf install -y -q java-17-amazon-corretto-devel unzip >/dev/null; fi
fi
export ANDROID_HOME=$PWD/sdk; mkdir -p $ANDROID_HOME/cmdline-tools
curl -sSLo ct.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip -q ct.zip -d $ANDROID_HOME/cmdline-tools && mv $ANDROID_HOME/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest
yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null 2>&1 || true
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-35" "build-tools;35.0.0" >/dev/null
curl -sSLo g.zip https://services.gradle.org/distributions/gradle-8.10.2-bin.zip && unzip -q g.zip
cd following-only
export VERSION_CODE=${VERSION_CODE:-1} VERSION_NAME=0.1.${VERSION_CODE:-1}
../gradle-8.10.2/bin/gradle --no-daemon -q :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :fixture:assembleDebug 2>&1 | tail -40
mkdir -p ../out && cp app/build/outputs/apk/release/*.apk app/build/outputs/apk/debug/*.apk fixture/build/outputs/apk/debug/*.apk ../out/
cp -r app/build/test-results ../out/ 2>/dev/null || true
ls -la ../out
