#!/bin/bash
# 新版 APK 與舊版 1.2.1 各測一次（舊版只當對照）
for f in new/*.apk; do bash app/test/backtest.sh "$f" 新版; done
for f in old/*.apk; do [ -f "$f" ] && bash app/test/backtest.sh "$f" 舊版1.2.1; done
exit 0
