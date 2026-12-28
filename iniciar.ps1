$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$jar = 'target/fiapx-1.0.0-exec.jar'
if (-not (Test-Path $jar)) {
    mvn package
    if ($LASTEXITCODE -ne 0) { throw 'Falha no Maven' }
}
if (-not $env:FFMPEG) {
    $local = Get-ChildItem 'target/tools/imageio_ffmpeg/binaries/ffmpeg*.exe' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($local) { $env:FFMPEG = $local.FullName }
    else { $env:FFMPEG = (Get-Command ffmpeg).Source }
}
java -jar $jar --server.address=127.0.0.1
