; NeliPlay Windows Desktop NSIS Custom Hooks
; Preserves user preferences, encrypted session, celebration cache, and download metadata across updates.
; Does NOT register Windows boot auto-start.

!macro customInstall
  DetailPrint "Installing NeliPlay Windows Desktop..."
!macroend

!macro customUnInstall
  DetailPrint "Removing NeliPlay Windows Desktop binaries while keeping user Downloads intact..."
!macroend
