# OneByOne을 이 PC에서 실행하고 브라우저로 엽니다. 끝내려면 이 창에서 Ctrl+C를 누릅니다.
# 사용법:  powershell -ExecutionPolicy Bypass -File scripts\start.ps1 [-Port 8080] [-NoBrowser]
# 먼저 scripts\build.ps1로 dist\onebyone.jar를 만들어 둡니다.
# DB 접속 정보 등은 환경 변수로 줍니다 (docs/wiki/실행과-배포.md). 주지 않으면 기존 앱(WorkLog)의 설정을 씁니다.
param(
  [int]$Port = 8080,
  [switch]$NoBrowser
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'java.ps1')
$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root 'dist\onebyone.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'dist\onebyone.jar가 없습니다. 먼저 scripts\build.ps1을 실행하세요.' }
$java = Join-Path (Find-Java21) 'bin\java.exe'
if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) {
  throw "$Port 포트를 이미 다른 프로그램이 쓰고 있습니다. OneByOne이 이미 켜져 있는지 확인하거나 -Port로 다른 포트를 주세요."
}
$url = "http://localhost:$Port"
if (-not $NoBrowser) {
  # 서버가 준비되면 브라우저를 연다.
  Start-Job -ArgumentList $url -ScriptBlock {
    param($url)
    foreach ($i in 1..90) {
      try {
        Invoke-WebRequest -UseBasicParsing -Uri "$url/api/health" -TimeoutSec 2 | Out-Null
        Start-Process $url
        return
      } catch { Start-Sleep -Seconds 1 }
    }
  } | Out-Null
}
Write-Host "OneByOne을 시작합니다: $url  (끝내려면 Ctrl+C)"
$env:SERVER_PORT = "$Port"
& $java '-Dfile.encoding=UTF-8' '-jar' $jar
exit $LASTEXITCODE
