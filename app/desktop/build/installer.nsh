; 安裝、更新、解除安裝前：自動強制關掉從熊寶WebOS 安裝資料夾執行的所有程序（含背景殘留，右下角沒有圖示的也算；用系統管理員開的會跳一次 Windows 權限確認），不再跳「熊寶WebOS 無法關閉」
; 做法同 Surge（1.0.49、1.0.50）；只認安裝資料夾裡的程式，別的程式不動
!macro webosStop
  InitPluginsDir
  File "/oname=$PLUGINSDIR\stop-webos.ps1" "${BUILD_RESOURCES_DIR}\stop-webos.ps1"
  Push $0
  Push $1
  ReadRegStr $0 HKCU "${INSTALL_REGISTRY_KEY}" InstallLocation
  ReadRegStr $1 HKLM "${INSTALL_REGISTRY_KEY}" InstallLocation
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_DIR1", t "$INSTDIR")'
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_DIR2", t r0)'
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_DIR3", t r1)'
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_EXE", t "${APP_EXECUTABLE_FILENAME}")'
  StrCpy $0 "-Ui"
  ${if} ${Silent}
    StrCpy $0 ""
  ${endIf}
  nsExec::Exec `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "$PLUGINSDIR\stop-webos.ps1" $0`
  Pop $0
  StrCpy $R0 $0
  Pop $1
  Pop $0
!macroend

!macro customCheckAppRunning
  ${if} ${isUpdated}
    Sleep 1300 ; 自動更新時熊寶WebOS 正在自己結束，先等它
  ${endIf}
  StrCpy $R1 0
  ${do}
    !insertmacro webosStop
    ${if} $R0 == 0
      ${break}
    ${endIf}
    ${if} $R0 != 3
      ; PowerShell 不能用時改用 taskkill
      nsExec::Exec `"$SYSDIR\cmd.exe" /c taskkill /f /t /im "${APP_EXECUTABLE_FILENAME}" /fi "USERNAME eq %USERNAME%"`
      Pop $R0
      Sleep 1500
      ${break}
    ${endIf}
    IntOp $R1 $R1 + 1
    ${if} $R1 > 1
      !ifndef BUILD_UNINSTALLER
        ${break} ; 安裝時關不掉也不卡住：後面會把舊檔案移開再裝
      !endif
      MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "$(appCannotBeClosed)" /SD IDCANCEL IDRETRY +2
      Quit
    ${endIf}
  ${loop}
!macroend

; 舊版解除失敗時不再跳「無法解除安裝舊的應用程式檔案」：把舊檔案移開，直接覆蓋安裝（scripts/fix-nsis.js 把它接進 electron-builder 範本）
; 連移開都不行（別的程式鎖住）才停下來，寫出是哪個程式；按取消時舊版維持原樣
!macro webosClearOld
  File "/oname=$PLUGINSDIR\clear-old.ps1" "${BUILD_RESOURCES_DIR}\clear-old.ps1"
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_OLD", t "$installationDir")'
  System::Call 'kernel32::SetEnvironmentVariable(t "WEBOS_EXE", t "${APP_EXECUTABLE_FILENAME}")'
  ${do}
    nsExec::Exec `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "$PLUGINSDIR\clear-old.ps1" -Out "$PLUGINSDIR\busy.txt"`
    Pop $R0
    ${if} $R0 != 4
      ${break}
    ${endIf}
    StrCpy $R1 ""
    FileOpen $R2 "$PLUGINSDIR\busy.txt" r
    ${do}
      ClearErrors
      FileReadUTF16LE $R2 $R3
      ${if} ${Errors}
        ${break}
      ${endIf}
      StrCpy $R1 "$R1$R3"
    ${loop}
    FileClose $R2
    MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "舊版的檔案正在被別的程式使用，關掉下面的程式再按「重試」：$\r$\n$\r$\n$R1" /SD IDCANCEL IDRETRY +3
    SetErrorLevel 2
    Quit
    !insertmacro webosStop
  ${loop}
  StrCpy $R0 0
  ClearErrors
!macroend

; 裝給所有使用者時，真正安裝的是提升權限後的那一個安裝程式，內建檢查會跳過，在這裡補
!macro customInit
  ${if} ${UAC_IsInnerInstance}
    !insertmacro webosStop
  ${endIf}
!macroend

; 安裝或更新完成：安裝程式結束後把下載的安裝檔刪掉（做法同 Surge）
!macro customInstall
  ExecShell "open" "$SYSDIR\cmd.exe" '/d /c for /l %i in (1,1,600) do @if exist "$EXEPATH" (del /f /q "$EXEPATH" 2>nul & ping -n 2 127.0.0.1 >nul) else exit' SW_HIDE
!macroend
