param(
    [ValidateSet("app-image", "exe", "msi")]
    [string]$PackageType = "app-image"
)

$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $RepoRoot
try {
    & .\mvnw.cmd -B -DskipTests package
    if ($LASTEXITCODE -ne 0) {
        throw "Maven package build failed."
    }

    $ClientTarget = Join-Path $RepoRoot "kanban-client\target"
    $InputDir = Join-Path $ClientTarget "jpackage-input"
    $DistDir = Join-Path $ClientTarget "dist"

    if (Test-Path $InputDir) { Remove-Item -Recurse -Force $InputDir }
    New-Item -ItemType Directory -Path (Join-Path $InputDir "lib") | Out-Null
    Copy-Item (Join-Path $ClientTarget "kanban-client-0.1.0-SNAPSHOT.jar") $InputDir
    Copy-Item (Join-Path $ClientTarget "lib\*.jar") (Join-Path $InputDir "lib")

    if (Test-Path $DistDir) { Remove-Item -Recurse -Force $DistDir }
    & jpackage `
        --type $PackageType `
        --name "EnterpriseKanban" `
        --app-version "0.1.0" `
        --input $InputDir `
        --main-jar "kanban-client-0.1.0-SNAPSHOT.jar" `
        --main-class "com.kanban.client.Main" `
        --dest $DistDir

    if ($LASTEXITCODE -ne 0) {
        throw "jpackage failed with exit code $LASTEXITCODE"
    }
    Write-Host "Packaged client successfully under $DistDir"
}
finally {
    Pop-Location
}
