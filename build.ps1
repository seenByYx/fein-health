# Fein Health - manual APK build for Windows (mirrors build.sh).
# Needs: JDK 17+ and Android SDK build-tools 34 + platform android-34.
# Set JAVA_HOME and ANDROID_SDK environment variables first.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$Root = $PWD.Path

if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to a JDK 17+" }
if (-not $env:ANDROID_SDK) { throw "Set ANDROID_SDK to your Android SDK" }
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

$BT = Join-Path $env:ANDROID_SDK "build-tools\34.0.0"
$AndroidJar = Join-Path $env:ANDROID_SDK "platforms\android-34\android.jar"
if (-not (Test-Path "$BT\aapt2.exe")) { throw "Missing $BT\aapt2.exe" }
if (-not (Test-Path $AndroidJar)) { throw "Missing $AndroidJar" }
if (-not (Test-Path "signing.properties")) { throw "Missing signing.properties" }

$props = @{}
Get-Content "signing.properties" | ForEach-Object {
    if ($_ -match '^\s*([^=]+)=(.*)$') { $props[$matches[1].Trim()] = $matches[2].Trim() }
}

$Build = Join-Path $Root "build"
if (Test-Path $Build) { Remove-Item -Recurse -Force $Build }
New-Item -ItemType Directory -Force "$Build\gen", "$Build\classes", "$Build\dex", "$Build\test-classes" | Out-Null

Write-Host "== compile resources =="
& "$BT\aapt2.exe" compile --dir app\src\main\res -o "$Build\compiled.zip"
& "$BT\aapt2.exe" link -o "$Build\base.apk" -I $AndroidJar `
    --manifest app\src\main\AndroidManifest.xml --java "$Build\gen" `
    --min-sdk-version 26 --target-sdk-version 34 `
    --version-code 5 --version-name 1.2.2 "$Build\compiled.zip"

Write-Host "== compile java =="
$sources = Get-ChildItem -Recurse -Filter *.java app\src\main\java, "$Build\gen" |
    ForEach-Object { $_.FullName }
javac -encoding UTF-8 -source 8 -target 8 -nowarn -cp $AndroidJar -d "$Build\classes" $sources

Write-Host "== logic tests =="
javac -encoding UTF-8 -cp "$Build\classes;$AndroidJar" -d "$Build\test-classes" tests\LogicTest.java
java -cp "$Build\test-classes;$Build\classes;$AndroidJar" LogicTest

Write-Host "== dex =="
$classes = Get-ChildItem -Recurse -Filter *.class "$Build\classes" |
    ForEach-Object { $_.FullName }
& "$BT\d8.bat" --lib $AndroidJar --min-api 26 --output "$Build\dex" $classes
jar uf "$Build\base.apk" -C "$Build\dex" classes.dex

Write-Host "== align + sign =="
& "$BT\zipalign.exe" -f -p 4 "$Build\base.apk" "$Build\aligned.apk"
& "$BT\apksigner.bat" sign --ks $props["KEYSTORE"] --ks-key-alias $props["KEY_ALIAS"] `
    --ks-pass "pass:$($props['KEYSTORE_PASSWORD'])" `
    --key-pass "pass:$($props['KEYSTORE_PASSWORD'])" `
    --out "$Root\FeinHealth.apk" "$Build\aligned.apk"

Write-Host "== verify =="
& "$BT\apksigner.bat" verify --verbose "$Root\FeinHealth.apk"
Get-Item "$Root\FeinHealth.apk"
Write-Host "BUILD OK: $Root\FeinHealth.apk"
