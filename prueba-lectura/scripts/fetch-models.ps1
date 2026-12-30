# Descarga los modelos de lectura y comprueba su huella. No se suben al repositorio.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$target = Join-Path $PSScriptRoot '..\app\src\main\assets\models'
$hf = 'https://huggingface.co/PaddlePaddle'
$det = "$hf/PP-OCRv5_mobile_det_onnx/resolve/e6f4fa85f00e168c862bc462aebca69eef9b3d3d"
$rec = "$hf/latin_PP-OCRv5_mobile_rec_onnx/resolve/89d3a50e2c27e2e7cceeab0e944c25c807d5db4f"
$models = @(
    @{ Path = 'paddle/det.onnx'; Url = "$det/inference.onnx"; Hash = 'a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d' }
    @{ Path = 'paddle/rec.onnx'; Url = "$rec/inference.onnx"; Hash = '7888113072263cb471b93f66dd5e2ad70548dc526fa1ace760d0d973dd121498' }
    @{ Path = 'paddle/rec.yml'; Url = "$rec/inference.yml"; Hash = '0bbe984570f597af3638e50bdf2e8276f3ab26a61966096538b3b0d1849f5c84' }
    @{ Path = 'tessdata/spa.traineddata'; Url = 'https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/62367fe704461011109aafb29855b0ebb74b6f3d/spa.traineddata'; Hash = 'e2c1ffdad8b30f26c45d4017a9183d3a7f9aa69e59918be4f88b126fac99ab2c' }
)
foreach ($model in $models) {
    $file = Join-Path $target $model.Path
    New-Item -ItemType Directory -Force (Split-Path $file) | Out-Null
    if (-not (Test-Path $file)) { Invoke-WebRequest $model.Url -OutFile $file -UseBasicParsing }
    if ((Get-FileHash $file -Algorithm SHA256).Hash -ne $model.Hash) {
        Remove-Item $file
        throw "La huella de $($model.Path) no coincide."
    }
    Write-Output "$($model.Path): correcto"
}
