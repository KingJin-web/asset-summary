@echo off
rem Install git hooks: auto-push to Gitee after every commit.
rem Run once after a fresh clone. Hook source lives in scripts/hooks/.

setlocal
cd /d "%~dp0.."

if not exist ".git" (
    echo [ERROR] Not a git repository. Run "git init" in the project root first.
    exit /b 1
)

if not exist ".git\hooks" mkdir ".git\hooks"

copy /y "scripts\hooks\post-commit" ".git\hooks\post-commit" >nul
if errorlevel 1 (
    echo [ERROR] Failed to copy hook.
    exit /b 1
)

echo [OK] post-commit hook installed: auto push to origin/master after commit.
echo      Push log: .git\auto-push.log
echo      Disable temporarily: delete .git\hooks\post-commit
endlocal
