param([ValidateSet('mobile','tv','both')][string]$Platform='both')
$ErrorActionPreference='Continue'
$taskRoot=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location -LiteralPath $taskRoot
try {
 $taskVersion=(Get-Content -LiteralPath 'mobile/package.json' -Raw | ConvertFrom-Json).version
 $taskGradle=Get-Content -LiteralPath 'android/app/build.gradle' -Raw
 $taskCode=[regex]::Match($taskGradle,'versionCode[^\r\n]*getOrElse\((\d+)\)').Groups[1].Value
 if(!$taskCode){throw 'Production version code is missing.'}
 $taskPlatforms=if($Platform -eq 'both'){@('mobile','tv')}else{@($Platform)}
 $taskLogs=".device-test/production-$taskVersion"
 New-Item -ItemType Directory -Path $taskLogs,'releases' -Force | Out-Null
 foreach($taskPlatform in $taskPlatforms){
  & npm.cmd run "build:$taskPlatform" --prefix mobile *> "$taskLogs/$taskPlatform-interface.log"
  if($LASTEXITCODE -ne 0){Get-Content "$taskLogs/$taskPlatform-interface.log" -Tail 16;throw 'Interface compilation failed.'}
  $taskAssets=(Join-Path $taskRoot "android/build/web-$taskPlatform").Replace('\','/')
  & '.\android\gradlew.bat' -p android assembleDebug --offline --no-daemon --max-workers=2 '-PcineLab=false' "-PcinePlatform=$taskPlatform" "-PcineVersionCode=$taskCode" "-PcineVersionName=$taskVersion" "-PcineAssetsDir=$taskAssets" *> "$taskLogs/$taskPlatform-native.log"
  if($LASTEXITCODE -ne 0){Get-Content "$taskLogs/$taskPlatform-native.log" -Tail 24;throw 'Native compilation failed.'}
  $taskName=if($taskPlatform -eq 'tv'){"Cine-Music-TV-$taskVersion.apk"}else{"Cine-Music-Mobile-$taskVersion.apk"}
  Copy-Item -LiteralPath 'android/app/build/outputs/apk/debug/app-debug.apk' -Destination (Join-Path 'releases' $taskName)
  Write-Output "Built $taskName. Not published."
 }
} finally {Pop-Location}
