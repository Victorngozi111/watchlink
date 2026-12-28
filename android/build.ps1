param([string]$Sdk=$env:ANDROID_HOME,[string]$Jdk=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
if (!$Sdk -or !$Jdk) {throw 'Set ANDROID_HOME and JAVA_HOME first.'}
$env:JAVA_HOME=$Jdk
$env:Path="$Jdk\bin;$env:Path"
$tools=Join-Path $Sdk 'build-tools/36.0.0'
$jar=Join-Path $Sdk 'platforms/android-36/android.jar'
function Invoke-BuildStep($program,$parameters) {
  & $program @parameters
  if ($LASTEXITCODE -ne 0) {throw "$program failed"}
}
Push-Location $PSScriptRoot
try {
  $out="build/run-$([guid]::NewGuid().ToString('N'))"
  New-Item -ItemType Directory -Force "$out/java","$out/classes","$out/dex" | Out-Null
  Invoke-BuildStep "$tools/aapt2.exe" @('compile','--dir','res','-o',"$out/resources.zip")
  Invoke-BuildStep "$tools/aapt2.exe" @('link','-o',"$out/base.apk",'-I',$jar,'--manifest','AndroidManifest.xml','--java',"$out/java","$out/resources.zip")
  $sources=@(Get-ChildItem src,"$out/java" -Recurse -Filter *.java | ForEach-Object {$_.FullName})
  Invoke-BuildStep "$Jdk/bin/javac.exe" (@('-encoding','UTF-8','--release','11','-classpath',$jar,'-d',"$out/classes")+$sources)
  Invoke-BuildStep "$Jdk/bin/jar.exe" @('cf',"$out/app.jar",'-C',"$out/classes",'.')
  Invoke-BuildStep "$tools/d8.bat" @('--min-api','30','--lib',$jar,'--output',"$out/dex","$out/app.jar")
  Invoke-BuildStep "$Jdk/bin/jar.exe" @('uf',"$out/base.apk",'-C',"$out/dex",'classes.dex')
  Invoke-BuildStep "$tools/zipalign.exe" @('-f','4',"$out/base.apk","$out/aligned.apk")
  $key='build/local.p12'
  if(!(Test-Path $key)){
    Invoke-BuildStep "$Jdk/bin/keytool.exe" @('-genkeypair','-keystore',$key,'-storepass','android','-keypass','android','-alias','local','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=WatchLink Local Debug')
  }
  Invoke-BuildStep "$tools/apksigner.bat" @('sign','--ks',$key,'--ks-pass','pass:android','--out','build/WatchLink.apk',"$out/aligned.apk")
  Invoke-BuildStep "$tools/apksigner.bat" @('verify','build/WatchLink.apk')
  Write-Output 'Verified build/WatchLink.apk'
} finally { Pop-Location }
