# LockGo release helper.
# Usage (PowerShell, in the project folder):
#   .\release.ps1 -Version 1.3.3 -Notes "Fixed lock screen glitch." -NotesCs "Opravena chyba zamykaci obrazovky."
#
# What it does:
#   1. raises versionCode by 1 and sets versionName in app/build.gradle.kts
#   2. writes fastlane changelogs (en-US and cs-CZ) named after the new versionCode
#   3. shows what will be committed and asks for confirmation
#   4. commits, pushes, creates tag v<Version> and pushes the tag

param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Notes = "Bug fixes and improvements.",
    [string]$NotesCs = "Opravy chyb a vylepseni."
)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$utf8 = New-Object System.Text.UTF8Encoding($false)

if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Version must look like 1.3.3" }
if (git tag -l "v$Version") { throw "Tag v$Version already exists." }

# 1. bump version in gradle file
$gradle = Join-Path $PSScriptRoot "app/build.gradle.kts"
$text = [IO.File]::ReadAllText($gradle)
if ($text -notmatch 'versionCode = (\d+)') { throw "versionCode not found in $gradle" }
$code = [int]$Matches[1] + 1
$text = $text -replace 'versionCode = \d+', "versionCode = $code"
$text = $text -replace 'versionName = "[^"]*"', "versionName = `"$Version`""
[IO.File]::WriteAllText($gradle, $text, $utf8)

# 2. changelogs
foreach ($pair in @(@("en-US", $Notes), @("cs-CZ", $NotesCs))) {
    $dir = Join-Path $PSScriptRoot "fastlane/metadata/android/$($pair[0])/changelogs"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    [IO.File]::WriteAllText((Join-Path $dir "$code.txt"), $pair[1], $utf8)
}

# 3. review
git add -A
Write-Host "`nFiles to be committed:" -ForegroundColor Cyan
git status --short
$staged = git diff --cached --name-only
$bad = $staged | Where-Object { $_ -match '\.(jks|keystore|apk|aab)$|hs_err|local\.properties|keystore\.properties' }
if ($bad) {
    git reset | Out-Null
    throw "Refusing to commit suspicious files: $($bad -join ', ')"
}
Write-Host "`nversionCode = $code, versionName = $Version" -ForegroundColor Cyan
$answer = Read-Host "Commit, push and tag v$Version? (y/n)"
if ($answer -ne "y") { git reset | Out-Null; Write-Host "Cancelled (files stay changed, nothing committed)."; exit }

# 4. commit, push, tag
git commit -m "Release $Version"
git push
git tag "v$Version"
git push origin "v$Version"
Write-Host "`nDone: v$Version pushed." -ForegroundColor Green
