#!/bin/bash
# 手機 APP 返回鍵＋一鍵複製實測：裝指定版本 APK，載入要測的新版首頁，在畫面上實際點擊、按手機返回鍵，逐層確認
APK="$1"; LB="$2"; PAGE="$3"; OUT="shots/$LB"; mkdir -p "$OUT"
D="$(pwd)/app/test"; PKG=com.bearbaby.webos
cdp(){ node "$D/cdp.mjs" "$1"; }
fg(){ adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -o "[a-z.]*/[A-Za-z.]*" | head -1; }
shot(){ adb exec-out screencap -p > "$OUT/$1.png"; }
ST='(()=>{const R=document.documentElement,on=document.querySelector(".item.on"),dv=document.getElementById("dv");return {vt:document.getElementById("vt").textContent,mo:R.classList.contains("mo"),item:on?on.textContent:"",dv:(dv.innerText||"").replace(/\s+/g," ").slice(0,40),bl:(window.__BL||[]).slice(-3)}})()'
WX=0; WY=0; R=""; N=0
waitpage(){ local i; for i in $(seq 1 40); do SOCK=$(adb shell cat /proc/net/unix | grep -o 'webview_devtools_remote_[0-9]*' | head -1); if [ -n "$SOCK" ]; then adb forward --remove-all >/dev/null; adb forward tcp:9222 localabstract:$SOCK >/dev/null; local s; s=$(cdp "$1" 2>/dev/null); case "$s" in *true*) echo "READY $i"; return 0;; esac; fi; sleep 3; done; echo "::error::$LB 頁面沒載入"; return 1; }
wrap(){ cdp "(()=>{if(!window.__BLW){const o=window.__wbBack;window.__wbBack=function(){const r=o();(window.__BL=window.__BL||[]).push(r);return r};window.__BLW=1}return typeof o})()" >/dev/null; }
webview_off(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; local b; b=$(adb shell cat /sdcard/u.xml | grep -o 'class="android.webkit.WebView"[^>]*bounds="\[[0-9]*,[0-9]*\]' | head -1 | grep -o '\[[0-9]*,[0-9]*\]$'); WX=$(echo "$b" | tr -d '[]' | cut -d, -f1); WY=$(echo "$b" | tr -d '[]' | cut -d, -f2); case "$WX" in ''|*[!0-9]*) WX=0;; esac; case "$WY" in ''|*[!0-9]*) WY=0;; esac; echo "WEBVIEW OFFSET $WX,$WY"; }
pos(){ cdp "(()=>{const e=$1;if(!e)return 'NONE';const b=e.getBoundingClientRect(),p=devicePixelRatio;return Math.round((b.left+b.width/2)*p)+' '+Math.round((b.top+b.height/2)*p)})()" | tr -d '"'; }
tap(){ local r; r=$(cdp "(()=>{const e=$1;if(!e)return 'NONE';e.scrollIntoView({block:'center'});return 'ok'})()" | tr -d '"'); if [ "$r" != "ok" ]; then echo "TAP-NOTFOUND $1"; return 1; fi; sleep 0.8; r=$(pos "$1"); set -- $r; case "$1" in ''|*[!0-9]*) echo "TAP-BAD $r"; return 1;; esac; adb shell input tap $(( $1 + WX )) $(( $2 + WY )); sleep 4; }
ask(){ cdp "(()=>{const q=document.getElementById('q');q.value='$1';document.getElementById('qf').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));q.blur();return 1})()" >/dev/null; sleep 7; }
home(){ cdp "(()=>{let n=0;while(n<60&&window.__wbBack&&window.__wbBack()!=='exit')n++;return n})()" >/dev/null; sleep 2; }
back(){ adb shell input keyevent 4; sleep 3; }
HOMEST='"vt":"顯示區","mo":false,"item":""'
step(){ N=$((N+1)); local name="$1" want="$2"; back; local F S; F=$(fg); S=$(cdp "$ST" 2>/dev/null || echo GONE); shot "$(printf %02d $N)_$name"; echo "STEP $name want=$want fg=$F state=$S"
  case "$F" in *$PKG*) ;; *) R="$R | $name:跳離APP"; echo "::error title=$LB::$name 跳離APP"; adb logcat -d -t 300 | grep -iE "webos|chromium|AndroidRuntime|FATAL|ActivityTaskManager|crash|died" | tail -40 | sed "s/^/LOG /"; adb shell am start -W -n $PKG/.MainActivity >/dev/null; waitpage 'typeof window.__wbBack=="function"'; inject; return;; esac
  if echo "$S" | grep -q "$want"; then R="$R | $name:OK"; else R="$R | $name:不對"; fi; }
