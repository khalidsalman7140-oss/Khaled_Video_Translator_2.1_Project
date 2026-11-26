$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
Get-Command docker -ErrorAction Stop | Out-Null
docker build -t khaled-video-local .\backend
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "Open http://127.0.0.1:8000 in your browser."
docker run --rm -p 127.0.0.1:8000:10000 khaled-video-local
