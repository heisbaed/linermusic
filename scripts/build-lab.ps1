param(
    [ValidateSet('mobile','tv')][string]$Platform='mobile',
    [ValidateRange(1,9999)][int]$Build=1
)
$ErrorActionPreference='Stop'
$taskRoot=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $taskRoot
try {
    $taskConfig=Get-Content -LiteralPath 'android/dj-firebase.local.json' -Raw | ConvertFrom-Json
    if (!$taskConfig.labAppId -or !$taskConfig.labApiKey -or !$taskConfig.labRecaptchaSiteKey) { throw 'Lab DJ configuration is missing from the ignored native build input.' }
    & npm.cmd run "build:$Platform" --prefix mobile
    if ($LASTEXITCODE -ne 0) { throw 'Lab interface compilation failed.' }
    $taskAssets=(Join-Path $taskRoot "android/build/web-$Platform").Replace('\','/')
    & '.\android\gradlew.bat' -p android assembleDebug --offline --no-daemon --max-workers=2 '-PcineLab=true' "-PcinePlatform=$Platform" "-PcineVersionCode=$Build" "-PcineVersionName=0.1.20-lab.$Build" "-PcineAssetsDir=$taskAssets"
    if ($LASTEXITCODE -ne 0) { throw 'Lab APK compilation failed.' }
    $taskOutput=Join-Path $taskRoot '.device-test/lab'
    New-Item -ItemType Directory -Path $taskOutput -Force | Out-Null
    $taskName=if($Platform -eq 'tv'){'Cine-Music-TV-Lab.apk'}else{'Cine-Music-Lab.apk'}
    Copy-Item -LiteralPath 'android/app/build/outputs/apk/debug/app-debug.apk' -Destination (Join-Path $taskOutput $taskName)
    Write-Output "Private Lab build saved to $taskOutput\$taskName. No public release or deployment was performed."
} finally { Pop-Location }
