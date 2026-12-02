@echo off
rem Comprueba que Enigmessage funciona en este equipo (no toca tus datos)
"%~dp0runtime\bin\java.exe" -Xss2m "-Dskiko.library.path=%~dp0app" "-Dcompose.application.resources.dir=%~dp0resources" -cp "%~dp0app\desktop.jar" com.enigmessage.desktop.PrincipalKt --autotest --tor
pause
