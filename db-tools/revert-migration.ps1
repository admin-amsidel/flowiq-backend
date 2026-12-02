# Copyright (c) 2026 IANEL Technologies. All rights reserved.
#
# ADMIN ONLY: reverts the LATEST Flyway migration of the FLOWIQ schema with its revert script.
# The revert scripts live beside the migrations, in src/main/resources/db/migration, as U<n>__what.sql
# (V1__flowiq_schema.sql -> U1__flowiq_schema.sql). Flyway never runs them; only this script (or an admin in psql) does.
#
#   .\db-tools\revert-migration.ps1 -Version 3
#
# The tool refuses unless V<Version> is the latest applied migration, runs U<Version> in one transaction, and keeps
# it only if Flyway's history then ends below V<Version>. Revert newest first, one at a time.
#
# Before:  1. back up:  pg_dump -h <host> -U <user> -n flowiq -F c -f flowiq-backup.dump <db>
#          2. stop the backend (or it may apply the migration again on its next start)
# After:   take V<Version> (and U<Version>) out of db/migration, or the next start applies it again.
#
# Connection: DB_URL, DB_USERNAME, DB_PASSWORD, DB_SCHEMA (environment), else spring.datasource.* in secrets.properties,
# else jdbc:postgresql://localhost:5432/postgres as postgres, schema flowiq.
param(
    [Parameter(Mandatory = $true)][int]$Version,
    [switch]$Yes
)

$ErrorActionPreference = 'Stop'
$backend = Split-Path -Parent $PSScriptRoot
$schema = if ($env:DB_SCHEMA) { $env:DB_SCHEMA } else { 'flowiq' }
$script = Get-ChildItem (Join-Path $backend "src\main\resources\db\migration") -Filter "U${Version}__*.sql"
if (-not $script) { throw "No revert script U${Version}__*.sql in src\main\resources\db\migration" }

Write-Host "About to run $($script.Name) on schema '$schema'." -ForegroundColor Yellow
Write-Host "This undoes V$Version and can lose data. Take a backup first (pg_dump -n $schema)." -ForegroundColor Yellow
if (-not $Yes) {
    $answer = Read-Host "Type REVERT V$Version to go on"
    if ($answer -ne "REVERT V$Version") { Write-Host 'Nothing done.'; exit 1 }
}

Push-Location $backend
try {
    & .\mvnw.cmd -B -q test "-Dtest=FlywayRevertTool" "-Ddb.revert=$Version" "-Dsurefire.failIfNoSpecifiedTests=false"
    if ($LASTEXITCODE -ne 0) { throw "The revert failed (see above); nothing was changed." }
} finally {
    Pop-Location
}
