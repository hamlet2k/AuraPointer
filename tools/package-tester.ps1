$ErrorActionPreference = 'Stop'
$project = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$build = Join-Path $project 'build'
$stage = Join-Path $build 'tester-kit'
$stage = (New-Item -ItemType Directory -Path $stage -Force).FullName

Push-Location $project
try {
    & .\gradlew.bat --console=plain assembleDebug assembleDebugAndroidTest
    if ($LASTEXITCODE) { throw 'Android build failed.' }
    $launcher = Join-Path $stage 'AuraPointer.exe'
    $compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    & $compiler /nologo /optimize+ /platform:anycpu "/out:$launcher" distribution\TesterLauncher.cs
    if ($LASTEXITCODE) { throw 'Windows launcher build failed.' }

    Copy-Item -LiteralPath 'build/outputs/apk/debug/AuraPointer-debug.apk' -Destination (Join-Path $stage 'AuraPointer.apk')
    Copy-Item -LiteralPath 'build/outputs/apk/androidTest/debug/AuraPointer-debug-androidTest.apk' -Destination (Join-Path $stage 'AuraPointer-MotionTest.apk')
    Copy-Item -LiteralPath 'distribution/START-HERE.txt' -Destination $stage
    $relay = Join-Path $stage 'puck_pointer.sh'
    $source = [IO.File]::ReadAllText((Join-Path $project 'tools/puck_pointer.sh'))
    [IO.File]::WriteAllText($relay, $source.Replace("`r`n", "`n"), [Text.UTF8Encoding]::new($false))

    $names = 'AuraPointer.exe', 'AuraPointer.apk', 'AuraPointer-MotionTest.apk', 'puck_pointer.sh', 'START-HERE.txt'
    $files = $names | ForEach-Object { Join-Path $stage $_ }
    $zip = Join-Path $build 'AuraPointer-0.1-Windows-tester.zip'
    Compress-Archive -LiteralPath $files -DestinationPath $zip -Force
    Get-Item -LiteralPath $zip | Select-Object FullName, Length
} finally {
    Pop-Location
}
