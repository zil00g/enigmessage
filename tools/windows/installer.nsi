; Instalador de Enigmessage para Windows: para el usuario actual, sin pedir administrador.
; Los datos (cifrados) quedan en %APPDATA%\Enigmessage y no se borran al desinstalar.
Unicode true
!include "MUI2.nsh"

!define APP "Enigmessage"
!define UNINST_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Enigmessage"

Name "${APP} ${VERSION}"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\${APP}"
InstallDirRegKey HKCU "Software\${APP}" "InstallDir"
RequestExecutionLevel user
SetCompressor /SOLID lzma
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "${APP}"
VIAddVersionKey "FileDescription" "Instalador de ${APP}"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "© 2026 zil00g"

!define MUI_ICON "${ICON}"
!define MUI_UNICON "${ICON}"
!define MUI_ABORTWARNING
!define MUI_WELCOMEPAGE_TEXT "Mensajería privada de persona a persona por Tor, con cifrado de extremo a extremo.$\r$\n$\r$\nSe instalará solo para tu usuario y no necesita permisos de administrador."
!define MUI_FINISHPAGE_RUN "$INSTDIR\Enigmessage.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Abrir Enigmessage"

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_LICENSE "${LICENSE}"
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Spanish"

Section "Enigmessage"
    SetOutPath "$INSTDIR"
    ; Una instalación anterior se sustituye entera para no dejar archivos viejos mezclados
    RMDir /r "$INSTDIR\app"
    RMDir /r "$INSTDIR\runtime"
    RMDir /r "$INSTDIR\resources"
    RMDir /r "$INSTDIR\licencias"
    File /r "${SRC}\*.*"
    WriteUninstaller "$INSTDIR\Desinstalar.exe"

    CreateDirectory "$SMPROGRAMS\${APP}"
    CreateShortcut "$SMPROGRAMS\${APP}\${APP}.lnk" "$INSTDIR\Enigmessage.exe"
    CreateShortcut "$SMPROGRAMS\${APP}\Desinstalar ${APP}.lnk" "$INSTDIR\Desinstalar.exe"
    CreateShortcut "$DESKTOP\${APP}.lnk" "$INSTDIR\Enigmessage.exe"

    ; Al actualizar sobre una versión anterior el ejecutable comparte ruta, así que Windows
    ; conserva en caché el icono viejo de los accesos directos. Se reconstruye la caché y se
    ; avisa al shell para que el icono nuevo aparezca sin tener que reiniciar la sesión.
    nsExec::Exec '"$SYSDIR\ie4uinit.exe" -show'
    System::Call 'shell32::SHChangeNotify(i 0x08000000, i 0, i 0, i 0)'

    WriteRegStr HKCU "Software\${APP}" "InstallDir" "$INSTDIR"
    WriteRegStr HKCU "${UNINST_KEY}" "DisplayName" "${APP}"
    WriteRegStr HKCU "${UNINST_KEY}" "DisplayVersion" "${VERSION}"
    WriteRegStr HKCU "${UNINST_KEY}" "Publisher" "zil00g"
    WriteRegStr HKCU "${UNINST_KEY}" "DisplayIcon" "$INSTDIR\Enigmessage.exe"
    WriteRegStr HKCU "${UNINST_KEY}" "UninstallString" '"$INSTDIR\Desinstalar.exe"'
    WriteRegDWORD HKCU "${UNINST_KEY}" "NoModify" 1
    WriteRegDWORD HKCU "${UNINST_KEY}" "NoRepair" 1
SectionEnd

Section "Uninstall"
    RMDir /r "$INSTDIR\licencias"
    RMDir /r "$INSTDIR\app"
    RMDir /r "$INSTDIR\runtime"
    RMDir /r "$INSTDIR\resources"
    Delete "$INSTDIR\Enigmessage.exe"
    Delete "$INSTDIR\LEEME.txt"
    Delete "$INSTDIR\autotest.bat"
    Delete "$INSTDIR\Desinstalar.exe"
    RMDir "$INSTDIR"
    Delete "$SMPROGRAMS\${APP}\${APP}.lnk"
    Delete "$SMPROGRAMS\${APP}\Desinstalar ${APP}.lnk"
    RMDir "$SMPROGRAMS\${APP}"
    Delete "$DESKTOP\${APP}.lnk"
    DeleteRegKey HKCU "${UNINST_KEY}"
    DeleteRegKey HKCU "Software\${APP}"
SectionEnd
