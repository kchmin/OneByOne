# 음성 인식 엔진(whisper.cpp, CUDA 빌드)과 모델, 변환 도구(ffmpeg), 발언자 구분 엔진을 내려받습니다.
# 사용법:  powershell -ExecutionPolicy Bypass -File scripts\setup-engine.ps1
# 받는 곳: ONEBYONE_ENGINE_DIR, 없으면 데이터 폴더(ONEBYONE_DATA_DIR, 기본은 사용자 홈의 .onebyone) 아래의 engine
# NVIDIA 그래픽 카드(CUDA 12)가 있는 PC용입니다.
param(
  [string]$EngineDir = $(if ($env:ONEBYONE_ENGINE_DIR) { $env:ONEBYONE_ENGINE_DIR } elseif ($env:ONEBYONE_DATA_DIR) { Join-Path $env:ONEBYONE_DATA_DIR 'engine' } else { Join-Path $HOME '.onebyone\engine' }),
  [string]$Build = 'b5907',
  [string]$Asset = 'whisper-bin-win-cuda-12.4.0-x64.zip',
  [string]$Model = 'ggml-large-v3-turbo-q5_0.bin'
)
$ErrorActionPreference = 'Stop'
$root = Join-Path $EngineDir 'whisper'
$bin = Join-Path $root 'bin'
$models = Join-Path $root 'models'
New-Item -ItemType Directory -Force -Path $models | Out-Null

if (-not (Get-ChildItem -LiteralPath $bin -Recurse -Filter 'whisper-server.exe' -ErrorAction SilentlyContinue)) {
  $zip = Join-Path $root $Asset
  Write-Host "엔진 내려받는 중: $Asset"
  & curl.exe --fail -L --retry 3 -o $zip "https://github.com/ggml-org/whisper.cpp/releases/download/$Build/$Asset"
  if ($LASTEXITCODE -ne 0) { throw "엔진 다운로드 실패 ($LASTEXITCODE)" }
  if (Test-Path -LiteralPath $bin) { Remove-Item -LiteralPath $bin -Recurse -Force }
  New-Item -ItemType Directory -Force -Path $bin | Out-Null
  Expand-Archive -LiteralPath $zip -DestinationPath $bin -Force
  Remove-Item -LiteralPath $zip -Force
} else {
  Write-Host '엔진이 이미 있습니다.'
}

$modelPath = Join-Path $models $Model
if (-not (Test-Path -LiteralPath $modelPath)) {
  Write-Host "모델 내려받는 중: $Model"
  & curl.exe --fail -L --retry 3 -o "$modelPath.part" "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$Model"
  if ($LASTEXITCODE -ne 0) { throw "모델 다운로드 실패 ($LASTEXITCODE)" }
  Move-Item -LiteralPath "$modelPath.part" -Destination $modelPath -Force
} else {
  Write-Host '모델이 이미 있습니다.'
}
# 녹음 파일 가져오기에 쓰는 변환 도구
$ffmpegDir = Join-Path (Split-Path -Parent $root) 'ffmpeg'
$ffmpeg = Join-Path $ffmpegDir 'ffmpeg.exe'
if (-not (Test-Path -LiteralPath $ffmpeg)) {
  Write-Host 'ffmpeg 내려받는 중'
  New-Item -ItemType Directory -Force -Path $ffmpegDir | Out-Null
  & curl.exe --fail -L --retry 3 -o "$ffmpeg.part" 'https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffmpeg-win32-x64'
  if ($LASTEXITCODE -ne 0) { throw "ffmpeg 다운로드 실패 ($LASTEXITCODE)" }
  Move-Item -LiteralPath "$ffmpeg.part" -Destination $ffmpeg -Force
} else {
  Write-Host 'ffmpeg가 이미 있습니다.'
}

# 발언자 구분(화자 분리) 엔진과 모델
$sherpa = Join-Path (Split-Path -Parent $root) 'sherpa'
$sherpaExe = Join-Path $sherpa 'bin\bin\sherpa-onnx-offline-speaker-diarization.exe'
if (-not (Test-Path -LiteralPath $sherpaExe)) {
  Write-Host '화자 분리 엔진 내려받는 중'
  $release = 'https://github.com/k2-fsa/sherpa-onnx/releases/download'
  New-Item -ItemType Directory -Force -Path (Join-Path $sherpa 'bin'), (Join-Path $sherpa 'seg'), (Join-Path $sherpa 'models') | Out-Null
  $binArchive = Join-Path $sherpa 'bin.tar.bz2'
  $segArchive = Join-Path $sherpa 'seg.tar.bz2'
  & curl.exe --fail -L --retry 3 -o $binArchive "$release/v2.0.3/sherpa-onnx-v2.0.3-win-x64-shared-MT-Release-no-tts.tar.bz2"
  if ($LASTEXITCODE -ne 0) { throw "화자 분리 엔진 다운로드 실패 ($LASTEXITCODE)" }
  & curl.exe --fail -L --retry 3 -o $segArchive "$release/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2"
  if ($LASTEXITCODE -ne 0) { throw "화자 분리 모델 다운로드 실패 ($LASTEXITCODE)" }
  & curl.exe --fail -L --retry 3 -o (Join-Path $sherpa 'models\embedding.onnx') "$release/speaker-recongition-models/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"
  if ($LASTEXITCODE -ne 0) { throw "목소리 특징 모델 다운로드 실패 ($LASTEXITCODE)" }
  & tar.exe -xf $binArchive -C (Join-Path $sherpa 'bin') --strip-components=1
  & tar.exe -xf $segArchive -C (Join-Path $sherpa 'seg') --strip-components=1
  Remove-Item -LiteralPath $binArchive, $segArchive -Force
  # 화자 분리에 쓰는 실행 파일과 모델만 남긴다.
  Get-ChildItem -LiteralPath (Join-Path $sherpa 'bin\bin') -File -Filter *.exe | Where-Object { $_.Name -ne 'sherpa-onnx-offline-speaker-diarization.exe' } | Remove-Item -Force
  Get-ChildItem -LiteralPath (Join-Path $sherpa 'bin') -Directory | Where-Object { $_.Name -notin 'bin', 'lib' } | Remove-Item -Recurse -Force
  Get-ChildItem -LiteralPath (Join-Path $sherpa 'seg') -File | Where-Object { $_.Name -notin 'model.onnx', 'LICENSE' } | Remove-Item -Force
} else {
  Write-Host '화자 분리 엔진이 이미 있습니다.'
}

Write-Host '완료'
Get-ChildItem -LiteralPath $root -Recurse -File | Select-Object @{n='MB';e={[math]::Round($_.Length/1MB,1)}}, FullName | Format-Table -AutoSize
