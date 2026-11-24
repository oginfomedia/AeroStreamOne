# ============================================================
#  Aerospace ERP - Start All Backend Services
#  Save this as start-all.ps1 in the project root.
#  Run from the project root folder in PowerShell:
#     .\start-all.ps1          -> start all services (low memory)
#     .\start-all.ps1 -Jar     -> run pre-built JARs (fastest, saves 50% RAM)
#     .\start-all.ps1 -Profile core -> start only core services (auth, gateway, inventory, order)
#     .\start-all.ps1 -Stop    -> kill all Java processes
# ============================================================

param(
    [switch]$Stop,   # Pass -Stop flag to stop all services instead of starting them
    [switch]$Jar,    # Pass -Jar to launch pre-built target/*.jar directly (saves 50% RAM, runs 1 process instead of 2)
    [ValidateSet("all", "core")]
    [string]$Profile = "all" # "all" or "core"
)

$BackendRoot = Join-Path $PSScriptRoot "backend"
$DelaySeconds = 6  # Wait between each service start (seconds)

# ---- Colour helpers ----------------------------------------
function Write-Step { param($msg) Write-Host "`n>> $msg" -ForegroundColor Cyan }
function Write-OK   { param($msg) Write-Host "   [OK]  $msg" -ForegroundColor Green }
function Write-Warn { param($msg) Write-Host "   [!]   $msg" -ForegroundColor Yellow }

# ---- Service definitions in startup ORDER ------------------
$AllServices = @(
    [PSCustomObject]@{ Name = "service-registry";     Port = 8761; Dir = "service-registry"; Core = $true  },
    [PSCustomObject]@{ Name = "auth-service";         Port = 8087; Dir = "auth-service";     Core = $true  },
    [PSCustomObject]@{ Name = "inventory-service";    Port = 8081; Dir = "inventory-service"; Core = $true },
    [PSCustomObject]@{ Name = "qa-service";           Port = 8082; Dir = "qa-service";       Core = $false },
    [PSCustomObject]@{ Name = "notification-service"; Port = 8083; Dir = "notification-service"; Core = $false },
    [PSCustomObject]@{ Name = "order-service";        Port = 8084; Dir = "order-service";    Core = $true  },
    [PSCustomObject]@{ Name = "production-service";   Port = 8085; Dir = "production-service"; Core = $false },
    [PSCustomObject]@{ Name = "procurement-service";  Port = 8086; Dir = "procurement-service"; Core = $false },
    [PSCustomObject]@{ Name = "reporting-service";    Port = 8088; Dir = "reporting-service"; Core = $false },
    [PSCustomObject]@{ Name = "production-resource-service"; Port = 8090; Dir = "production-resource-service"; Core = $false },
    [PSCustomObject]@{ Name = "sales-service";        Port = 8091; Dir = "sales-service";    Core = $false },
    [PSCustomObject]@{ Name = "finance-service";      Port = 8092; Dir = "finance-service";  Core = $false },
    [PSCustomObject]@{ Name = "api-gateway";          Port = 8089; Dir = "api-gateway";      Core = $true  }
)

$Services = if ($Profile -eq "core") {
    $AllServices | Where-Object { $_.Core -eq $true }
} else {
    $AllServices
}

# ---- STOP MODE: kill all running java processes ------------
if ($Stop) {
    Write-Host "`n======================================================" -ForegroundColor Red
    Write-Host "  Stopping all Aerospace ERP services..." -ForegroundColor Red
    Write-Host "======================================================`n" -ForegroundColor Red

    $javaPIDs = Get-Process -Name "java" -ErrorAction SilentlyContinue
    if ($javaPIDs) {
        $javaPIDs | Stop-Process -Force
        Write-Host "  Stopped $($javaPIDs.Count) Java process(es)." -ForegroundColor Green
    } else {
        Write-Warn "No running Java processes found."
    }
    exit 0
}

