@echo off
rem Builds the React app, then packs it into ONE runnable JAR together with the Spring Boot API.
rem Result: backend\target\cinereserve-0.4.0.jar
setlocal
cd /d "%~dp0"

echo ==^> 1/2  Building frontend
cd frontend
call npm install || goto :error
call npm run build || goto :error

echo ==^> 2/2  Building backend JAR (with the UI inside)
cd ..\backend
call mvn -B -Pwith-frontend clean package || goto :error

echo.
echo Done. Start it with:
echo   java -jar backend\target\cinereserve-0.4.0.jar
echo then open http://localhost:8080
exit /b 0

:error
echo.
echo BUILD FAILED - read the messages above.
exit /b 1
