# Construit le paquet d'installation privee de Nova : livraison\nova-privee-AAAA-MM-JJ.tar.gz
# (API, ecrans, docker-compose, scripts et notice ; sans licence, fournie a part pour chaque client).
# A lancer depuis D:\NOVA :
#   powershell -ExecutionPolicy Bypass -File scripts\construire-livraison-privee.ps1
# L'API est construite dans une copie (livraison\construction) : backend\target n'est jamais touche,
# meme si une API locale y tourne.
$ErrorActionPreference = 'Stop'
$racine = Split-Path -Parent $PSScriptRoot
$livraison = Join-Path $racine 'livraison'
$sortie = Join-Path $livraison 'nova'
$construction = Join-Path $livraison 'construction'
foreach ($d in @($sortie, $construction)) { if (Test-Path $d) { Remove-Item -Recurse -Force $d } }
New-Item -ItemType Directory -Force (Join-Path $sortie 'app\front'), (Join-Path $sortie 'licence'), $construction | Out-Null

$commit = (git -C $racine rev-parse --short HEAD).Trim()
$modifie = if (git -C $racine status --porcelain -- backend/src frontend/src deploy/installation-privee) { ' (avec modifications non commitees)' } else { '' }
$version = "$(Get-Date -Format 'yyyy-MM-dd') $commit$modifie"

Write-Host '1/3 API (Maven, avec les tests)'
Copy-Item (Join-Path $racine 'backend\pom.xml') $construction
Copy-Item -Recurse (Join-Path $racine 'backend\src') $construction
Push-Location $construction
mvn -q -o package
if ($LASTEXITCODE -ne 0) { mvn -q package }
if ($LASTEXITCODE -ne 0) { throw 'Echec de la construction de l API' }
Copy-Item (Get-ChildItem target\parcauto-api-*.jar | Select-Object -First 1).FullName (Join-Path $sortie 'app\nova-api.jar')
Pop-Location

Write-Host '2/3 Ecrans (Angular, production)'
Push-Location (Join-Path $racine 'frontend')
npx ng build --configuration production
if ($LASTEXITCODE -ne 0) { throw 'Echec de la construction des ecrans' }
Copy-Item -Recurse -Force 'dist\frontend\browser\*' (Join-Path $sortie 'app\front')
Pop-Location

Write-Host '3/3 Paquet'
Copy-Item -Recurse -Force (Join-Path $racine 'deploy\installation-privee\*') $sortie
# Fins de ligne Unix : les scripts s'executent sur le serveur Linux du client.
Get-ChildItem -Recurse $sortie -Include *.sh, *.sql, *.yml, Caddyfile, *.md | ForEach-Object {
  $texte = [IO.File]::ReadAllText($_.FullName) -replace "`r`n", "`n"
  [IO.File]::WriteAllText($_.FullName, $texte, (New-Object Text.UTF8Encoding $false))
}
[IO.File]::WriteAllText((Join-Path $sortie 'VERSION'), "$version`n", (New-Object Text.UTF8Encoding $false))
[IO.File]::WriteAllText((Join-Path $sortie 'licence\LISEZMOI.txt'),
  "Deposez ici la licence fournie par l'editeur, sous le nom nova.licence.`n", (New-Object Text.UTF8Encoding $false))
# Archive tar.gz (separateurs « / ») : elle se decompresse telle quelle sur le serveur Linux.
$paquet = Join-Path $livraison ("nova-privee-" + (Get-Date -Format 'yyyy-MM-dd') + '.tar.gz')
if (Test-Path $paquet) { Remove-Item -Force $paquet }
# tar de Windows : un autre tar (celui de Git) prendrait « D: » pour un serveur distant.
& (Join-Path $env:SystemRoot 'System32\tar.exe') -czf $paquet -C $livraison nova
if ($LASTEXITCODE -ne 0) { throw 'Echec de l archive' }
Remove-Item -Recurse -Force $construction
Write-Host "Paquet pret : $paquet (version $version)"
