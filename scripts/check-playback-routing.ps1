param([string]$JsonJar='')
$ErrorActionPreference='Stop'
$taskRoot=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$taskScratch=Join-Path $taskRoot '.device-test/playback-routing'
$taskSources=Join-Path $taskScratch 'src'
New-Item -ItemType Directory -Force -Path $taskSources | Out-Null
Copy-Item -Path (Join-Path $PSScriptRoot 'playback-regression/src/*') -Destination $taskSources -Recurse -Force
$taskPackage=Join-Path $taskSources 'com/heisbaed/cinemusic'
foreach($name in @('CineConnect','PlaybackRouting','StreamResolver','RecordingAlternatives','MediaTitles','PlaybackFailure')) {
 Copy-Item -LiteralPath (Join-Path $taskRoot "android/app/src/main/java/com/heisbaed/cinemusic/$name.java") -Destination $taskPackage
}
if(!$JsonJar) {
 $taskJsonCache=Join-Path $env:USERPROFILE '.gradle/caches/modules-2/files-2.1/org.json/json'
 $JsonJar=(Get-ChildItem -LiteralPath $taskJsonCache -Filter 'json-*.jar' -Recurse | Where-Object {$_.Name -notmatch 'sources|javadoc'} | Select-Object -First 1).FullName
}
if(!$JsonJar -or !(Test-Path -LiteralPath $JsonJar)) {throw 'A cached org.json JAR is required. This check never downloads dependencies.'}
$taskJavaBin=if($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){Join-Path $env:JAVA_HOME 'bin'}elseif(Get-Command javac.exe -ErrorAction SilentlyContinue){Split-Path (Get-Command javac.exe).Source}else{'C:/Program Files/Java/jdk-24/bin'}
$taskJavaSources=Get-ChildItem -LiteralPath $taskSources -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$taskClasses=Join-Path $taskScratch 'classes'
& (Join-Path $taskJavaBin 'javac.exe') -cp $JsonJar -d $taskClasses $taskJavaSources
if($LASTEXITCODE -ne 0){throw 'Playback regression compilation failed.'}
# Android and network adapters are local. Every live socket request is forbidden.
& (Join-Path $taskJavaBin 'java.exe') -cp "$taskClasses;$JsonJar" com.heisbaed.cinemusic.PlaybackRoutingRegression
if($LASTEXITCODE -ne 0){throw 'Playback regression checks failed.'}
