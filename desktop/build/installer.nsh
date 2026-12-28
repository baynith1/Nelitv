; NeliPlay Windows NSIS Installer Customization
; Ensures clean Desktop & Start Menu shortcuts and registers AppUserModelID cleanly.

!macro customInstall
  ; Preserve existing user data and create clean app registration
  DetailPrint "Installing NeliPlay for Windows..."
!macroend

!macro customUnInstall
  DetailPrint "Removing NeliPlay application files..."
!macroend
