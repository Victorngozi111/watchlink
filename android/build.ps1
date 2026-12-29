param([string]$Sdk=$env:ANDROID_HOME,[string]$Jdk=$env:JAVA_HOME,[switch]$Release)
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
  $deps=if($env:WATCHLINK_VOICE_DEPS){$env:WATCHLINK_VOICE_DEPS}else{"$PSScriptRoot/deps"}
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  $checks=@{
    'vosk.aar'='E3B82BB877753569F5E5F007807E4BC6165C34BA04E772D1DF93552AF0D27FFA'
    'jna.aar'='3A03DAF5A7212201C3A9B44F734DFC9BABB3ADDCB5CBFA639F9F535E887925C0'
    'model.zip'='30F26242C4EB449F948E42CB302DD7A686CB29A3423A8367F99FF41780942498'
  }
  foreach($name in $checks.Keys){
    $archive=Join-Path $deps $name
    if((Get-FileHash $archive).Hash -ne $checks[$name]){throw "Unexpected voice dependency $name"}
    $dest=Join-Path $out ([IO.Path]::GetFileNameWithoutExtension($name))
    [IO.Compression.ZipFile]::ExtractToDirectory($archive,(Join-Path $pwd $dest))
  }
  New-Item -ItemType Directory "$out/voice/assets" -Force|Out-Null
  Copy-Item "$out/model/vosk-model-small-en-us-0.15" "$out/voice/assets/model" -Recurse
  foreach($abi in 'arm64-v8a','armeabi-v7a','x86','x86_64'){
    New-Item -ItemType Directory "$out/lib/$abi" -Force|Out-Null
    foreach($lib in 'vosk','jna'){Copy-Item "$out/$lib/jni/$abi/*.so" "$out/lib/$abi"}
  }
  $scanner="build/zxing.jar"
  if(!(Test-Path $scanner)){Invoke-WebRequest https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.4/core-3.5.4.jar -OutFile $scanner}
  if((Get-FileHash $scanner).Hash -ne '71DE5D89341B5FCF5DD89DA7F44E84D825D0E084CDF3EC77C9ABE26B0F0CEB13'){throw "Unexpected ZXing download"}
  Invoke-BuildStep "$tools/aapt2.exe" @('compile','--dir','res','-o',"$out/resources.zip")
  Invoke-BuildStep "$tools/aapt2.exe" @('link','-A','assets','-o',"$out/base.apk",'-I',$jar,'--manifest','AndroidManifest.xml','--java',"$out/java","$out/resources.zip")
  $sources=@(Get-ChildItem src,"$out/java" -Recurse -Filter *.java | ForEach-Object {$_.FullName})
  Invoke-BuildStep "$Jdk/bin/javac.exe" (@('-encoding','UTF-8','--release','11','-classpath',"$jar;$scanner;$out/vosk/classes.jar;$out/jna/classes.jar",'-d',"$out/classes")+$sources)
  Invoke-BuildStep "$Jdk/bin/jar.exe" @('cf',"$out/app.jar",'-C',"$out/classes",'.')
  Invoke-BuildStep "$tools/d8.bat" @('--min-api','30','--lib',$jar,'--output',"$out/dex","$out/app.jar",$scanner,"$out/vosk/classes.jar","$out/jna/classes.jar")
  Invoke-BuildStep "$Jdk/bin/jar.exe" @('uf',"$out/base.apk",'-C',"$out/dex",'classes.dex','-C',$out,'lib','-C',"$out/voice",'assets')
  Invoke-BuildStep "$tools/zipalign.exe" @('-f','4',"$out/base.apk","$out/aligned.apk")
  $key='build/local.p12'
  if($Release){
    $key=$env:WATCHLINK_KEYSTORE
    if(!$key -or !$env:WATCHLINK_STORE_PASS){throw 'Missing release signing configuration'}
    $password='env:WATCHLINK_STORE_PASS'
  }elseif(!(Test-Path $key)){
    Invoke-BuildStep "$Jdk/bin/keytool.exe" @('-genkeypair','-keystore',$key,'-storepass','android','-keypass','android','-alias','local','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=WatchLink Local Debug')
  }
  if(!$Release){$password='pass:android'}
  Invoke-BuildStep "$tools/apksigner.bat" @('sign','--ks',$key,'--ks-pass',$password,'--out','build/WatchLink.apk',"$out/aligned.apk")
  Invoke-BuildStep "$tools/apksigner.bat" @('verify','build/WatchLink.apk')
  Write-Output 'Verified build/WatchLink.apk'
} finally { Pop-Location }
