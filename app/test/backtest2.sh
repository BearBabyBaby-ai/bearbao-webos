#!/bin/bash
# 手機 APP 返回鍵深度實測：裝 APK，在畫面上實際點擊，再按手機返回鍵（或手勢返回），逐層確認
APK="$1"; LB="$2"; MODE_NAV="${3:-key}"; OUT="shots/$LB-$MODE_NAV"; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"; PKG=com.bearbaby.webos
cdp(){ node "$D/cdp.mjs" "$1"; }
fg(){ adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -o "[a-z.]*/[A-Za-z.]*" | head -1; }
shot(){ adb exec-out screencap -p > "$OUT/$1.png"; }
ST='(()=>{const R=document.documentElement,on=document.querySelector(".item.on"),dv=document.getElementById("dv");return {vt:document.getElementById("vt").textContent,mo:R.classList.contains("mo"),item:on?on.textContent:"",dv:(dv.innerText||"").replace(/\s+/g," ").slice(0,40),cs:(document.getElementById("cs")||{}).textContent,bl:(window.__BL||[]).slice(-3)}})()'
WX=0; WY=0
webview_off(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; local b; b=$(adb shell cat /sdcard/u.xml | grep -o 'class="android.webkit.WebView"[^>]*bounds="\[[0-9]*,[0-9]*\]' | head -1 | grep -o '\[[0-9]*,[0-9]*\]$'); WX=$(echo "$b" | tr -d '[]' | cut -d, -f1); WY=$(echo "$b" | tr -d '[]' | cut -d, -f2); WX=${WX:-0}; WY=${WY:-0}; echo "WEBVIEW OFFSET $WX,$WY"; }
# 真的在螢幕上點：先捲到看得到，再換算成螢幕座標用 adb 點
tap(){ local r; r=$(cdp "(()=>{const e=$1;if(!e)return 'NONE';e.scrollIntoView({block:'center'});const b=e.getBoundingClientRect(),p=devicePixelRatio;return Math.round((b.left+b.width/2)*p)+' '+Math.round((b.top+b.height/2)*p)})()" | tr -d '"'); if [ "$r" = "NONE" ] || [ -z "$r" ]; then echo "TAP-NOTFOUND $1"; return 1; fi; sleep 0.6; r=$(cdp "(()=>{const e=$1;const b=e.getBoundingClientRect(),p=devicePixelRatio;return Math.round((b.left+b.width/2)*p)+' '+Math.round((b.top+b.height/2)*p)})()" | tr -d '"'); set -- $r; adb shell input tap $(( $1 + WX )) $(( $2 + WY )); sleep 4; }
ask(){ tap 'document.getElementById("q")'; adb shell input text "$1" >/dev/null 2>&1; cdp "(()=>{const q=document.getElementById('q');if(q.value!=='$1')q.value='$1';document.getElementById('qf').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));return 1})()" >/dev/null; sleep 6; adb shell input keyevent 111 >/dev/null 2>&1; sleep 1; }
back(){ if [ "$MODE_NAV" = gesture ]; then local W H; W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); H=${W#*x}; adb shell input swipe 2 $((H/2)) $(( ${W%x*}/2 )) $((H/2)) 150; else adb shell input keyevent 4; fi; sleep 3; }
home(){ cdp "(()=>{let n=0;while(n<60&&window.__wbBack&&window.__wbBack()!=='exit')n++;return n})()" >/dev/null; sleep 2; }
R=""; N=0
step(){ N=$((N+1)); local name="$1" want="$2"; back; local F S; F=$(fg); S=$(cdp "$ST" 2>/dev/null || echo GONE); shot "$(printf %02d $N)_$name"; echo "STEP $name want=$want fg=$F state=$S"
  case "$F" in *$PKG*) ;; *) R="$R | $name:跳離APP(要$want)"; echo "::error title=$LB $MODE_NAV::$name 跳離APP"; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 25; relink; return;; esac
  if echo "$S" | grep -q "$want"; then R="$R | $name:OK"; else R="$R | $name:不對(要$want)"; fi; }
relink(){ SOCK=$(adb shell cat /proc/net/unix | grep -o 'webview_devtools_remote_[0-9]*' | head -1); adb forward --remove-all; adb forward tcp:9222 localabstract:$SOCK; cdp "(()=>{if(!window.__BLW){const o=window.__wbBack;window.__wbBack=function(){const r=o();(window.__BL=window.__BL||[]).push(r);return r};window.__BLW=1}return typeof o})()"; }
[ "$MODE_NAV" = gesture ] && { adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural; sleep 3; }
adb uninstall $PKG >/dev/null 2>&1
adb install "$APK" || { echo "::error::$LB 安裝失敗"; exit 1; }
adb shell am start -W -n $PKG/.MainActivity; sleep 35; relink; webview_off
echo "HOME $(cdp "$ST")"; shot 00_home
HOMEST='"vt":"顯示區","mo":false,"item":""'
# 1 查詢後返回
ask 龍德宮; step q_back "$HOMEST"
# 2 查詢 → 點一筆 → 返回回清單 → 返回回首頁
home; ask 鎖港; tap 'document.querySelector("#dv tr[data-k],#dv .card,#dv tr.rw,#dv tbody tr:nth-child(2)")'; echo "DETAIL $(cdp "$ST")"; step q_detail_back '"mo":true'; step q_list_back "$HOMEST"
# 3 項目：收支、地圖、電影取景、元宵路線、做報價
for I in 0 1 2 3 4; do home; tap "document.querySelector('.item[data-i=\"$I\"]')"; echo "ITEM$I $(cdp "$ST")"; step item${I}_back "$HOMEST"; done
# 4 電影取景換作品 → 返回回第一部 → 返回回首頁
home; tap "document.querySelector('.item[data-i=\"4\"]')"; tap 'document.querySelectorAll("#dv .fw,#dv [data-w],#dv .wk")[1]'; echo "FILM2 $(cdp "$ST")"; step film_switch_back '"mo":true'; step film_home "$HOMEST"
# 5 近期活動點一筆 → 返回
home; tap 'document.querySelector("#ul .ri")'; echo "EV $(cdp "$ST")"; step ev_back '"mo":false'
# 6 當日資訊點一筆 → 返回
home; tap 'document.querySelector("#dl .di")'; echo "DI $(cdp "$ST")"; step di_back '"mo":false'
# 7 看路線 → 返回回結果 → 返回回首頁
home; ask 海豚灣戀人; tap 'document.querySelector("#dv .rtb")'; echo "RT $(cdp "$ST")"; step rt_back '"mo":true'; step rt_home "$HOMEST"
# 8 首頁再按返回 → 離開 APP
home; back; F=$(fg); case "$F" in *$PKG*) R="$R | 首頁再按:還在APP";; *) R="$R | 首頁再按:離開APP(正確)";; esac
adb logcat -d | grep -iE "chromium|Console|webos" | tail -60 > "$OUT/logcat.txt"
echo "::notice title=返回鍵深度實測 $LB $MODE_NAV::$R"; echo "RESULT $LB $MODE_NAV $R"
