@echo off
rem Conecta el telefono (por USB) y/o el emulador con el sistema web que corre en esta PC.
rem Crea un tunel: el puerto 8001 del dispositivo llega al puerto 8001 de la PC, asi que la app usa
rem http://127.0.0.1:8001/ (apiBaseUrl en local.properties) sin depender del Wi-Fi ni del firewall.
rem Hay que repetirlo cada vez que se conecta el cable, se reinicia el telefono o se enciende el emulador.
setlocal
set "PATH=%LOCALAPPDATA%\Android\Sdk\platform-tools;%PATH%"
set "PUERTO=8001"
set "HAY=0"

for /f "skip=1 tokens=1,2" %%a in ('adb devices') do (
  if "%%b"=="device" (
    set "HAY=1"
    echo Conectando %%a con la PC por el puerto %PUERTO%...
    adb -s %%a reverse tcp:%PUERTO% tcp:%PUERTO%
  )
  if "%%b"=="unauthorized" echo %%a: acepte la depuracion USB en la pantalla del telefono y vuelva a ejecutar este archivo.
)

if "%HAY%"=="0" echo No se encontro ningun dispositivo conectado. Conecte el telefono por USB con la depuracion USB activada, o encienda el emulador.
echo.
echo Recuerde tener el servidor encendido en la PC:  php artisan serve --port=%PUERTO%
endlocal
pause
