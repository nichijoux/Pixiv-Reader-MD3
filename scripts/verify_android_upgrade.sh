#!/usr/bin/env bash
# 仅用于全新、无个人数据的 CI 模拟器，禁止在已有安装上播种测试数据。
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]]
[[ "$(adb shell getconf PAGE_SIZE | tr -d '\r')" == "16384" ]]
[[ -z "$(adb shell pm list packages com.pixiv.reader)" ]]
adb shell setprop bionic.linker.16kb.app_compat.enabled false
adb shell setprop pm.16kb.app_compat.disabled true
base="$RUNNER_TEMP/pixiv-android-baseline"
mkdir -p "$base"
git archive v0.9.0 | tar -x -C "$base"

install_and_check() {
    local path=$1 code=$2 mode=$3
    (cd "$path" && bash gradlew :app:assembleDebug "-PversionCode=$code" --console=plain)
    adb install -r "$path/app/build/outputs/apk/debug/app-x86_64-debug.apk"
    if [[ "$mode" == seed ]]; then
        adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    fi
    adb shell am instrument -w -e upgradePhase "$mode" \
        -e class com.pixiv.reader.app.UpgradeContractTest \
        com.pixiv.reader.test/androidx.test.runner.AndroidJUnitRunner | tee "$RUNNER_TEMP/upgrade-$mode.log"
    grep -Fq "OK (1 test)" "$RUNNER_TEMP/upgrade-$mode.log"
}

bash gradlew :app:assembleDebugAndroidTest --console=plain
install_and_check "$base" 900999 seed
install_and_check . 901101 candidate
install_and_check "$base" 901102 recovery
