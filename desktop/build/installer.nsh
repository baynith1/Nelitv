; NeliPlay Windows NSIS Branded Installer Hooks
; Preserves %APPDATA%\NeliPlay (settings, encrypted DPAPI session, library, download metadata) on upgrades.
; Explicitly avoids creating any Windows auto-start registry entry.

!macro customInstall
  ; Guarantee no auto-start registry key is created on Windows boot
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "NeliPlay"
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "com.nelitv.neliplay.desktop"
!macroend

!macro customUnInstall
  ; Ask user cleanly during uninstall whether to remove or preserve settings & download metadata
  MessageBox MB_YESNO|MB_ICONQUESTION "Would you also like to remove your NeliPlay desktop settings, watch history, and download metadata?$\r$\n$\r$\nYour downloaded video files in your chosen download folder will NOT be deleted." IDNO keepUserData
    RMDir /r "$APPDATA\NeliPlay"
  keepUserData:
!macroend
