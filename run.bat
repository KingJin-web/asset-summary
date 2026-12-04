@echo off
rem ============================================================
rem  月度资产汇总系统 · 一键启动
rem  默认使用 SQLite（无需安装任何数据库），数据文件: data\asset.db
rem  访问地址: http://127.0.0.1:8090
rem ============================================================
chcp 65001 >nul
setlocal

if not exist "target\asset-summary.jar" (
    echo 尚未打包，请先双击 build.bat
    pause
    exit /b 1
)

echo 启动中... 浏览器访问 http://127.0.0.1:8090
echo 首次启动会在下方打印初始登录密码（仅显示一次），请及时保存并登录后修改
echo 按 Ctrl+C 停止服务
rem 端口等配置统一在 application.yml 管理；如需临时覆盖，可在本命令后追加 --server.port=xxxx
java -Dfile.encoding=UTF-8 -jar target\asset-summary.jar %*
pause
