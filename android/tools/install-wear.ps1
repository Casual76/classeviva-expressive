<#
.SYNOPSIS
  Installa Classeviva Expressive sull'orologio Wear OS dal PC, via debug wireless.

.DESCRIPTION
  La via di riserva: la prima installazione normale si fa dal telefono (Impostazioni > Orologio > Installa
  sull'orologio), ma questa funziona sempre e serve anche durante lo sviluppo.

  Fa le stesse cose del telefono, nell'ordine in cui servono:
   1. prende l'APK dell'orologio: quello indicato con -Apk, oppure l'ultima build di manifest-wear.json (canale
      -Channel, di serie stable), controllando dimensione e SHA-256 dichiarati nel manifest;
   2. lo installa dichiarando l'app stessa installatrice di riferimento (-i), cosi' gli aggiornamenti che il telefono
      manda dopo si installano senza conferme;
   3. le concede REQUEST_INSTALL_PACKAGES con appops: Wear OS nasconde la schermata «Installa app sconosciute», e
      senza quel permesso l'orologio non potrebbe mai aggiornarsi dal telefono;
   4. apre l'app.

  Sull'orologio, una volta sola:
   - Impostazioni > Sistema > Informazioni > Versioni: tocca 7 volte «Numero build» (sui Galaxy Watch: Info
     orologio > Info sul software > «Versione software» 5 volte);
   - Opzioni sviluppatore > Debug ADB: attivo; Debug wireless: attivo, con l'orologio sulla stessa rete Wi-Fi del PC;
   - Debug wireless > «Accoppia nuovo dispositivo» mostra IP:porta e un codice a 6 cifre (-Pair, -Code); la schermata
     del debug wireless mostra un altro IP:porta, quello di connessione (-Connect).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File android\tools\install-wear.ps1 -Pair 192.168.1.40:37145 -Code 123456 -Connect 192.168.1.40:41633

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File android\tools\install-wear.ps1 -Apk android\wear\build\outputs\apk\release\wear-release.apk -Connect 192.168.1.40:41633
#>
param(
  [string]$Apk,
  [ValidateSet("stable", "beta")]
  [string]$Channel = "stable",
  [string]$Pair,
  [string]$Code,
  [string]$Connect,
  [string]$Adb = "adb",
  [string]$PackageName = "dev.antigravity.classevivaexpressive"
)

$ErrorActionPreference = "Stop"
$Activity = "$PackageName/dev.antigravity.classevivaexpressive.wear.MainActivity"
$ManifestUrl = "https://raw.githubusercontent.com/Casual76/classeviva-expressive/main/manifest-wear.json"

function Fail($message) {
  Write-Host "ERRORE: $message" -ForegroundColor Red
  exit 1
}

function Run-Adb {
  param([string[]]$Arguments)
  $output = & $Adb @Arguments 2>&1 | ForEach-Object { $_.ToString() }
  return [pscustomobject]@{ Code = $LASTEXITCODE; Lines = @($output) }
}

function Pick-Release($app, $channel) {
  $lines = if ($channel -eq "beta") { @("beta", "stable") } else { @("stable") }
  $best = $null
  foreach ($line in $lines) {
    $entry = $app.$line
    if ($null -eq $entry -or $null -eq $entry.versionCode) { continue }
    if ($null -eq $best -or [int64]$entry.versionCode -gt [int64]$best.versionCode) { $best = $entry }
  }
  return $best
}

if (-not (Get-Command $Adb -ErrorAction SilentlyContinue)) {
  Fail "adb non trovato. Installa le Android Platform Tools e mettile nel PATH, oppure passa -Adb <percorso>."
}

