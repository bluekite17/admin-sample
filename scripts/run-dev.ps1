<#
.SYNOPSIS
    개발(dev) 프로파일로 AdminSample 서버를 기동한다.

.DESCRIPTION
    dev 프로파일을 활성화해 샘플 운영자(4명)와 가상 플레이어(12명) 시드 데이터를 자동으로 적재한다.
    기본 포트는 8080이며, -ResetDb 옵션을 주면 시작 시 테이블을 초기화(ddl-auto=create)한다.

.EXAMPLE
    .\scripts\run-dev.ps1
    .\scripts\run-dev.ps1 -ResetDb
    .\scripts\run-dev.ps1 -Port 8081 -ResetDb
#>
param(
    [int]$Port = 8080,
    [switch]$ResetDb
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot

$runArgs = @(
    "--server.port=$Port"
)
if ($ResetDb) {
    $runArgs += "--spring.jpa.hibernate.ddl-auto=create"
}

$ddlMode = if ($ResetDb) { "create (DB 초기화)" } else { "update (기존 데이터 유지)" }

Write-Host "=========================================" -ForegroundColor Cyan
Write-Host " AdminSample Dev Server" -ForegroundColor Cyan
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host " Base URL : http://localhost:$Port"
Write-Host " Profile  : dev (샘플 운영자 4명, 플레이어 12명 시드)"
Write-Host " DB Mode  : $ddlMode"
Write-Host " Accounts : viewer01 / operator01 / supervisor01 / disabled01"
Write-Host " Password : sample-password"
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host "종료하려면 Ctrl+C를 누르세요." -ForegroundColor DarkGray
Write-Host ""

Push-Location $projectRoot
try {
    & .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=$($runArgs -join ' ')"
}
finally {
    Pop-Location
}
