[CmdletBinding()]
param(
    [int]$Port = 8081,
    [string]$SystemUrl = 'http://127.0.0.1:8080',
    [switch]$Build,
    [switch]$PrepareIdea,
    [string]$ServerFile = (Join-Path $PSScriptRoot '..\..\..\服务器\数据库与Redis.txt'),
    [string]$ImageServerFile = (Join-Path $PSScriptRoot '..\..\..\服务器\图片文件服务器.txt'),
    [string]$OssBucket = 'relay0',
    [string]$OssEndpoint = 'https://oss-cn-beijing.aliyuncs.com',
    [string]$OssRegion = 'cn-beijing'
)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$lines = Get-Content -LiteralPath $ServerFile
$hostLine = $lines | Where-Object { $_ -match '^\s*HOST\s*[:：]' } | Select-Object -First 1
$userLine = $lines | Where-Object { $_ -match '^\s*USERNAME\s*[:：]' } | Select-Object -First 1
$pwdLine = $lines | Where-Object { $_ -match '^\s*password\s*[:：]' } | Select-Object -First 1
$serverHost = ($hostLine -split '[:：]', 2)[1].Trim()
$env:RELAY_MDM_DB_URL = "jdbc:mysql://${serverHost}:4000/relay_mdm?sslMode=VERIFY_IDENTITY&rewriteBatchedStatements=true&connectionTimeZone=UTC"
$env:RELAY_MDM_DB_USER = [regex]::Match(($userLine -split '[:：]', 2)[1].Trim(), '^[A-Za-z0-9_.-]+').Value
$env:RELAY_MDM_DB_PASSWORD = ($pwdLine -split '[:：]', 2)[1].Trim()
$env:RELAY_MDM_PORT = [string]$Port
$env:RELAY_SYSTEM_URL = $SystemUrl
$env:RELAY_OSS_BUCKET = $OssBucket
$env:RELAY_OSS_ENDPOINT = $OssEndpoint
$env:RELAY_OSS_REGION = $OssRegion
if (Test-Path -LiteralPath $ImageServerFile) {
    $imageLines = Get-Content -LiteralPath $ImageServerFile
    $idLine = $imageLines | Where-Object { $_ -match '^\s*AccessKey\s*ID\s*[:：]' } | Select-Object -First 1
    $secretLine = $imageLines | Where-Object { $_ -match '^\s*AccessKey\s*Secret\s*[:：]' } | Select-Object -First 1
    if ($idLine -and $secretLine) {
        $env:OSS_ACCESS_KEY_ID = ($idLine -split '[:：]',2)[1].Trim()
        $env:OSS_ACCESS_KEY_SECRET = ($secretLine -split '[:：]',2)[1].Trim()
    }
}
if ($PrepareIdea) {
    $local = Join-Path $PSScriptRoot '.local'
    New-Item -ItemType Directory -Path $local -Force | Out-Null
    [ordered]@{
        RELAY_MDM_DB_URL = $env:RELAY_MDM_DB_URL
        RELAY_MDM_DB_USER = $env:RELAY_MDM_DB_USER
        RELAY_MDM_DB_PASSWORD = $env:RELAY_MDM_DB_PASSWORD
        RELAY_MDM_PORT = $env:RELAY_MDM_PORT
        RELAY_SYSTEM_URL = $env:RELAY_SYSTEM_URL
        RELAY_OSS_BUCKET = $env:RELAY_OSS_BUCKET
        RELAY_OSS_ENDPOINT = $env:RELAY_OSS_ENDPOINT
        RELAY_OSS_REGION = $env:RELAY_OSS_REGION
        OSS_ACCESS_KEY_ID = $env:OSS_ACCESS_KEY_ID
        OSS_ACCESS_KEY_SECRET = $env:OSS_ACCESS_KEY_SECRET
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $local 'idea-runtime.yml') -Encoding utf8NoBOM
    Write-Host 'IDEA 配置已生成。导入本模块的 pom.xml，选择 Java 21 并运行 RELAY-MDM (本地)。'
    return
}
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { (Get-Command java).Source }
if ($Build -or !(Test-Path -LiteralPath 'target\relay-mdm-0.1.0.jar')) {
    mvn package -DskipTests
    if ($LASTEXITCODE -ne 0) { throw '基础资料模块构建失败' }
}
& $java -jar 'target\relay-mdm-0.1.0.jar'
exit $LASTEXITCODE

