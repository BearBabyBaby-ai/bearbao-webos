#!/usr/bin/env bash
# 把「熊寶貼心提醒」桌面小工具、鎖屏月曆、背景通知裝進 WebOS 手機 APP（在 app/android 目錄執行，npx cap add android 之後）
set -e
A=android/app/src/main
J=$A/java/com/bearbaby/webos
R=$A/res
cp widget/*.java "$J/"
mkdir -p "$R/layout" "$R/xml" "$R/values" "$R/drawable"
cp widget/reminder_widget_fixed.xml widget/widget_item.xml widget/widget_week.xml widget/widget_empty.xml widget/widget_conditions.xml widget/widget_conditions_wide.xml widget/widget_item_wide.xml "$R/layout/"
cp widget/reminder_widget_info.xml "$R/xml/"
cp widget/widget_strings.xml "$R/values/"
shape() { printf '<?xml version="1.0" encoding="utf-8"?>\n<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n    <solid android:color="%s" />%s\n    <corners android:radius="%sdp" />\n</shape>\n' "$1" "$2" "$3"; }
while read -r k bg line tide wx; do
  shape "$bg" "$(printf '\n    <stroke android:width="1dp" android:color="%s" />' "$line")" 22 > "$R/drawable/widget_bg_$k.xml"
  shape "$tide" "" 14 > "$R/drawable/widget_tide_$k.xml"
  shape "$wx" "" 14 > "$R/drawable/widget_wx_$k.xml"
done <<'PAL'
dawn #FFFFF8EA #66E0B277 #FFDDF1E9 #FFFBE8CF
day #FFF1FAF6 #662FAE97 #FFD5EFE6 #FFFCF0D2
dusk #FF24403D #66E8B877 #FF1B5249 #FF55432E
night #FF12302E #663FBFA6 #FF1A4642 #FF3B3628
PAL
while read -r k cell blank today; do   # 月曆格底色，和 WidgetData.java 的 cell、blank、todayBg 相同
  shape "$cell" "" 4 > "$R/drawable/widget_cell_$k.xml"
  shape "$blank" "" 4 > "$R/drawable/widget_blank_$k.xml"
  shape "$today" "" 4 > "$R/drawable/widget_today_$k.xml"
done <<'PAL'
dawn #FFFFFFFF #80F3E6CF #FF16806D
day #FFFFFFFF #80DCEFE7 #FF16806D
dusk #FF31524E #402F504C #FF8FDCC8
night #FF1F4441 #40234A46 #FF8FDCC8
PAL
M=$A/AndroidManifest.xml
python3 - "$M" <<'PY'
import sys
p=sys.argv[1];s=open(p,encoding='utf-8').read()
app='''        <receiver android:name=".ReminderWidget" android:exported="false" android:label="@string/widget_name">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
            </intent-filter>
            <meta-data android:name="android.appwidget.provider" android:resource="@xml/reminder_widget_info" />
        </receiver>
        <receiver android:name=".LockCalReceiver" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>
        <activity android:name=".AreaPickerActivity" android:exported="false" android:excludeFromRecents="true" android:noHistory="true" android:taskAffinity="" android:theme="@android:style/Theme.Translucent.NoTitleBar" />
    </application>'''
assert s.count('</application>')==1
s=s.replace('    </application>',app) if '    </application>' in s else s.replace('</application>',app)
perm=''.join('    <uses-permission android:name="android.permission.%s" />\n'%x for x in ['RECEIVE_BOOT_COMPLETED','SET_WALLPAPER','POST_NOTIFICATIONS','ACCESS_COARSE_LOCATION','ACCESS_FINE_LOCATION','CAMERA'] if 'android.permission.%s"'%x not in s)
s=s.replace('</manifest>',perm+'</manifest>')
open(p,'w',encoding='utf-8').write(s)
PY
grep -q 'ReminderWidget' "$M"
grep -q 'RECEIVE_BOOT_COMPLETED' "$M"
grep -q 'launchMode' "$M" || true
echo "小工具已裝入"

