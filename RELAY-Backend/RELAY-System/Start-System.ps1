[CmdletBinding()]
param([int]$Port = 8080, [switch]$Build, [string]$ServerFile = (Join-Path $PSScriptRoot '..\..\..\服务器\数据库与Redis.txt'))
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$lines = Get-Content -LiteralPath $ServerFile
$hostLine = $lines | Where-Object { $_ -match '^\s*HOST\s*[:：]' } | Select-Object -First 1
if (!$hostLine) { $hostLine = $lines[3] }
$serverHost = ($hostLine -split '[:：]', 2)[1].Trim()
$userLine = $lines | Where-Object { $_ -match '^\s*USERNAME\s*[:：]' } | Select-Object -First 1
$pwdLine = $lines | Where-Object { $_ -match '^\s*password\s*[:：]' } | Select-Object -First 1
$env:RELAY_DB_USER = [regex]::Match(($userLine -split '[:：]', 2)[1].Trim(), '^[A-Za-z0-9_.-]+').Value
$env:RELAY_DB_PASSWORD = ($pwdLine -split '[:：]', 2)[1].Trim()
$env:RELAY_DB_URL = "jdbc:mysql://${serverHost}:4000/relay_system?sslMode=VERIFY_IDENTITY&rewriteBatchedStatements=true&connectionTimeZone=UTC"
foreach ($name in 'UPSTASH_REDIS_REST_URL', 'UPSTASH_REDIS_REST_TOKEN') {
    $line = $lines | Where-Object { $_ -match ('^\s*' + $name + '\s*=') } | Select-Object -First 1
    if ($line) { [Environment]::SetEnvironmentVariable($name, (($line -split '=', 2)[1].Trim().Trim('"')), 'Process') }
}
$env:RELAY_PORT = [string]$Port
if (!$env:RELAY_LOCAL_HTTP_COOKIE) { $env:RELAY_LOCAL_HTTP_COOKIE = 'true' }
$local = Join-Path $PSScriptRoot '.local'
New-Item -ItemType Directory -Path $local -Force | Out-Null
$passwordFile = Join-Path $local 'bootstrap-password.txt'
if (!$env:RELAY_BOOTSTRAP_PASSWORD) {
    if (!(Test-Path -LiteralPath $passwordFile)) {
        $bytes = [Security.Cryptography.RandomNumberGenerator]::GetBytes(24)
        [Convert]::ToBase64String($bytes).Replace('+','-').Replace('/','_').TrimEnd('=') | Set-Content -LiteralPath $passwordFile -Encoding utf8NoBOM -NoNewline
    }
    $env:RELAY_BOOTSTRAP_PASSWORD = (Get-Content -LiteralPath $passwordFile -Raw).Trim()
}
$env:RELAY_AUTH_KEYS_FILE = Join-Path $local 'auth-keys.properties'
$java = (Get-Command java -ErrorAction Stop).Source
$env:JAVA_HOME = Split-Path (Split-Path $java -Parent) -Parent
if ($Build -or !(Test-Path -LiteralPath 'target\relay-system-0.1.0.jar')) {
    mvn package -DskipTests
    if ($LASTEXITCODE -ne 0) { throw '后端构建失败' }
}
& $java -jar 'target\relay-system-0.1.0.jar'
exit $LASTEXITCODE


