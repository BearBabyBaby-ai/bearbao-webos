#!/bin/bash
# 在 Android 模擬器裝 APK，實際按手機返回鍵測試（查詢後按返回鍵要回首頁、在首頁再按才離開）
APK="$1"; LB="$2"; OUT="shots/$LB"; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
PKG=com.bearbaby.webos
cdp(){ node "$D/cdp.mjs" "$1"; }
fg(){ adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -o "[a-z.]*/[A-Za-z.]*" | head -1; }
shot(){ adb exec-out screencap -p > "$OUT/$1.png"; }
ST='(()=>{const R=document.documentElement,vt=document.getElementById("vt");return {vt:vt?vt.textContent:null,m:R.classList.contains("m"),mo:R.classList.contains("mo"),cards:[...document.querySelectorAll("#dv .card .t")].map(e=>e.textContent)}})()'
ASK(){ cdp "(()=>{const q=document.getElementById('q');q.value='$1';document.getElementById('qf').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));return 'sent'})()"; }
adb uninstall $PKG >/dev/null 2>&1
adb install "$APK" || { echo "::error::$LB 安裝失敗"; exit 1; }
adb shell am start -W -n $PKG/.MainActivity
sleep 35
SOCK=$(adb shell cat /proc/net/unix | grep -o 'webview_devtools_remote_[0-9]*' | head -1)
adb forward --remove-all; adb forward tcp:9222 localabstract:$SOCK
H0=$(cdp "$ST"); echo "HOME $H0"; shot 0_home
R=""
for Q in 龍德宮 AE361 明天天氣 青螺濕地; do
  ASK "$Q" >/dev/null; sleep 6; S1=$(cdp "$ST"); shot "1_$Q"
  adb shell input keyevent 4; sleep 3; F=$(fg); S2=$(cdp "$ST" 2>/dev/null || echo GONE); shot "2_${Q}_back"
  echo "Q=$Q AFTER_QUERY=$S1 | BACK -> fg=$F state=$S2"
  case "$F" in *$PKG*) case "$S2" in *'"vt":"顯示區"'*'"mo":false'*) R="$R $Q:回首頁";; *) R="$R $Q:沒回首頁";; esac;; *) R="$R $Q:跳離APP";; esac
done
adb shell input keyevent 4; sleep 3; F=$(fg); shot 3_home_back
case "$F" in *$PKG*) R="$R 首頁再按:還在APP";; *) R="$R 首頁再按:離開APP";; esac
echo "::notice title=返回鍵實測 $LB::$R"
echo "RESULT $LB $R"
