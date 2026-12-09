<#
  # 打包安卓 APK（不依赖 Gradle，直接用 Android SDK 自带工具）

  需要先装好：
    · JDK 17+            → 设环境变量 JAVA_HOME
    · Android SDK        → 设环境变量 ANDROID_HOME，并装好：
                           platforms;android-34、build-tools;34.0.0

  用法：
    pwsh android/build.ps1                     # 版本号默认取下面 param 里的值
    pwsh android/build.ps1 -VersionCode 4 -VersionName 1.3

  产物：dist/随手记-v<VersionName>.apk

  签名：会找 android/suishouji.jks；找不到就用默认口令新建一个。
        ⚠️ 换签名后，已装在手机上的旧版无法覆盖升级，只能卸载重装（数据会丢）。
        请把 suishouji.jks 备份好，并且不要提交到 Git。
#>
param(
    [int]$VersionCode = 3,
    [string]$VersionName = '1.2',
    [string]$KeystorePass = 'suishouji'
)

$ErrorActionPreference = 'Stop'
$androidDir = $PSScriptRoot
$repo = Split-Path -Parent $androidDir
$webHtml = Join-Path $repo 'index.html'
$distDir = Join-Path $repo 'dist'
$work = Join-Path $env:TEMP 'suishouji-build'

function Find-Jdk {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) { return $env:JAVA_HOME }
    $cmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($cmd) {
        $home2 = Split-Path -Parent (Split-Path -Parent $cmd.Source)
        if (Test-Path (Join-Path $home2 'bin\javac.exe')) { return $home2 }
    }
    throw '找不到 JDK。请安装 JDK 17+ 并设置 JAVA_HOME。'
}

function Find-Sdk {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk", 'C:\Android\Sdk')
    foreach ($c in $candidates) {
        if ($c -and (Test-Path (Join-Path $c 'platforms'))) { return $c }
    }
    throw '找不到 Android SDK。请安装并设置 ANDROID_HOME。'
}

$jdkHome = Find-Jdk
$sdkRoot = Find-Sdk
$platformDir = Get-ChildItem (Join-Path $sdkRoot 'platforms') -Directory | Sort-Object Name -Descending | Select-Object -First 1
$bt = Get-ChildItem (Join-Path $sdkRoot 'build-tools') -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $platformDir -or -not $bt) { throw 'Android SDK 里缺少 platforms 或 build-tools。' }
$androidJar = Join-Path $platformDir.FullName 'android.jar'
$btDir = $bt.FullName

$env:JAVA_HOME = $jdkHome
$env:PATH = "$jdkHome\bin;$btDir;$env:PATH"

function Invoke-Native {
    param([string]$Exe, [string[]]$Arguments, [string]$Label)
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & $Exe @Arguments 2>&1 | ForEach-Object { if ("$_" -match '\S') { Write-Host "  $_" } }
    $code = $LASTEXITCODE
    $ErrorActionPreference = $old
    if ($code -ne 0) { throw "$Label 失败（退出码 $code）" }
}

if (-not (Test-Path $webHtml)) { throw "找不到 index.html：$webHtml" }
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$work\assets", "$work\classes", $distDir | Out-Null

# 所有输入复制到纯 ASCII 的临时目录（aapt2 对非 ASCII 路径不友好）
Copy-Item -LiteralPath (Join-Path $androidDir 'AndroidManifest.xml') -Destination "$work\AndroidManifest.xml"
Copy-Item -LiteralPath (Join-Path $androidDir 'res') -Destination "$work\res" -Recurse
Copy-Item -LiteralPath (Join-Path $androidDir 'java') -Destination "$work\java" -Recurse
Copy-Item -LiteralPath $webHtml -Destination "$work\assets\index.html"

Invoke-Native "$btDir\aapt2.exe" @('compile', '--dir', "$work\res", '-o', "$work\res.zip") 'aapt2 compile'

Invoke-Native "$btDir\aapt2.exe" @(
    'link', '-o', "$work\app-unsigned.apk", '-I', $androidJar,
    '--manifest', "$work\AndroidManifest.xml",
    '-R', "$work\res.zip", '-A', "$work\assets", '--auto-add-overlay',
    '--min-sdk-version', '24', '--target-sdk-version', '34',
    '--version-code', "$VersionCode", '--version-name', "$VersionName"
) 'aapt2 link'

$sources = Get-ChildItem "$work\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$jargs = @('-encoding', 'UTF-8', '-nowarn', '-source', '8', '-target', '8',
    '-bootclasspath', $androidJar, '-classpath', $androidJar, '-d', "$work\classes") + $sources
Invoke-Native "$jdkHome\bin\javac.exe" $jargs 'javac'

Invoke-Native "$jdkHome\bin\jar.exe" @('cf', "$work\classes.jar", '-C', "$work\classes", '.') 'jar'
Invoke-Native "$btDir\d8.bat" @('--lib', $androidJar, '--min-api', '24', '--output', $work, "$work\classes.jar") 'd8'
if (-not (Test-Path "$work\classes.dex")) { throw 'd8 没有产出 classes.dex' }

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$work\app-unsigned.apk", 'Update')
$entry = $zip.CreateEntry('classes.dex', [System.IO.Compression.CompressionLevel]::Optimal)
$inS = [System.IO.File]::OpenRead("$work\classes.dex")
$outS = $entry.Open()
$inS.CopyTo($outS)
$outS.Dispose(); $inS.Dispose(); $zip.Dispose()

Invoke-Native "$btDir\zipalign.exe" @('-f', '4', "$work\app-unsigned.apk", "$work\app-aligned.apk") 'zipalign'

$ks = $null
foreach ($cand in @(
    (Join-Path (Split-Path -Parent $repo) 'keys\suishouji.jks'),
    (Join-Path $androidDir 'suishouji.jks')
)) {
    if (Test-Path $cand) { $ks = $cand; break }
}
if (-not $ks) {
    $ks = Join-Path (Split-Path -Parent $repo) 'keys\suishouji.jks'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $ks) | Out-Null
    Write-Host '⚠️  没找到签名密钥，正在新建一个（换密钥会导致已装版本无法覆盖升级）'
    Write-Host "    新密钥位置：$ks"
    Invoke-Native "$jdkHome\bin\keytool.exe" @(
        '-genkeypair', '-keystore', $ks, '-alias', 'suishouji', '-keyalg', 'RSA', '-keysize', '2048',
        '-validity', '10000', '-storepass', $KeystorePass, '-keypass', $KeystorePass,
        '-dname', 'CN=Suishouji, OU=Local, O=Local, L=Local, ST=Local, C=CN'
    ) 'keytool'
}

Invoke-Native "$btDir\apksigner.bat" @(
    'sign', '--ks', $ks, '--ks-pass', "pass:$KeystorePass", '--key-pass', "pass:$KeystorePass",
    '--out', "$work\app-signed.apk", "$work\app-aligned.apk"
) 'apksigner sign'

Invoke-Native "$btDir\apksigner.bat" @('verify', '--print-certs', "$work\app-signed.apk") 'apksigner verify'

$final = Join-Path $distDir "随手记-v$VersionName.apk"
Copy-Item -LiteralPath "$work\app-signed.apk" -Destination $final -Force
Write-Host ""
Write-Host "APK: $final"
Write-Host ("大小: " + [math]::Round((Get-Item $final).Length / 1MB, 2) + " MB")
