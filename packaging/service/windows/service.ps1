# Starts GeoSearch together with Windows, as the task "GeoSearch". Called by install.cmd and uninstall.cmd.
param([switch] $Uninstall, [string] $User = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value)
$ErrorActionPreference = 'Stop'

$me = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $me.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    # Windows asks the user for the permission.
    $arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$PSCommandPath`" -User $User"
    if ($Uninstall) { $arguments += ' -Uninstall' }
    Start-Process powershell -Verb RunAs -ArgumentList $arguments
    exit
}

$task = 'GeoSearch'
$geosearch = Split-Path $PSScriptRoot
$java = Join-Path $geosearch 'runtime\bin\java.exe'
# The numbers of accounts are the same in every language of Windows.
$administrators, $system, $localService = '*S-1-5-32-544', '*S-1-5-18', '*S-1-5-19'

function Set-Access([string] $path, [string[]] $options) {
    icacls $path @options | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "The rights of $path could not be set" }
}

function Remove-Service {
    if (Get-ScheduledTask -TaskName $task -ErrorAction SilentlyContinue) {
        Stop-ScheduledTask -TaskName $task
        Unregister-ScheduledTask -TaskName $task -Confirm:$false
    }
}

function Install-Service {
    if (-not (Test-Path -LiteralPath $java)) { throw "This is not the folder of a GeoSearch download: $geosearch" }
    # One that was started by hand would keep the port.
    cmd /c "`"$geosearch\geosearch.cmd`" stop >nul 2>&1"
    Remove-Service

    # Only administrators may change the program that Windows starts, also when somebody else has unpacked it. The task
    # runs with the few rights of Local Service. Who installs it can still change the settings and the data. Nobody else
    # can read the keys in .env.
    $settingsFile = Join-Path $geosearch '.env'
    if (-not (Test-Path -LiteralPath $settingsFile)) { Copy-Item -LiteralPath "$settingsFile.example" $settingsFile }
    Set-Access $geosearch @('/setowner', $administrators, '/T', '/Q')
    Set-Access $geosearch @('/inheritance:r', '/grant:r', "${administrators}:(OI)(CI)F", "${system}:(OI)(CI)F",
        "${localService}:(OI)(CI)RX", "*${User}:(OI)(CI)RX")
    Set-Access $settingsFile @('/grant', "*${User}:M")
    foreach ($name in 'import', 'config', 'data', 'logs') {
        $folder = Join-Path $geosearch $name
        New-Item -ItemType Directory -Force $folder | Out-Null
        Set-Access $folder @('/grant', "*${User}:(OI)(CI)M")
        if ($name -in 'data', 'logs') { Set-Access $folder @('/grant', "${localService}:(OI)(CI)M") }
    }
    $settings = @{
        TaskName  = $task
        Action    = New-ScheduledTaskAction -Execute $java -WorkingDirectory $geosearch -Argument (
            '-XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError -jar geosearch.jar')
        Trigger   = New-ScheduledTaskTrigger -AtStartup
        Principal = New-ScheduledTaskPrincipal -UserId 'S-1-5-19' -LogonType ServiceAccount
        Settings  = New-ScheduledTaskSettingsSet -ExecutionTimeLimit 0 -Priority 5 -RestartCount 3 `
            -RestartInterval (New-TimeSpan -Minutes 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
    }
    Register-ScheduledTask @settings -Force | Out-Null
    # What a server writes there when it is ready.
    $ready = @{ LiteralPath = "$geosearch\logs"; Filter = 'geosearch-*.pid' }
    Get-ChildItem @ready | Remove-Item
    Start-ScheduledTask -TaskName $task
    Write-Host 'GeoSearch starts with Windows from now on. Waiting until it is ready ...'
    for ($second = 0; $second -lt 60; $second++) {
        $file = Get-ChildItem @ready
        if ($file) { return "It is ready: http://localhost:$($file.BaseName -replace '\D')" }
        Start-Sleep 1
    }
    throw "It is not ready after a minute. The reason is in $geosearch\logs\geosearch.log"
}

try {
    if ($Uninstall) {
        Remove-Service
        Set-Access $geosearch @('/reset', '/T', '/Q')
        Write-Host 'GeoSearch was stopped and does not start with Windows any more. All files are still there.'
    } else {
        Install-Service | Write-Host
    }
} catch {
    Write-Host $_ -ForegroundColor Red
}
Read-Host 'Press Enter to close this window'
