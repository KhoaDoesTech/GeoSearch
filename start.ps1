<#
.SYNOPSIS
    Builds GeoSearch from the source code and starts it. Ctrl+C stops it.
.DESCRIPTION
    Needs Java 21 and Node.js 22.12 or newer. All settings are optional, they are read from backend/.env, see
    backend/.env.example. -BackendOnly starts the API without the web page and needs no Node.js. -Database also starts
    a PostgreSQL with sample places (needs Docker) and loads the places from it. The port is GEOSEARCH_PORT or 8080,
    -BackendPort chooses another.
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
    [string]$BackendPort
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
    if (-not (Get-Command node -ErrorAction SilentlyContinue)) { throw 'Node.js 22.12 or newer is needed. For the API alone: start.ps1 -BackendOnly' }
    $version = [version]((node --version).TrimStart('v') -split '-')[0]
    if ($version -lt [version]'22.12') { throw "Node.js 22.12 or newer is needed, found $version." }
}

# The settings of backend/.env for the variables that are not set yet.
function Import-Settings {
    $file = Join-Path $backendDir '.env'
    if (-not (Test-Path $file)) { return }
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
        throw "Port $Port is in use. Stop the program that uses it, or choose another with -BackendPort."
    }
}

# The build of the backend puts the page into the jar.
function Build-Page {
    $installed = Get-Item (Join-Path $frontendDir 'node_modules/.package-lock.json') -ErrorAction SilentlyContinue
    $wanted = Get-Item (Join-Path $frontendDir 'package-lock.json')
    Push-Location $frontendDir
    try {
        # Also after an update of the code that changed the dependencies.
        if (-not $installed -or $installed.LastWriteTime -lt $wanted.LastWriteTime) {
            npm ci
            if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
        }
        npm run --silent build -- --logLevel warn
        if ($LASTEXITCODE -ne 0) { throw 'The web page did not build.' }
    } finally { Pop-Location }
}

function Start-Database {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw '-Database needs Docker Desktop.' }
    $compose = 'compose', '-f', (Join-Path $PSScriptRoot 'docker/docker-compose.yml'),
        '-f', (Join-Path $PSScriptRoot 'docker/docker-compose.dev.yml')
    docker @compose up -d --wait db
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL did not start. Is Docker Desktop running?' }
    Write-Host 'PostgreSQL keeps running after Ctrl+C. Stop it with: docker compose -p geosearch-dev --profile db down'
    # Also when backend/.env names another database, which must not be changed while trying the samples.
    $env:GEOSEARCH_DATABASE_URL = "postgresql://geosearch:geosearch@$(docker @compose port db 5432)/geosearch"
}

# Environment variables that are set here are put back afterwards, so that the next run starts clean.
$saved = @{}
'JAVA_HOME', 'MAVEN_USER_HOME', 'GEOSEARCH_DATABASE_URL', 'GEOSEARCH_CLI_NAME' |
    ForEach-Object { $saved[$_] = [Environment]::GetEnvironmentVariable($_) }
$server = $null
$result = 1
try {
    if (-not (Test-JavaPath $PSScriptRoot)) {
        throw "Java cannot run in $PSScriptRoot. Move GeoSearch to a path with English letters only."
    }
    if ($PSScriptRoot -match '[\[\]]') {
        throw "PowerShell reads [ and ] as a pattern. Move GeoSearch from $PSScriptRoot to a path without them."
    }
    Import-Settings | ForEach-Object { if (-not $saved.ContainsKey($_)) { $saved[$_] = $null } }
    if (-not $BackendPort) { $BackendPort = if ($env:GEOSEARCH_PORT) { $env:GEOSEARCH_PORT } else { '8080' } }
    if ($BackendPort -notmatch '^[1-9]\d{0,4}$' -or [int]$BackendPort -gt 65535) {
        throw "The port must be a number from 1 to 65535, not $BackendPort."
    }
    # Where the backend answers, which is not localhost when it only listens on another address.
    $address = if ($env:SERVER_ADDRESS -and $env:SERVER_ADDRESS -notin '0.0.0.0', '::') { $env:SERVER_ADDRESS } else { 'localhost' }
    if ($address -match ':') { $address = "[$address]" }
    $backend = "http://${address}:$BackendPort"
    $java = Find-Java
    Assert-PortFree $BackendPort
    if (-not $BackendOnly) { Assert-Node }
    if ($Database) { Start-Database }

    if (-not $BackendOnly) {
        Write-Host 'Building the web page...'
        Build-Page
    }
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
    # The server names it in the command to stop it.
    $env:GEOSEARCH_CLI_NAME = '.\geosearch.cmd'
    $server = Start-Process -FilePath $java -WorkingDirectory $backendDir -NoNewWindow -PassThru -ArgumentList $arguments
    # Held, so that Windows does not give its id to another program.
    $null = $server.Handle

    # The server has it beside its log while it runs, and it is left behind by a crash.
    $log = if ($env:LOGGING_FILE_NAME) { $env:LOGGING_FILE_NAME } else { 'logs/geosearch.log' }
    $processFile = [IO.Path]::Combine($backendDir, [IO.Path]::GetDirectoryName($log), "geosearch-$BackendPort.pid")
    $written = $false
    $ready = $false
    while (-not $server.HasExited) {
        if (-not $written) { $written = Test-Path -LiteralPath $processFile }
        if (-not $ready) {
            try {
                # Liveness: the server answers, also while a database is still being read.
                Invoke-WebRequest "$backend/actuator/health/liveness" -UseBasicParsing -TimeoutSec 2 |
                    Out-Null
                $ready = $true
            } catch { }
            if ($ready) {
                $started = if ($BackendOnly) { 'API' } else { 'Web page' }
                Write-Host "`nReady. ${started}: $backend, API docs: $backend/scalar. Ctrl+C stops it." -ForegroundColor Green
            }
        }
        Start-Sleep -Milliseconds 500
    }
    # The command stop removes the file just after the end of the server.
    Start-Sleep 1
    if ($written -and -not (Test-Path -LiteralPath $processFile)) {
        Write-Host 'GeoSearch was stopped.'
        $result = 0
    } else {
        Write-Host 'GeoSearch stopped. See the messages above, which are also in backend/logs.' -ForegroundColor Red
    }
} catch {
    Write-Host $_ -ForegroundColor Red
} finally {
    $ErrorActionPreference = 'Continue'
    # Ctrl+C reaches it too, it gets a moment to stop by itself.
    if ($server -and -not $server.HasExited -and -not $server.WaitForExit(5000)) {
        taskkill /T /F /PID $server.Id | Out-Null
    }
    $saved.GetEnumerator() | ForEach-Object { [Environment]::SetEnvironmentVariable($_.Key, $_.Value) }
}
exit $result
