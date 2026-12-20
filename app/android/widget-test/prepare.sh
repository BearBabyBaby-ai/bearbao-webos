#!/usr/bin/env bash
set -euo pipefail
cd app/android
npm install --no-audit --no-fund
mkdir -p www
cp ../loader.html www/index.html
npx cap add android
cp MainActivity.java android/app/src/main/java/com/bearbaby/webos/MainActivity.java
bash widget/install.sh
npx cap sync android
mkdir -p android/app/src/androidTest/java/com/bearbaby/webos
cp widget-test/WidgetLayoutTest.java android/app/src/androidTest/java/com/bearbaby/webos/
python3 - <<'PY'
from pathlib import Path
p=Path('android/app/build.gradle')
s=p.read_text().replace('androidx.test.runner.AndroidJUnitRunner','androidx.test.runner.AndroidJUnitRunner')
if 'testInstrumentationRunner' not in s:
 s=s.replace('defaultConfig {','defaultConfig {\n        testInstrumentationRunner "androidx.test.runner.AndroidJUnitRunner"',1)
s+='\ndependencies { androidTestImplementation "androidx.test:runner:1.5.2"; androidTestImplementation "androidx.test.ext:junit:1.1.5" }\n'
p.write_text(s)
PY
cd android
chmod +x gradlew
./gradlew assembleDebug assembleDebugAndroidTest --no-daemon