# ---- Load secrets from .env into THIS session's environment -
$EnvFile = Join-Path $PSScriptRoot ".env"
if (Test-Path $EnvFile) {
    Write-Step "Loading secrets from .env"
    & (Join-Path $PSScriptRoot "scripts\load-env.ps1")
    Write-OK "Secrets loaded - every spawned service window will inherit them."
} else {
    Write-Warn "No .env file found at $EnvFile"
    Write-Warn "Every service will fall back to default secrets. Run: Copy-Item .env.example .env"
    $resp = Read-Host "   Continue without .env? (y/N)"
    if ($resp -ne "y" -and $resp -ne "Y") {
        Write-Host "Aborted. Create .env first, then re-run this script." -ForegroundColor Red
        exit 1
    }
}

# Constrain JVM memory so 13 services run smoothly on an 8GB laptop without freezing:
# - SerialGC: stops 13 JVMs thrashing CPU cores with garbage collection
# - TieredStopAtLevel=1: cuts JIT compiler memory & startup CPU spike
# - Xss256k: reduces thread stack size by 75%
# - Xmx180m: caps max heap so total backend RAM stays around 3GB
$env:JAVA_TOOL_OPTIONS = "-Xms32m -Xmx180m -Xss256k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxMetaspaceSize=96m"
$env:MAVEN_OPTS = "-Xms32m -Xmx128m"

# ---- START MODE --------------------------------------------
Write-Host "`n======================================================" -ForegroundColor Cyan
Write-Host "  Aerospace ERP - Starting Backend Services (Profile: $Profile)" -ForegroundColor Cyan
Write-Host "  Memory Mode: Optimized (~200MB RSS per service)" -ForegroundColor Cyan
Write-Host "======================================================`n" -ForegroundColor Cyan

foreach ($svc in $Services) {
    $svcDir = Join-Path $BackendRoot $svc.Dir

    if (-not (Test-Path "$svcDir\pom.xml")) {
        Write-Warn "Skipping '$($svc.Name)' - pom.xml not found at $svcDir"
        continue
    }

    $jarFiles = Get-ChildItem -Path "$svcDir\target\*.jar" -ErrorAction SilentlyContinue | Where-Object { $_.Name -notlike "*original*" }
    $canRunJar = $Jar -and ($jarFiles.Count -gt 0)

    Write-Step "Starting $($svc.Name) on port $($svc.Port)$(if ($canRunJar) {' (prebuilt JAR)'} else {' (mvn spring-boot:run)'})..."

    # Each service gets its own PowerShell window with a descriptive title
    $launchCmd = if ($canRunJar) {
        "java -jar '$($jarFiles[0].FullName)'"
    } else {
        "mvn spring-boot:run"
    }

    $cmd = @"
`$host.UI.RawUI.WindowTitle = '$($svc.Name) [:$($svc.Port)]'
Set-Location '$svcDir'
Write-Host 'Starting $($svc.Name) on port $($svc.Port)...' -ForegroundColor Cyan
$launchCmd
Read-Host 'Service stopped. Press Enter to close this window.'
"@
    Start-Process powershell -ArgumentList "-NoExit", "-Command", $cmd

    Write-OK "$($svc.Name) window opened. Waiting $DelaySeconds seconds before next service..."
    Start-Sleep -Seconds $DelaySeconds
}

Write-Host "`n======================================================" -ForegroundColor Green
Write-Host "  All services launched!" -ForegroundColor Green
Write-Host "======================================================" -ForegroundColor Green
Write-Host ""
Write-Host "  Service URLs:" -ForegroundColor White
foreach ($svc in $Services) {
    Write-Host "    $($svc.Name.PadRight(28)) -> http://localhost:$($svc.Port)" -ForegroundColor Gray
}
Write-Host ""
Write-Host "  To STOP all services, run:  .\start-all.ps1 -Stop" -ForegroundColor Yellow
Write-Host ""
