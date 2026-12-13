# 화면과 서버를 빌드해 실행 파일 하나(dist\onebyone.jar)를 만듭니다.
# 사용법:  powershell -ExecutionPolicy Bypass -File scripts\build.ps1
# 필요한 것: JDK 21, Node.js 22 이상
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'java.ps1')
$root = Split-Path -Parent $PSScriptRoot
$env:JAVA_HOME = Find-Java21
Write-Host "JDK: $env:JAVA_HOME"

Write-Host '화면 빌드 중...'
Push-Location (Join-Path $root 'frontend')
try {
  if (-not (Test-Path -LiteralPath 'node_modules')) {
    & npm.cmd ci
    if ($LASTEXITCODE -ne 0) { throw "npm ci 실패 ($LASTEXITCODE)" }
  }
  & npm.cmd run build
  if ($LASTEXITCODE -ne 0) { throw "화면 빌드 실패 ($LASTEXITCODE)" }
} finally { Pop-Location }

Write-Host '서버 빌드 중...'
Push-Location (Join-Path $root 'backend')
try {
  & .\gradlew.bat --console=plain -q bootJar -PwithFrontend
  if ($LASTEXITCODE -ne 0) { throw "서버 빌드 실패 ($LASTEXITCODE)" }
} finally { Pop-Location }

$jar = Get-ChildItem -LiteralPath (Join-Path $root 'backend\build\libs') -Filter 'onebyone-*.jar' | Where-Object { $_.Name -notlike '*-plain.jar' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw '빌드한 jar를 찾지 못했습니다.' }
$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$target = Join-Path $dist 'onebyone.jar'
Copy-Item -LiteralPath $jar.FullName -Destination $target -Force
Write-Host "만들었습니다: $target"
Write-Host '실행:  powershell -ExecutionPolicy Bypass -File scripts\start.ps1'
