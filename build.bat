@echo off
rem ============================================================
rem  月度资产汇总系统 · 一键打包
rem  优先用系统 PATH 里的 mvn；没有则使用 Maven Wrapper 缓存的版本
rem  依赖已全部缓存在本地仓库，无需联网
rem ============================================================
chcp 65001 >nul
setlocal

set "MVN=mvn"
if exist "%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.14\db91789b\bin\mvn.cmd" (
    set "MVN=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.14\db91789b\bin\mvn.cmd"
)

echo [1/2] 使用 Maven: %MVN%
echo [2/2] 离线打包中...
call "%MVN%" -o -B -s settings-offline.xml -DskipTests package
if errorlevel 1 (
    echo.
    echo 打包失败，可尝试联网后执行: mvn -s settings-offline.xml -DskipTests package
    pause
    exit /b 1
)
echo.
echo 打包完成: target\asset-summary.jar
echo 运行方式: 双击 run.bat 或执行 java -jar target\asset-summary.jar
pause
