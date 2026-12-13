# JDK 21을 찾아 java.exe의 경로를 돌려줍니다. build.ps1과 start.ps1이 함께 씁니다.
function Find-Java21 {
  $candidates = @()
  if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
  $jdks = Join-Path $HOME '.jdks'
  if (Test-Path -LiteralPath $jdks) {
    $candidates += Get-ChildItem -LiteralPath $jdks -Directory | Sort-Object Name -Descending | ForEach-Object { $_.FullName }
  }
  foreach ($root in @($env:ProgramFiles, (Join-Path $env:ProgramFiles 'Java'), (Join-Path $env:ProgramFiles 'Eclipse Adoptium'), (Join-Path $env:ProgramFiles 'Microsoft'))) {
    if ($root -and (Test-Path -LiteralPath $root)) {
      $candidates += Get-ChildItem -LiteralPath $root -Directory -Filter 'jdk*21*' -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName }
    }
  }
  foreach ($jdk in $candidates) {
    $release = Join-Path $jdk 'release'
    $java = Join-Path $jdk 'bin\java.exe'
    if ((Test-Path -LiteralPath $release) -and (Test-Path -LiteralPath $java)) {
      if (Select-String -LiteralPath $release -Pattern '^JAVA_VERSION="21\.' -Quiet) { return $jdk }
    }
  }
  throw 'JDK 21을 찾지 못했습니다. JDK 21을 설치하고 JAVA_HOME을 그 폴더로 지정하세요.'
}
