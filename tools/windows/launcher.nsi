; Lanzador de Enigmessage: arranca el Java incluido sin mostrar ninguna ventana de consola.
Unicode true
!include "FileFunc.nsh"

Name "Enigmessage"
OutFile "${OUT}"
Icon "${ICON}"
RequestExecutionLevel user
SilentInstall silent
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "Enigmessage"
VIAddVersionKey "FileDescription" "Enigmessage"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "© 2026 zil00g"

Section
    ${GetParameters} $0
    Exec '"$EXEDIR\runtime\bin\javaw.exe" -Xss2m -XX:+DisableAttachMechanism -XX:+UseSerialGC -Xms16m -Xmx384m -XX:TieredStopAtLevel=1 "-Djpackage.app-version=${VERSION}" "-Dcompose.application.resources.dir=$EXEDIR\resources" "-Dskiko.library.path=$EXEDIR\app" -cp "$EXEDIR\app\desktop.jar" com.enigmessage.desktop.PrincipalKt $0'
SectionEnd
