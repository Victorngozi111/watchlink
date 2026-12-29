$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/.."
New-Item -ItemType Directory dist -Force|Out-Null
if(!(Test-Path dist/scrcpy.zip)){
  Invoke-WebRequest https://github.com/Genymobile/scrcpy/releases/download/v4.1/scrcpy-win64-v4.1.zip -OutFile dist/scrcpy.zip
}
if((Get-FileHash dist/scrcpy.zip).Hash -ne '5b12172b3264b2889f4583ee64752ce832e29bc8b1089dca81093459697165db'){throw "Unexpected scrcpy build"}
Expand-Archive dist/scrcpy.zip dist -Force
$compilerPath = "$env:WINDIR/Microsoft.NET/Framework64/v4.0.30319/csc.exe"
$helperSource = Join-Path $PWD 'desktop\LaptopInput.cs'
$helperOutput = Join-Path $PWD 'dist\LaptopInput.exe'
& $compilerPath /nologo /r:System.Web.Extensions.dll "/out:$helperOutput" $helperSource
if($LASTEXITCODE){throw "Laptop input helper build failed"}
node packaging/stage.cjs
if($LASTEXITCODE){throw 'Staging failed'}
$compiler=@("${env:ProgramFiles(x86)}/Inno Setup 6/ISCC.exe","$HOME/AppData/Local/Programs/Inno Setup 6/ISCC.exe","$env:ProgramFiles/Inno Setup 6/ISCC.exe")|Where-Object {Test-Path $_}|Select-Object -First 1
if(!$compiler){throw "Install Inno Setup 6"}
& $compiler /Qp packaging/windows.iss
if($LASTEXITCODE){throw 'Setup build failed'}
