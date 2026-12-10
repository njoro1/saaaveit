@echo off
REM ================================================================
REM  Rebuild the standalone Saaaveit executable.
REM  Output: dist\Saaaveit\Saaaveit.exe  (onedir bundle)
REM
REM  Run this any time after changing Python or QML source files.
REM
REM  The build is trimmed to only the PySide6 modules the app uses
REM  (QtCore / QtGui / QtQml / QtQuick / QtQuickControls2), instead of
REM  bundling all of PySide6 (~300 modules). If you add a new Qt import
REM  to the code, add the matching hidden-import below - and if you stop
REM  using one, move it to the --exclude-module list further down: PySide6's
REM  own hooks pull the whole Qt tree back in otherwise.
REM ================================================================
setlocal
cd /d "%~dp0"

echo [1/3] Checking PyInstaller...
python -c "import PyInstaller" >nul 2>&1
if errorlevel 1 (
    echo PyInstaller not found. Installing...
    python -m pip install pyinstaller
    if errorlevel 1 (
        echo ERROR: Failed to install PyInstaller.
        pause
        exit /b 1
    )
)

echo [2/3] Removing previous build output...
if exist "dist\Saaaveit" rmdir /s /q "dist\Saaaveit"

for /f "usebackq delims=" %%P in (`python -c "import PySide6, os; print(os.path.dirname(PySide6.__file__))"`) do set PYSIDE6_DIR=%%P
if not defined PYSIDE6_DIR (
    echo ERROR: Could not locate the PySide6 package directory via python.
    pause
    exit /b 1
)
echo Found PySide6 at: %PYSIDE6_DIR%

REM imageio-ffmpeg's hook collects its whole binaries folder, and that folder is
REM where this app's own runtime staging has already left a copy of the binary
REM on a developer machine - so the hook ships the same 84 MB twice. The package
REM is excluded and ffmpeg is collected once, under the name yt-dlp insists on
REM ("--ffmpeg-location" only recognises a file literally called ffmpeg(.exe)),
REM which also means the frozen app has nothing to copy on a first download.
for /f "usebackq delims=" %%F in (`python -c "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())"`) do set FFMPEG_EXE=%%F
if not defined FFMPEG_EXE (
    echo ERROR: Could not locate a bundled ffmpeg binary via imageio-ffmpeg.
    echo        Install it with: python -m pip install imageio-ffmpeg
    pause
    exit /b 1
)
echo Found ffmpeg at: %FFMPEG_EXE%

set FFMPEG_STAGE=build\ffmpeg-bin
if exist "%FFMPEG_STAGE%" rmdir /s /q "%FFMPEG_STAGE%"
mkdir "%FFMPEG_STAGE%"
copy /y "%FFMPEG_EXE%" "%FFMPEG_STAGE%\ffmpeg.exe" >nul
if not exist "%FFMPEG_STAGE%\ffmpeg.exe" (
    echo ERROR: Could not stage ffmpeg.exe for the bundle.
    pause
    exit /b 1
)

echo [3/3] Building onedir bundle (trimmed PySide6 - usually under 2 min)...
REM "--hidden-import yt_dlp" pulls in yt-dlp's own PyInstaller hook (declared
REM through its "pyinstaller40" entry point), which collects the extractors,
REM requests/certifi and the yt-dlp-ejs JS helpers. A frozen build has no
REM Python interpreter to spawn, so src/ytdlp.py runs the bundled copy
REM in-process instead of shelling out to "python -m yt_dlp" — until
REM src/ytdlp_update.py installs a replaceable copy in the user's app-data
REM folder, after which that child process is preferred. src.ytdlp_update is
REM imported lazily, so PyInstaller needs it named here explicitly.
REM The staged ffmpeg.exe is found by src/media_source.py's packaged lookup,
REM which searches _MEIPASS\ffmpeg first; a binary that already carries the name
REM yt-dlp looks for is never re-copied at runtime.
REM QtWidgets and QtOpenGL are excluded rather than merely unlisted: no module
REM here imports either, and PySide6's hooks would otherwise ship 11 MB of Qt a
REM QML app never loads. QtNetwork stays - shiboken imports it while loading
REM QtQml, so excluding it is an ImportError before the window appears.
REM opengl32sw.dll stays too: it is the software fallback that renders the
REM window on a machine with no GL driver.
python -m PyInstaller --noconfirm --onedir --windowed --name Saaaveit ^
    --icon "ui\branding\saaaveit-favicon.ico" ^
    --hidden-import PySide6.QtCore ^
    --hidden-import PySide6.QtGui ^
    --hidden-import PySide6.QtQml ^
    --hidden-import PySide6.QtQuick ^
    --hidden-import PySide6.QtQuickControls2 ^
    --hidden-import PySide6.QtNetwork ^
    --exclude-module PySide6.QtWidgets ^
    --exclude-module PySide6.QtOpenGL ^
    --exclude-module PySide6.QtTest ^
    --exclude-module imageio_ffmpeg ^
    --add-binary "build\ffmpeg-bin\ffmpeg.exe;ffmpeg" ^
    --add-data "ui;ui" ^
    --add-data "ui/qml;ui/qml" ^
    --add-data "ui/qml/components;ui/qml/components" ^
    --add-data "ui/branding;ui/branding" ^
    --add-data "%PYSIDE6_DIR%\qml\Qt;PySide6/qml/Qt" ^
    --add-data "%PYSIDE6_DIR%\qml\QtQml;PySide6/qml/QtQml" ^
    --add-data "%PYSIDE6_DIR%\qml\QtQuick;PySide6/qml/QtQuick" ^
    --add-data "%PYSIDE6_DIR%\qml\builtins.qmltypes;PySide6/qml" ^
    --add-data "%PYSIDE6_DIR%\qml\jsroot.qmltypes;PySide6/qml" ^
    --add-data "%PYSIDE6_DIR%\plugins\platforms;PySide6/plugins/platforms" ^
    --add-data "%PYSIDE6_DIR%\plugins\imageformats;PySide6/plugins/imageformats" ^
    --add-data "%PYSIDE6_DIR%\plugins\iconengines;PySide6/plugins/iconengines" ^
    --hidden-import app ^
    --hidden-import app.bridge ^
    --hidden-import app.workers ^
    --hidden-import src ^
    --hidden-import src.store ^
    --hidden-import src.media_id ^
    --hidden-import src.media_source ^
    --hidden-import src.ytdlp ^
    --hidden-import src.ytdlp_update ^
    --hidden-import yt_dlp ^
    main.py

if errorlevel 1 (
    echo.
    echo BUILD FAILED. See output above for details.
    pause
    exit /b 1
)

if not exist "dist\Saaaveit\Saaaveit.exe" (
    echo.
    echo BUILD FAILED: dist\Saaaveit\Saaaveit.exe was not produced.
    pause
    exit /b 1
)

REM The QtQuick copy above is the whole module tree, and the PySide6 hook brings
REM its own translations. Two directories in the result are unreachable from
REM this app: the virtual keyboard only loads for an
REM "import QtQuick.VirtualKeyboard", and nothing calls QTranslator::load.
if exist "dist\Saaaveit\_internal\PySide6\qml\QtQuick\VirtualKeyboard" rmdir /s /q "dist\Saaaveit\_internal\PySide6\qml\QtQuick\VirtualKeyboard"
if exist "dist\Saaaveit\_internal\PySide6\translations" rmdir /s /q "dist\Saaaveit\_internal\PySide6\translations"

echo.
echo ================================================================
echo  BUILD SUCCEEDED: dist\Saaaveit\Saaaveit.exe
echo ================================================================
pause
exit /b 0
