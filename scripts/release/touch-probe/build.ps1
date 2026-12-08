param([Parameter(Mandatory=$true)][string]$Output)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path "$PSScriptRoot/../../..").Path
$sdk='C:/Users/86186/AppData/Local/Android/Sdk'
$bt="$sdk/build-tools/36.1.0"
$env:JAVA_HOME='C:/Users/86186/jdk17/jdk-17.0.19+10'
$env:PATH="$env:JAVA_HOME/bin;$env:PATH"
if (Test-Path -LiteralPath $Output) { throw 'Use a fresh output directory' }
New-Item -ItemType Directory -Path "$Output/classes","$Output/dex" | Out-Null
$javaSources=Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' | ForEach-Object FullName
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -classpath "$sdk/platforms/android-36/android.jar" -d "$Output/classes" @javaSources
if ($LASTEXITCODE) { throw 'javac failed' }
& "$env:JAVA_HOME/bin/jar.exe" cf "$Output/probe.jar" -C "$Output/classes" .
if ($LASTEXITCODE) { throw 'jar failed' }
& "$bt/d8.bat" --min-api 29 --lib "$sdk/platforms/android-36/android.jar" --output "$Output/dex" "$Output/probe.jar"
if ($LASTEXITCODE) { throw 'd8 failed' }
& "$bt/aapt2.exe" link -I "$sdk/platforms/android-36/android.jar" --manifest "$PSScriptRoot/AndroidManifest.xml" -o "$Output/unsigned.apk"
if ($LASTEXITCODE) { throw 'aapt2 failed' }
& "$env:JAVA_HOME/bin/jar.exe" uf "$Output/unsigned.apk" -C "$Output/dex" classes.dex
if ($LASTEXITCODE) { throw 'dex packaging failed' }
& "$bt/zipalign.exe" -p 4 "$Output/unsigned.apk" "$Output/aligned.apk"
if ($LASTEXITCODE) { throw 'zipalign failed' }
& "$bt/apksigner.bat" sign --ks "$repo/debug.keystore" --ks-key-alias androiddebugkey --ks-pass 'file:C:/Users/86186/.kboard-signing-password' --out "$Output/touch-probe.apk" "$Output/aligned.apk"
if ($LASTEXITCODE) { throw 'sign failed' }
& "$bt/apksigner.bat" verify "$Output/touch-probe.apk"
if ($LASTEXITCODE) { throw 'verify failed' }
Get-FileHash -Algorithm SHA256 "$Output/touch-probe.apk"
