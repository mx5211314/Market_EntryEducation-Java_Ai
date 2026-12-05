param(
    [string]$Image = 'public.ecr.aws/docker/library/mysql:8.4',
    [string]$JdkPath = 'C:/Users/49084/.jdks/jdk-21.0.13+9',
    [string]$MavenPath = '',
    [switch]$MigrationsOnly
)
$ErrorActionPreference = 'Stop'
$taskRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$taskContainer = 'market-entry-test-' + [Guid]::NewGuid().ToString('N').Substring(0, 12)
$taskCreated = $false
$taskEnvironment = @{}
$taskVariables = @('MARKET_TEST_DB_URL', 'MARKET_TEST_DB_DRIVER', 'MARKET_TEST_DB_USERNAME', 'MARKET_TEST_DB_PASSWORD', 'MARKET_TEST_SQL_INIT', 'JAVA_HOME', 'Path')
foreach ($taskVariable in $taskVariables) { $taskEnvironment[$taskVariable] = [Environment]::GetEnvironmentVariable($taskVariable, 'Process') }
function Invoke-TaskDocker {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    & docker @Arguments
    if ($LASTEXITCODE -ne 0) { throw ('Docker 检查失败，退出码：' + $LASTEXITCODE) }
}
try {
    Invoke-TaskDocker @('run', '-d', '--name', $taskContainer, '--tmpfs', '/var/lib/mysql:rw,noexec,nosuid',
        '-e', 'MYSQL_ALLOW_EMPTY_PASSWORD=yes', '-e', 'MYSQL_ROOT_HOST=%', '-p', '127.0.0.1::3306', $Image)
    $taskCreated = $true
    $taskReady = $false
    for ($taskAttempt = 0; $taskAttempt -lt 60; $taskAttempt++) {
        # 初始化阶段的临时 mysqld 只提供 socket；等待最终 TCP 服务。
        & docker exec $taskContainer mysql '--host=127.0.0.1' -uroot -e 'SELECT 1' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $taskReady = $true; break }
        Start-Sleep -Seconds 1
    }
    if (!$taskReady) { throw '测试 MySQL 未就绪' }
    foreach ($taskFile in @('migrations/V001__create_tables.sql', 'migrations/V002__upgrade_existing_tables.sql', 'tests/legacy-schema.sql', 'tests/assert-migrations.sql')) {
        Invoke-TaskDocker @('cp', (Join-Path $taskRoot ('smart-assistant/db/' + $taskFile)), ($taskContainer + ':/tmp/' + [IO.Path]::GetFileName($taskFile)))
    }
    Invoke-TaskDocker @('exec', $taskContainer, 'mysql', '-uroot', '-e', 'CREATE DATABASE market_fresh CHARACTER SET utf8mb4; CREATE DATABASE market_upgrade CHARACTER SET utf8mb4;')
    $taskInstall = 'source /tmp/V001__create_tables.sql; source /tmp/V002__upgrade_existing_tables.sql;'
    Invoke-TaskDocker @('exec', $taskContainer, 'mysql', '-uroot', 'market_fresh', '-e', ($taskInstall + $taskInstall))
    Invoke-TaskDocker @('exec', $taskContainer, 'mysql', '-uroot', 'market_upgrade', '-e', ('source /tmp/legacy-schema.sql;' + $taskInstall + $taskInstall))
    Invoke-TaskDocker @('exec', $taskContainer, 'mysql', '-uroot', 'market_fresh', '-e', 'source /tmp/assert-migrations.sql;')
    if (!$MigrationsOnly) {
        if (!$MavenPath) {
            $taskMaven = Get-Command mvn.cmd -ErrorAction SilentlyContinue
            if ($taskMaven) { $MavenPath = $taskMaven.Source }
            else { $MavenPath = Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE '.m2/wrapper/dists') -Filter mvn.cmd -Recurse -File | Select-Object -First 1 -ExpandProperty FullName }
        }
        if (!$MavenPath -or !(Test-Path -LiteralPath $MavenPath)) { throw '请通过 -MavenPath 指定 Maven' }
        $taskJavaName = if ($IsWindows) { 'bin/java.exe' } else { 'bin/java' }
        if (!(Test-Path -LiteralPath (Join-Path $JdkPath $taskJavaName))) { throw '请通过 -JdkPath 指定 JDK 21' }
        $taskPort = (& docker port $taskContainer '3306/tcp').Trim().Split(':')[-1]
        $env:MARKET_TEST_DB_URL = 'jdbc:mysql://127.0.0.1:' + $taskPort + '/market_fresh?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8'
        $env:MARKET_TEST_DB_DRIVER = 'com.mysql.cj.jdbc.Driver'
        $env:MARKET_TEST_DB_USERNAME = 'root'
        $env:MARKET_TEST_DB_PASSWORD = ''
        $env:MARKET_TEST_SQL_INIT = 'never'
        $env:JAVA_HOME = $JdkPath
        $env:Path = (Join-Path $JdkPath 'bin') + [IO.Path]::PathSeparator + $taskEnvironment['Path']
        Push-Location (Join-Path $taskRoot 'smart-assistant')
        try {
            & $MavenPath -B -ntp test *> target/mysql-functional-improvements.log
            $taskMavenExit = $LASTEXITCODE
            Get-Content -LiteralPath target/mysql-functional-improvements.log -Tail 28
            if ($taskMavenExit -ne 0) { throw ('MySQL 后端回归失败，退出码：' + $taskMavenExit) }
        } finally { Pop-Location }
    }
    Write-Output 'MySQL 检查通过，临时测试库将随容器清理。'
} finally {
    foreach ($taskVariable in $taskVariables) { [Environment]::SetEnvironmentVariable($taskVariable, $taskEnvironment[$taskVariable], 'Process') }
    if ($taskCreated) { & docker rm -f $taskContainer | Out-Null }
}
