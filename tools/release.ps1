# release.ps1 — release.sh'in Windows karşılığı: yeni sürümü derleyip GitHub Releases'e yükler.
# TV'lerdeki LiteDroid buradan güncellenir.
#
# Gerekenler (bir kez):  winget install GitHub.cli Python.Python.3.12 EclipseAdoptium.Temurin.17.JDK
#                        gh auth login
#                        Mac'teki ~/.android/debug.keystore dosyası %USERPROFILE%\.android\ içine kopyalanmış olmalı
# Kullanım (PowerShell): .\tools\release.ps1
#
# Sürüm numarası app/build.gradle.kts'teki versionName'den, notlar Changelog.kt'den alınır.
# APK debug.keystore ile imzalanır; TV'lerdeki sürümle aynı anahtar değilse TV güncellemeyi kurmaz.
# Native komutların stderr çıktısı (java -version, gh) PowerShell 5.1de hata sayılmasın; çıkış kodları elle denetlenir
$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
Set-Location (Join-Path $PSScriptRoot "..")

function Fail($msg) { Write-Host $msg -ForegroundColor Red; exit 1 }

$VERSION = (Select-String -Path app/build.gradle.kts -Pattern 'versionName\s*=\s*"([^"]+)"' | Select-Object -First 1).Matches[0].Groups[1].Value
$TAG = "v$VERSION"
Write-Host "Sürüm: $TAG"

# İmza anahtarı: Mac'tekinin kopyası olmalı (yoksa Gradle yenisini üretir ve TV'ler güncellemeyi reddeder)
$KS = Join-Path $env:USERPROFILE ".android\debug.keystore"
if (-not (Test-Path $KS)) { Fail "İmza anahtarı yok: $KS`nMac'teki ~/.android/debug.keystore dosyasını buraya kopyala." }
$expected = if (Test-Path tools/keystore.sha256) { (Get-Content tools/keystore.sha256 | Select-Object -First 1) } else { $null }
if ($expected) {
  $actual = (Get-FileHash $KS -Algorithm SHA256).Hash.ToLower()
  if ($actual -ne $expected.Trim().ToLower()) { Fail "Bu bilgisayardaki debug.keystore TV'lerdekiyle aynı değil. Mac'tekini kopyala." }
}

# Yalnızca güncel main'den yayınlanır
$BRANCH = (git rev-parse --abbrev-ref HEAD).Trim()
if ($BRANCH -ne "main") { Fail "Şu an '$BRANCH' dalındasın. Önce: git checkout main; git pull" }
git fetch -q origin main
if ((git rev-parse HEAD).Trim() -ne (git rev-parse origin/main).Trim()) { Fail "main GitHub'dakiyle aynı değil. Önce: git pull" }

gh release view $TAG *> $null
if ($LASTEXITCODE -eq 0) { Fail "$TAG zaten yayınlanmış. Önce versionName ve versionCode'u artır." }

# Notlar derlemeden önce hazırlanır
$OUT = Join-Path ([IO.Path]::GetTempPath()) ("litedroid-" + [Guid]::NewGuid().ToString("N").Substring(0, 8))
New-Item -ItemType Directory -Path $OUT | Out-Null
$py = Get-Command python -ErrorAction SilentlyContinue
if (-not $py) { $py = Get-Command py -ErrorAction SilentlyContinue }
if (-not $py) { Fail "Python bulunamadı. Kur: winget install Python.Python.3.12" }
$NOTES = Join-Path $OUT "notes.md"
$notesText = & $py.Source -X utf8 tools/release_notes.py $VERSION
if ($LASTEXITCODE -ne 0) { Fail "Sürüm notları hazırlanamadı (Changelog.kt'yi kontrol et)." }
[IO.File]::WriteAllText($NOTES, (($notesText -join "`n") + "`n"), [Text.UTF8Encoding]::new($false))

# Gradle 8.11 Java 17-21 ister: JAVA_HOME başka sürümü gösteriyorsa yok sayılır, kurulu Java 17 (yoksa 21) aranır
function JavaMajor($jdk) {
  $exe = Join-Path $jdk "bin\java.exe"
  if (-not (Test-Path $exe)) { return 0 }
  $line = (& $exe -version 2>&1 | Select-Object -First 1).ToString()
  if ($line -match 'version "(\d+)') { return [int]$Matches[1] }
  return 0
}
$okJava = { param($h) $h -and ((JavaMajor $h) -ge 17) -and ((JavaMajor $h) -le 21) }
if (-not (& $okJava $env:JAVA_HOME)) {
  $roots = @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Zulu", "$env:ProgramFiles\Java",
             "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Android\Android Studio", "$env:USERPROFILE\.jdks")
  $found = $null
  foreach ($want in 17, 21) {
    foreach ($r in $roots) {
      if (-not (Test-Path $r)) { continue }
      foreach ($d in (Get-ChildItem $r -Directory -ErrorAction SilentlyContinue)) {
        if ((JavaMajor $d.FullName) -eq $want) { $found = $d.FullName; break }
      }
      if ($found) { break }
    }
    if ($found) { break }
  }
  if (-not $found) { Fail "Java 17 bulunamadı. Kur: winget install EclipseAdoptium.Temurin.17.JDK" }
  $env:JAVA_HOME = $found
}
Write-Host "Java: $(JavaMajor $env:JAVA_HOME) ($env:JAVA_HOME)"

.\gradlew.bat assembleRelease
if ($LASTEXITCODE -ne 0) { Fail "Derleme başarısız." }
$APK = Join-Path $OUT "LiteDroid-$VERSION.apk"
Copy-Item app\build\outputs\apk\release\app-release.apk $APK

Write-Host "--- Notlar ---"
Get-Content $NOTES -Encoding UTF8
Write-Host "--------------"

gh release create $TAG $APK --title "LiteDroid $VERSION" --notes-file $NOTES
if ($LASTEXITCODE -ne 0) { Fail "GitHub'a yüklenemedi." }
Write-Host "Yayınlandı: $TAG. TV'ler yarım saat içinde görür (Ayarlar → Diğer → Güncellemeleri denetle ile hemen)." -ForegroundColor Green
