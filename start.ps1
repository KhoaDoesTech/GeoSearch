<#
.SYNOPSIS
    Starts the backend and the web page of GeoSearch together. Ctrl+C stops both.
.DESCRIPTION
    Needs Java 21 and Node.js 22.12 or newer. All settings are optional, they are read from backend/.env, see
    backend/.env.example. -BackendOnly starts the API without the web page and needs no Node.js. -Database also starts
    a PostgreSQL with sample places (docker-compose.dev.yml, needs Docker) and loads the places from it.
.EXAMPLE
    .\start.ps1
.EXAMPLE
    .\start.ps1 -BackendOnly
.EXAMPLE
    .\start.ps1 -Database
#>
[CmdletBinding()]
param(
    [switch]$BackendOnly,
    [switch]$Database,
    [int]$BackendPort = 0,
    [int]$FrontendPort = 0
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$backendDir = Join-Path $PSScriptRoot 'backend'
$frontendDir = Join-Path $PSScriptRoot 'frontend'

# Java for Windows loses letters of a path that the language of the system does not have, such as those of Vietnamese.
function Test-JavaPath([string]$Path) {
    $codePage = Get-ItemPropertyValue 'HKLM:\SYSTEM\CurrentControlSet\Control\Nls\CodePage' -Name ACP
    $encoding = [Text.Encoding]::GetEncoding([int]$codePage)
    return $encoding.GetString($encoding.GetBytes($Path)) -eq $Path
}

function Find-Java {
    $javaHome = $env:JAVA_HOME
    if (-not $javaHome) { $javaHome = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'Machine') }
    $java = if ($javaHome) { Join-Path $javaHome 'bin\java.exe' } else { 'java' }
    if (-not (Get-Command $java -ErrorAction SilentlyContinue)) {
        if ($javaHome) { throw "JAVA_HOME is $javaHome, but there is no Java. Set it to the folder of Java 21 or remove it." }
        throw 'Java 21 or newer is needed. Install it, then open a new terminal.'
    }
    # Java 8 does not know --version and answers nothing.
    $first = & $java --version | Select-Object -First 1
    $version = if ($first -match '\d+') { [int]$Matches[0] } else { 8 }
    if ($version -lt 21) { throw "Java 21 or newer is needed, $java is Java $version. Install it or set JAVA_HOME." }
    if ($javaHome) { $env:JAVA_HOME = $javaHome }
    return $java
}

function Assert-Node {
    if (-not (Get-Command node -ErrorAction SilentlyContinue)) { throw 'Node.js 22.12 or newer is needed. Install it, then open a new terminal.' }
    $version = [version]((node --version).TrimStart('v') -split '-')[0]
    if ($version -lt [version]'22.12') { throw "Node.js 22.12 or newer is needed, found $version." }
}

# The settings of backend/.env, or else of .env, which was their place before, for the variables that are not set yet.
function Import-Settings {
    $file = Join-Path $backendDir '.env'
    if (-not (Test-Path $file)) {
        $file = Join-Path $PSScriptRoot '.env'
        if (-not (Test-Path $file)) { return }
        # For the server itself, which also knows which settings can be empty on purpose.
        if (-not $env:SPRING_CONFIG_IMPORT) {
            $env:SPRING_CONFIG_IMPORT = 'optional:file:../.env[.env]'
            'SPRING_CONFIG_IMPORT'
        }
    }
    foreach ($line in Get-Content $file -Encoding UTF8) {
        if ($line -notmatch '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') { continue }
        $name, $value = $Matches[1], $Matches[2]
        if ($value -match '^"([^"]*)"(\s+#.*)?$' -or $value -match "^'([^']*)'(\s+#.*)?$") { $value = $Matches[1] }
        else { $value = $value -replace '(^|\s+)#.*$', '' }
        if ($value -and -not [Environment]::GetEnvironmentVariable($name)) {
            [Environment]::SetEnvironmentVariable($name, $value)
            $name
        }
    }
}

function Assert-PortFree([int]$Port) {
    if (Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue) {
        throw "Port $Port is in use. Stop the program that uses it, or choose another with -BackendPort or -FrontendPort."
    }
}