inject(){ cdp "fetch('$PAGE?t='+Date.now(),{cache:'no-store'}).then(r=>r.text()).then(h=>{h=h.replace(/<head>/i,'<head><base href=\"https://raw.githubusercontent.com/BearBabyBaby-ai/bearbao-webos/main/\">');window.__H=h;setTimeout(()=>{document.open();document.write(window.__H);document.close()},100);return h.length})" ; sleep 3; waitpage 'typeof window.__wbCp=="object"&&document.querySelectorAll(".item").length>0'; sleep 20; wrap; }
adb uninstall $PKG >/dev/null 2>&1
adb install "$APK" || { echo "::error::$LB 安裝失敗"; exit 1; }
adb shell am start -W -n $PKG/.MainActivity; sleep 10
waitpage 'typeof window.__wbBack=="function"&&document.querySelectorAll(".item").length>0'
inject; webview_off
echo "HOME $(cdp "$ST")"; shot 00_home
# 0 輸入框中文：查不到東西（要連線密碼時）輸入框仍是一般文字欄，中文輸入法能用；打中文當查詢；返回會取消等密碼
imet(){ adb shell dumpsys input_method | grep -oE "mInputShown=[a-z]+|inputType=0x[0-9a-f]+ imeOptions|EditorInfo\{[^}]{0,80}" | tr '\n' ' ' | head -c 600; }
QS='(()=>{const q=document.getElementById("q");return q.type+"|"+q.className+"|"+q.placeholder+"|focus="+(document.activeElement===q)})()'
unf(){ cdp "(()=>{document.getElementById('q').blur();return 1})()" >/dev/null; sleep 2; }
home; tap "document.getElementById('q')"; echo "IME_HOME $(imet) Q=$(cdp "$QS")"; shot ime_home; unf
home; ask 風華; echo "PWPROMPT $(cdp "$ST") Q=$(cdp "$QS")"; tap "document.getElementById('q')"; sleep 2; echo "IME_PW $(imet) Q=$(cdp "$QS")"; shot ime_pw; unf
cdp "(()=>{const q=document.getElementById('q');q.value='天后宮';q.dispatchEvent(new Event('input'));document.getElementById('qf').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));q.blur();return 1})()" >/dev/null; sleep 6
echo "ZH_IN_PW $(cdp "$ST") Q=$(cdp "$QS")"
home; ask 風華; step pw_back "$HOMEST"; echo "PW_BACK Q=$(cdp "$QS")"
home; ask 風華; tap "document.getElementById('q')"; sleep 2; back; echo "PW_KB_BACK1 fg=$(fg) $(cdp "$ST") Q=$(cdp "$QS")"; step pw_kb_back2 "$HOMEST"
# 1 Banner 分海、航班、天氣：點開 → 返回回首頁
for K in qTide qFl qWx qFl qFl; do home; tap "document.getElementById('$K')"; echo "$K $(cdp "$ST")"; shot "q_$K"
  [ $K = qTide ] && echo "TIDEFIT $(cdp "(()=>{const t=document.querySelector('#dv table');if(!t)return 'no table';const d=document.getElementById('dv').getBoundingClientRect(),r=t.getBoundingClientRect();return t.className+' tableRight='+Math.round(r.right)+' dvRight='+Math.round(d.right)+' innerW='+innerWidth})()")"
  step ${K}_back "$HOMEST"; done
# 2 查詢後返回
home; ask 龍德宮; step q_back "$HOMEST"
# 3 查詢 → 點一筆 → 返回回清單 → 返回回首頁
home; ask 鎖港; echo "LIST $(cdp "$ST")"; tap 'document.querySelector("#dv [data-ri],#dv [data-ii],#dv .res .card")'; echo "DETAIL $(cdp "$ST")"; step q_detail_back '"vt":"鎖港"'; step q_list_back "$HOMEST"
# 4 近期活動、當日資訊點一筆 → 返回回首頁
home; tap 'document.querySelector("#ul .ri")'; echo "EV $(cdp "$ST")"; step ev_back "$HOMEST"
home; tap 'document.querySelectorAll("#dl .di")[1]||document.querySelector("#dl .di")'; echo "DI $(cdp "$ST")"; step di_back "$HOMEST"
# 5 一鍵複製：按鈕要在、按了要成功
home; ask 鎖港; shot cp_list; tap 'document.querySelector("#dv .cpr .cpi")'; shot cp_img_tapped; tap 'document.querySelector("#dv .cpr .cpt")'; echo "CPLAST $(cdp 'window.__wbCp.last()') SIZE $(cdp 'window.__wbCp.img()')"
echo "CLIP $(adb shell cmd clipboard get-primary-clip 2>&1 | head -c 300)"
home; ask 龍德宮; tap 'document.querySelector("#dv .cpr .cpi")'; echo "CPLAST2 $(cdp 'window.__wbCp.last()')"
for Q in 龍德宮 鎖港 明天天氣 AE361 藍調 元宵 今天分海 美食 林投牽罟 天后宮 七美 12/20 生日; do home; ask "$Q"; echo "CP[$Q] row=$(cdp 'window.__wbCp.row()') img=$(cdp 'window.__wbCp.img()') pub=$(cdp 'window.__wbCp.pub().slice(0,500)')"; shot "cp_$Q"; done
# 6 首頁再按返回 → 離開 APP
home; back; F=$(fg); case "$F" in *$PKG*) R="$R | 首頁再按:還在APP";; *) R="$R | 首頁再按:離開APP(正確)";; esac
adb logcat -d | grep -iE "chromium|Console" | tail -40 > "$OUT/logcat.txt"
echo "::notice title=返回鍵與一鍵複製 $LB::$R"; echo "RESULT $LB $R"
