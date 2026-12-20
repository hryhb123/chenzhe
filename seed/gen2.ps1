# 第二轮：把 now_playing / popular p2 / similar / 新详情 / 新图片打进 assets/offline-cache
$ErrorActionPreference='Stop'
$dir='D:\chenzhe\yingyongkaifa\MovieTracker\seed'
$assets='D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache'
$KEY='004f7d8c4452c34526eed5792039259e'

# TLS 模板块(与 gen.ps1 同源)
$tplLines=[IO.File]::ReadAllLines("$assets\tmdb-http\eca3968e0d1fab5b8f744827e064c94a.0",[Text.Encoding]::ASCII)
$certBlock=@(); $inTls=$false
foreach($ln in $tplLines){ if($inTls){$certBlock+=$ln} elseif($ln -eq ''){$inTls=$true} }
Write-Host "TLS块行数: $($certBlock.Count)"

$md5=[Security.Cryptography.MD5]::Create()
function Md5Hex($s){ ([BitConverter]::ToString($md5.ComputeHash([Text.Encoding]::UTF8.GetBytes($s)))).Replace('-','').ToLower() }
$sha=[Security.Cryptography.SHA256]::Create()
function ShaHex($s){ ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($s))|ForEach-Object{$_.ToString('x2')}) -join '' }

$now=Get-Date ([DateTime]::UtcNow)
$dateStr=$now.ToString('ddd, dd MMM yyyy HH:mm:ss', [Globalization.CultureInfo]::InvariantCulture)+' GMT'
$millis=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()

function Write-CacheEntry($url,$bodyBytes){
  $k=Md5Hex $url
  $tmdbDir="$assets\tmdb-http"
  $ms="$tmdbDir\$k.1"
  $fs=[IO.File]::Create($ms); $gz=New-Object IO.Compression.GZipStream($fs,[IO.Compression.CompressionMode]::Compress)
  $gz.Write($bodyBytes,0,$bodyBytes.Length); $gz.Close(); $fs.Close()
  $hdrs=@(
    "content-type: application/json;charset=utf-8",
    "date: $dateStr",
    "content-encoding: gzip",
    "server: openresty",
    "x-gateway-cache-status: MISS",
    "etag: W/`"seed-$k`"",
    "x-az: us-east-1b",
    "x-task-id: 1c18c4cbb3f64ca28fa37d09cc100000",
    "x-cache: Miss from cloudfront",
    "via: 1.1 675245de1db0c790eddcb3869e2d4150.cloudfront.net (CloudFront)",
    "x-amz-cf-pop: PHX52-P3",
    'alt-svc: h3=":443"; ma=86400',
    "x-amz-cf-id: fxEbPzhcETrKk3Xe2Ja3UVuBdrjaFDAcOudyo7Z_ZlX-FJwpJdrjlw==",
    "vary: Origin",
    "Cache-Control: public, max-age=300",
    "OkHttp-Sent-Millis: $millis",
    "OkHttp-Received-Millis: $($millis+600)"
  )
  $lines=@($url,'GET','0','HTTP/1.1 200 ',("$($hdrs.Count)")+$hdrs+@(''))+$certBlock
  [IO.File]::WriteAllLines("$tmdbDir\$k.0",$lines,[Text.Encoding]::ASCII)
  return $k
}

$added=0
# 1) now_playing 与 popular p2
foreach($pair in @(
  @{u="https://api.themoviedb.org/3/movie/now_playing?api_key=$KEY&language=zh-CN&page=1"; f="$dir\now_playing.json"},
  @{u="https://api.themoviedb.org/3/movie/popular?api_key=$KEY&language=zh-CN&page=2"; f="$dir\popular2.json"}
)){
  $bytes=[Text.Encoding]::UTF8.GetBytes((Get-Content $pair.f -Raw -Encoding UTF8))
  Write-CacheEntry $pair.u $bytes | Out-Null; $added++
}

# 2) similar(每部 p1 电影一个端点)
foreach($f in Get-ChildItem "$dir\similar" -Filter *.json){
  $id=$f.BaseName
  $u="https://api.themoviedb.org/3/movie/$id/similar?api_key=$KEY&language=zh-CN&page=1"
  $bytes=[Text.Encoding]::UTF8.GetBytes((Get-Content $f.FullName -Raw -Encoding UTF8))
  Write-CacheEntry $u $bytes | Out-Null; $added++
}

# 3) 全部详情(幂等:重算 key 重写)
$p1=Get-Content "$dir\popular.json" -Raw -Encoding UTF8 | ConvertFrom-Json
foreach($f in Get-ChildItem "$dir\details" -Filter *.json){
  $id=$f.BaseName
  $u="https://api.themoviedb.org/3/movie/$id`?api_key=$KEY&language=zh-CN"
  Write-CacheEntry $u ([IO.File]::ReadAllBytes($f.FullName)) | Out-Null; $added++
}

# 4) 重建 tmdb journal:枚举全部 .0 文件
$tmdbDir="$assets\tmdb-http"
$j=@('libcore.io.DiskLruCache','1','201105','2','')
Get-ChildItem $tmdbDir -Filter '*.0' | Sort-Object Name | ForEach-Object {
  $k=$_.BaseName; $s1=if(Test-Path "$tmdbDir\$k.1"){(Get-Item "$tmdbDir\$k.1").Length}else{0}
  $j+="DIRTY $k"; $j+="CLEAN $k $($_.Length) $s1"
}
[IO.File]::WriteAllLines("$tmdbDir\journal",$j,[Text.Encoding]::ASCII)
Write-Host "tmdb entries: $((Get-ChildItem $tmdbDir -Filter '*.0').Count) (new writes: $added)"

# 5) 图片入库:fetch2 已按 SHA256(url) 命名,直接对号拷贝
$icDir="$assets\image_cache"
$imgAdded=0
foreach($f in Get-ChildItem "$dir\posters" -Filter '*.jpg' | Where-Object { $_.BaseName -match '^[0-9a-f]{64}$' }){
  $dst="$icDir\$($f.BaseName).0"
  if(-not (Test-Path $dst)){ Copy-Item $f.FullName $dst; $imgAdded++ }
}
foreach($f in Get-ChildItem "$dir\backdrops" -Filter '*.jpg' -ErrorAction SilentlyContinue | Where-Object { $_.BaseName -match '^[0-9a-f]{64}$' }){
  $dst="$icDir\$($f.BaseName).0"
  if(-not (Test-Path $dst)){ Copy-Item $f.FullName $dst; $imgAdded++ }
}
# 重建 image journal
$ij=@('libcore.io.DiskLruCache','1','1','1','')
Get-ChildItem $icDir -Filter '*.0' | Sort-Object Name | ForEach-Object { $ij+="DIRTY $($_.BaseName)"; $ij+="CLEAN $($_.BaseName) $($_.Length)" }
[IO.File]::WriteAllLines("$icDir\journal",$ij,[Text.Encoding]::ASCII)
Write-Host "image entries: $((Get-ChildItem $icDir -Filter '*.0').Count) (+$imgAdded)"

$z1=[math]::Round(((Get-ChildItem $tmdbDir | Measure-Object Length -Sum).Sum/1MB),2)
$z2=[math]::Round(((Get-ChildItem $icDir | Measure-Object Length -Sum).Sum/1MB),2)
Write-Host "size: tmdb=$z1 MB image=$z2 MB"