if (-not $Apk) {
  Write-Host "Leggo $ManifestUrl" -ForegroundColor Cyan
  try {
    $manifest = Invoke-RestMethod -Uri $ManifestUrl -UseBasicParsing
  } catch {
    Fail "nessuna versione per l'orologio pubblicata (manifest-wear.json non trovato). Passa -Apk <file>."
  }
  $release = Pick-Release $manifest.app $Channel
  if ($null -eq $release) { Fail "nessuna versione per l'orologio pubblicata sul canale $Channel." }
  $url = $release.downloadUrl
  if (-not $url) {
    $repo = $manifest.app.repository
    $url = "https://github.com/$($repo.repoOwner)/$($repo.repoName)/releases/download/$($release.releaseTag)/$($release.apkAsset)"
  }
  if (-not $url.StartsWith("https://")) { Fail "indirizzo di download non valido nel manifest." }
  $Apk = Join-Path $env:TEMP "classeviva-wear-$($release.versionCode).apk"
  Write-Host "Scarico la $($release.version) ($($release.versionCode))" -ForegroundColor Cyan
  Invoke-WebRequest -Uri $url -OutFile $Apk -UseBasicParsing
  $size = (Get-Item -LiteralPath $Apk).Length
  if ($size -ne [int64]$release.sizeBytes) { Fail "dimensione diversa da quella del manifest ($size invece di $($release.sizeBytes))." }
  $hash = (Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant()
  if ($hash -ne ([string]$release.sha256).ToLowerInvariant()) { Fail "SHA-256 diverso da quello del manifest: file danneggiato." }
}
if (-not (Test-Path -LiteralPath $Apk)) { Fail "APK non trovato: $Apk" }

if ($Pair) {
  if (-not $Code) { Fail "-Pair vuole anche -Code (il codice a 6 cifre mostrato dall'orologio)." }
  Write-Host "Abbino $Pair..." -ForegroundColor Cyan
  $result = Run-Adb @("pair", $Pair, $Code)
  $result.Lines | ForEach-Object { Write-Host "  $_" }
  if ($result.Code -ne 0 -or -not (($result.Lines -join " ") -match "Successfully")) {
    Fail "abbinamento non riuscito. Controlla codice, porta e che PC e orologio siano sulla stessa rete."
  }
}

$target = @()
if ($Connect) {
  Write-Host "Mi collego a $Connect..." -ForegroundColor Cyan
  $result = Run-Adb @("connect", $Connect)
  $result.Lines | ForEach-Object { Write-Host "  $_" }
  if (-not (($result.Lines -join " ") -match "connected")) {
    Fail "connessione non riuscita. La porta di connessione cambia ogni volta che il debug wireless si riaccende."
  }
  $target = @("-s", $Connect)
}

Write-Host "Installo $(Split-Path $Apk -Leaf)..." -ForegroundColor Cyan
$install = Run-Adb ($target + @("install", "-r", "-g", "-i", $PackageName, $Apk))
$install.Lines | ForEach-Object { Write-Host "  $_" }
if ($install.Code -ne 0) {
  $text = $install.Lines -join " "
  if ($text -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE") {
    Fail "sull'orologio c'e' una copia firmata con un'altra chiave. Disinstallala (adb uninstall $PackageName) e riprova."
  }
  if ($text -match "INSTALL_FAILED_VERSION_DOWNGRADE") { Fail "sull'orologio c'e' gia' una versione piu' nuova." }
  # Alcuni orologi non accettano -i per un pacchetto non ancora installato: prima senza, poi di nuovo con -i.
  $plain = Run-Adb ($target + @("install", "-r", "-g", $Apk))
  if ($plain.Code -ne 0) { Fail "installazione non riuscita." }
  $owner = Run-Adb ($target + @("install", "-r", "-g", "-i", $PackageName, $Apk))
  if ($owner.Code -ne 0) {
    Write-Host "  (non registrata come propria installatrice: gli aggiornamenti chiederanno una conferma)" -ForegroundColor Yellow
  }
}

$appops = Run-Adb ($target + @("shell", "appops", "set", $PackageName, "REQUEST_INSTALL_PACKAGES", "allow"))
if ($appops.Code -ne 0 -or (($appops.Lines -join " ") -match "(?i)error|exception")) {
  Write-Host "  (permesso di aggiornamento non concesso: gli aggiornamenti dal telefono non funzioneranno)" -ForegroundColor Yellow
}

Run-Adb ($target + @("shell", "am", "start", "-n", $Activity)) | Out-Null

Write-Host ""
Write-Host "Fatto. Classeviva e' sull'orologio e si aggiornera' dal telefono." -ForegroundColor Green
Write-Host "Puoi spegnere il debug wireless sull'orologio." -ForegroundColor Green
