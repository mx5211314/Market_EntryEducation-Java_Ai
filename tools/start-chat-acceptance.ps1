param(
    [string]$JdkPath = 'C:/Users/49084/.jdks/jdk-21.0.13+9',
    [string]$MavenPath = ''
)
$ErrorActionPreference = 'Stop'
$taskRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$taskBackend = Join-Path $taskRoot 'smart-assistant'
$taskPreviousJava = $env:JAVA_HOME
$taskPreviousPath = $env:Path
try {
    if (Get-NetTCPConnection -State Listen -LocalPort 8081 -ErrorAction SilentlyContinue) {
        throw '8081 已被占用，请先关闭本项目上一次验收实例；脚本不会停止其他进程。'
    }
    if (!(Test-Path -LiteralPath (Join-Path $JdkPath 'bin/java.exe'))) { throw '请通过 -JdkPath 指定 JDK 21' }
    if (!$MavenPath) {
        $taskMaven = Get-Command mvn.cmd -ErrorAction SilentlyContinue
        if ($taskMaven) { $MavenPath = $taskMaven.Source }
        else {
            $MavenPath = Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE '.m2/wrapper/dists') -Filter mvn.cmd -Recurse -File |
                Select-Object -First 1 -ExpandProperty FullName
        }
    }
    if (!$MavenPath -or !(Test-Path -LiteralPath $MavenPath)) { throw '请通过 -MavenPath 指定 Maven' }
    $env:JAVA_HOME = $JdkPath
    $env:Path = (Join-Path $JdkPath 'bin') + ';' + $taskPreviousPath
    Push-Location $taskBackend
    try {
        & $MavenPath -q -DskipTests test-compile dependency:build-classpath '-Dmdep.includeScope=test' '-Dmdep.outputFile=target/acceptance-classpath.txt'
        if ($LASTEXITCODE -ne 0) { throw '验收依赖编译失败' }
        $taskDependencies = (Get-Content -LiteralPath 'target/acceptance-classpath.txt' -Raw).Trim()
        $taskClasspath = ('target/test-classes;target/classes;' + $taskDependencies).Replace('\', '/')
        @('-Dfile.encoding=UTF-8', '-cp', ('"' + $taskClasspath + '"'),
            'com.investedu.acceptance.LocalAcceptanceApplication') |
            Set-Content -LiteralPath 'target/local-acceptance-java.args' -Encoding utf8
        Write-Output '启动本地验收后端 8081：H2 内存空库，模型和向量为本地替身。按 Ctrl+C 结束。'
        & (Join-Path $JdkPath 'bin/java.exe') '@target/local-acceptance-java.args'
        if ($LASTEXITCODE -ne 0) { throw ('验收后端退出码：' + $LASTEXITCODE) }
    } finally { Pop-Location }
} finally {
    $env:JAVA_HOME = $taskPreviousJava
    $env:Path = $taskPreviousPath
}
