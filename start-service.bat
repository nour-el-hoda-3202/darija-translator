@echo off
rem ------------------------------------------------------------------
rem  Darija Translator - starts the REST service (double-click me).
rem  The Chrome extension needs this window to stay open.
rem
rem  - If GEMINI_API_KEY is defined  -> uses Google Gemini (best quality)
rem  - Otherwise                      -> uses the local Ollama model
rem ------------------------------------------------------------------
setlocal
cd /d "%~dp0translator-service"

if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME=C:\Program Files\Java\jdk-17"

if not exist "target\translator-service.jar" (
    echo Building the service with Maven...
    call mvn -q -B package -DskipTests || goto :error
)

if "%GEMINI_API_KEY%"=="" (
    set "LLM_PROVIDER=ollama"
    if "%OLLAMA_MODEL%"=="" set "OLLAMA_MODEL=qwen2.5-coder:3b"
    echo No GEMINI_API_KEY found: using the local Ollama model.
) else (
    set "LLM_PROVIDER=gemini"
    echo Using Google Gemini.
)

"%JAVA_HOME%\bin\java.exe" -jar target\translator-service.jar
goto :eof

:error
echo Build failed.
pause