# Also after an update of the code that changed the dependencies.
function Install-Page {
    $installed = Get-Item (Join-Path $frontendDir 'node_modules/.package-lock.json') -ErrorAction SilentlyContinue
    $wanted = Get-Item (Join-Path $frontendDir 'package-lock.json')
    if ($installed -and $installed.LastWriteTime -ge $wanted.LastWriteTime) { return }
    Push-Location $frontendDir
    try { npm ci; if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' } } finally { Pop-Location }
}

function Start-Database {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw '-Database needs Docker Desktop.' }
    if (-not $env:POSTGRES_PORT) { $env:POSTGRES_PORT = '5432' }
    docker compose -f (Join-Path $PSScriptRoot 'docker-compose.yml') `
        -f (Join-Path $PSScriptRoot 'docker-compose.dev.yml') up -d --wait db
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL did not start. Is Docker Desktop running?' }
    Write-Host 'PostgreSQL keeps running after Ctrl+C. Stop it with: docker compose -p geosearch-dev --profile db down'
    if (-not $env:GEOSEARCH_DATABASE_URL) {
        $env:GEOSEARCH_DATABASE_URL = "postgresql://geosearch:geosearch@localhost:$env:POSTGRES_PORT/geosearch"
    }
}

# Environment variables that are set here are put back afterwards, so that the next run starts clean.
$saved = @{}
'JAVA_HOME', 'MAVEN_USER_HOME', 'GEOSEARCH_BACKEND_URL', 'GEOSEARCH_DATABASE_URL', 'POSTGRES_PORT' |
    ForEach-Object { $saved[$_] = [Environment]::GetEnvironmentVariable($_) }
$processes = @()
$stopped = $false
try {
    if (-not (Test-JavaPath $PSScriptRoot)) {
        throw "Java cannot run in $PSScriptRoot. Move GeoSearch to a path with English letters only, such as C:\GeoSearch"
    }
    Import-Settings | ForEach-Object { if (-not $saved.ContainsKey($_)) { $saved[$_] = $null } }
    if (-not $BackendPort) { $BackendPort = @($env:BACKEND_PORT, $env:GEOSEARCH_PORT, 8080 -ne $null)[0] }
    if (-not $FrontendPort) { $FrontendPort = @($env:FRONTEND_PORT, 5173 -ne $null)[0] }
    $java = Find-Java
    Assert-PortFree $BackendPort
    if (-not $BackendOnly) {
        Assert-Node
        Assert-PortFree $FrontendPort
    }
    if ($Database) { Start-Database }

    if (-not $BackendOnly) { Install-Page }
    Write-Host 'Building the backend...'
    # The build tool is otherwise kept in the folder of the user, whose name can have such letters too.
    if (-not $env:MAVEN_USER_HOME -and -not (Test-JavaPath $HOME)) { $env:MAVEN_USER_HOME = Join-Path $backendDir 'target\maven' }
    Push-Location $backendDir
    try {
        & .\mvnw.cmd -B -ntp -q package '-Dmaven.test.skip=true'
        if ($LASTEXITCODE -ne 0) { throw 'The backend did not build.' }
    } finally { Pop-Location }
    # A copy of the jar, not spring-boot:run: it runs at full speed, and building again does not break the running server.
    $jar = Join-Path $backendDir "target\geosearch-$BackendPort.jar"
    Copy-Item (Join-Path $backendDir 'target\geosearch.jar') $jar -Force
    $arguments = '-XX:MaxRAMPercentage=75', '-XX:+UseStringDeduplication', '-XX:+ExitOnOutOfMemoryError',
        '-jar', "`"$jar`"", "--server.port=$BackendPort"
    # A page that was built before is in the jar.
    if ($BackendOnly) { $arguments += '--spring.web.resources.add-mappings=false' }
    $processes += Start-Process -FilePath $java -WorkingDirectory $backendDir -NoNewWindow -PassThru -ArgumentList $arguments
    # Without its handle the exit code is lost.
    $null = $processes[0].Handle

    $ready = $false
    while (-not ($processes | Where-Object { $_.HasExited })) {
        if (-not $ready) {
            try {
                # Liveness: the server answers, also while a database is still being read.
                Invoke-WebRequest "http://localhost:$BackendPort/actuator/health/liveness" -UseBasicParsing -TimeoutSec 2 |
                    Out-Null
                $ready = $true
            } catch { }
            if ($ready) {
                # Only now, so that nobody searches on the page before the server answers.
                if (-not $BackendOnly) {
                    $env:GEOSEARCH_BACKEND_URL = "http://localhost:$BackendPort"
                    $processes += Start-Process -FilePath node -WorkingDirectory $frontendDir -NoNewWindow -PassThru `
                        -ArgumentList 'node_modules/vite/bin/vite.js', '--port', $FrontendPort, '--strictPort'
                    $null = $processes[1].Handle
                }
                $started = if ($BackendOnly) { "API: http://localhost:$BackendPort" } else { "Web page: http://localhost:$FrontendPort" }
                Write-Host "`nReady. $started, API docs: http://localhost:$BackendPort/scalar. Ctrl+C stops it." -ForegroundColor Green
            }
        }
        Start-Sleep -Milliseconds 500
    }
    $name = if ($processes[0].HasExited) { 'backend' } else { 'web page' }
    $stopped = $true
    Write-Host "The $name stopped. See the messages above, the backend also writes backend/logs." -ForegroundColor Red
} finally {
    $ErrorActionPreference = 'Continue'
    foreach ($process in $processes) {
        # Ctrl+C reaches them too, they get a moment to stop by themselves.
        if (-not $process.HasExited -and -not $process.WaitForExit(5000)) {
            taskkill /T /F /PID $process.Id | Out-Null
        }
    }
    $saved.GetEnumerator() | ForEach-Object { [Environment]::SetEnvironmentVariable($_.Key, $_.Value) }
}
if ($stopped) { exit 1 }
