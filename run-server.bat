@echo off
title VKU Online Conference - SERVER
echo ========================================================
echo   KHOI DONG MAY CHU HOI THAO TRUC TUYEN VKU (SERVER)
echo ========================================================
echo.

set "JAVA_EXE=java"
if exist "C:\Program Files\Java\jdk-23\bin\java.exe" (
    set "JAVA_EXE=C:\Program Files\Java\jdk-23\bin\java.exe"
) else if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" (
        set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
    )
)

echo [OK] Dang su dung Java: "%JAVA_EXE%"
echo.

if exist "vku-conference.jar" (
    echo [OK] Dang khoi chay Server Dashboard tu vku-conference.jar...
    "%JAVA_EXE%" -cp "vku-conference.jar" vn.vku.dacs4.server.ServerMain
    goto end
)

if exist "target\vku-online-conference-1.0.0.jar" (
    echo [OK] Dang khoi chay Server Dashboard tu target...
    "%JAVA_EXE%" -cp "target\vku-online-conference-1.0.0.jar" vn.vku.dacs4.server.ServerMain
    goto end
)

echo [LOI] Khong tim thay file vku-conference.jar hoac target\vku-online-conference-1.0.0.jar!
pause

:end
pause
