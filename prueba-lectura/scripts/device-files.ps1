# Copia las 20 etiquetas al movil o trae los recortes, las lecturas y el informe. Todo va por cable, con adb.
# Uso: device-files.ps1 push|pull [-Device SERIE] [-Folder CARPETA]
param(
    [Parameter(Mandatory)][ValidateSet('push', 'pull')][string]$Action,
    [string]$Device,
    [string]$Folder = (Join-Path $PSScriptRoot '..\..\datos\prueba-lectura')
)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$target = if ($Device) { @('-s', $Device) } else { @() }
$app = 'com.digestapi.readingtest'
$remote = '/data/local/tmp/prueba-lectura'
$work = Join-Path ([IO.Path]::GetTempPath()) "prueba-lectura-$PID"

function Invoke-Adb { & $adb @target @args; if ($LASTEXITCODE) { throw "adb ha fallado: $args" } }

New-Item -ItemType Directory "$work\referencia" | Out-Null
try {
    if ($Action -eq 'push') {
        $files = Get-ChildItem $Folder -File | Where-Object Name -Match '^\d\d\.(jpg|txt)$'
        if ($files.Count -ne 40) { throw "Hay $($files.Count) ficheros y deben ser 40: una foto y un texto por etiqueta." }
        $files | Copy-Item -Destination $work
        Copy-Item "$Folder\referencia\ingredientes.tsv" "$work\referencia"
        Invoke-Adb push "$work\." "$remote/"
        Invoke-Adb shell "run-as $app mkdir -p files/prueba-lectura && run-as $app cp -r $remote/. files/prueba-lectura/"
    } else {
        Invoke-Adb shell "run-as $app tar -cf - -C files/prueba-lectura . > $remote.tar"
        Invoke-Adb pull "$remote.tar" "$work\datos.tar"
        & "$env:SystemRoot\System32\tar.exe" -xf "$work\datos.tar" -C $work
        if ($LASTEXITCODE) { throw 'No se pudo abrir la copia.' }
        foreach ($name in 'recortes', 'lecturas', 'correcciones', 'lectores.txt', 'huella.txt', 'informe.md', 'informe.json') {
            if (Test-Path "$work\$name") { Copy-Item "$work\$name" $Folder -Recurse -Force }
        }
    }
} finally {
    & $adb @target shell "rm -rf $remote $remote.tar"
    Remove-Item $work -Recurse -Force
}
Write-Output "${Action}: correcto"
