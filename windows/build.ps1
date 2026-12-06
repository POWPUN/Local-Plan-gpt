param([string]$Jdk = $env:JAVA_HOME, [switch]$Classic)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if (!$Jdk) { throw 'Specify -Jdk with the path to a Windows JDK 21 or newer including jpackage.' }
$repo=Split-Path $PSScriptRoot -Parent
$shared=Join-Path $repo 'android/src/main/java/dev/localplan/notebook'
$res=Join-Path $repo 'android/src/main/res'
$build=Join-Path $PSScriptRoot 'build'
$classes=Join-Path $build 'classes'
$inputDir=Join-Path $build 'input'
$release=Join-Path $build ('release-'+[Guid]::NewGuid().ToString('N'))
New-Item -Force -ItemType Directory $classes,$inputDir,$release | Out-Null
$jsonJar=Join-Path $inputDir 'json-20250517.jar'
if (!(Test-Path $jsonJar)) { Invoke-WebRequest 'https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar' -OutFile $jsonJar }
if ((Get-FileHash $jsonJar).Hash -ne '3EA61B2A06E31EDF1C91134FE9106B0EBB16628BE169F3DB75BC7A2B06B45796') {throw 'Unexpected JSON jar hash'}
$flat=Join-Path $inputDir 'flatlaf-3.6.1.jar'
if (!(Test-Path $flat)) { Invoke-WebRequest 'https://repo.maven.apache.org/maven2/com/formdev/flatlaf/3.6.1/flatlaf-3.6.1.jar' -OutFile $flat }
if ((Get-FileHash $flat).Hash -ne '687BE33E1E3EFACE1681FD194732D16E008126A47B6116B4301E7070C918C4C9') {throw 'Unexpected FlatLaf jar hash'}
$sources=@(Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter '*.java' | ForEach-Object FullName)
$sources+=@('SessionAccount.java','LocalApi.java','Remote.java') | ForEach-Object {Join-Path $shared $_}
& "$Jdk/bin/javac.exe" --release 21 -encoding UTF-8 -cp "$jsonJar;$flat" -d $classes $sources
if ($LASTEXITCODE) {throw 'Compilation failed'}
Copy-Item "$res/values/strings.xml" "$classes/english.xml"
Copy-Item "$res/values-th/strings.xml" "$classes/thai.xml"
Copy-Item "$res/drawable-nodpi/launcher_art.png" $classes
Copy-Item "$PSScriptRoot/art/*.png" $classes
& "$Jdk/bin/jar.exe" --create --file "$inputDir/notebook.jar" -C $classes .
if ($LASTEXITCODE) {throw 'Jar failed'}
$layoutArgs=if($Classic){@('--arguments','--classic','--app-version','1.0.3')}else{@('--app-version','1.1.3')}
& "$Jdk/bin/jpackage.exe" --type app-image --name 'Local Plan gpt' --dest $release --input $inputDir --main-jar notebook.jar --main-class dev.localplan.notebook.DesktopNotebook --icon "$PSScriptRoot/Notebook.ico" --add-modules java.desktop,java.prefs,java.xml,jdk.crypto.ec,jdk.crypto.mscapi,jdk.localedata @layoutArgs
if ($LASTEXITCODE) {throw 'Packaging failed'}
Write-Output "$release/Local Plan gpt"


