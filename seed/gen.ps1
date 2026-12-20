$ErrorActionPreference='Stop'
$dir='D:\chenzhe\yingyongkaifa\MovieTracker\seed'
$assets='D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache'
$KEY='004f7d8c4452c34526eed5792039259e'

# 读取详情模板条目(1003596)的 TLS 块(证书链等)原样复用
$tplLines=[IO.File]::ReadAllLines("$assets\tmdb-http\eca3968e0d1fab5b8f744827e064c94a.0",[Text.Encoding]::ASCII)
# 模板结构: 0=url 1=GET 2=varyCount 3=status 4=headerCount 5..=headers, 空行, TLS块(23..29)
$certBlock=@(); $inTls=$false
for($i=0;$i -lt $tplLines.Count;$i++){ if($inTls){$certBlock+=$tplLines[$i]} elseif($tplLines[$i] -eq ''){$inTls=$true} }
Write-Host "TLS块行数: $($certBlock.Count)"

$md5=[Security.Cryptography.MD5]::Create()
function Md5Hex($s){ ([BitConverter]::ToString($md5.ComputeHash([Text.Encoding]::UTF8.GetBytes($s)))).Replace('-','').ToLower() }
$sha=[Security.Cryptography.SHA256]::Create()
function ShaHex($s){ ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($s))|ForEach-Object{$_.ToString('x2')}) -join '' }

$now=Get-Date ([DateTime]::UtcNow)
$dateStr=$now.ToString('ddd, dd MMM yyyy HH:mm:ss', [Globalization.CultureInfo]::InvariantCulture)+' GMT'
$millis=[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()

$json=Get-Content "$dir\popular.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$tmdbDir="$assets\tmdb-http"
$entries=@()   # key,size0,size1

# 1) popular 保持原文件
$pk='b49fe0e8e0067a3965b65f910a69e531'
$entries+=,@($pk,(Get-Item "$tmdbDir\$pk.0").Length,(Get-Item "$tmdbDir\$pk.1").Length)

# 2) 20 部详情
foreach($m in $json.results){
  $id=$m.id
  $url="https://api.themoviedb.org/3/movie/$id`?api_key=$KEY&language=zh-CN"
  $k=Md5Hex $url
  $bodyBytes=[IO.File]::ReadAllBytes("$dir\details\$id.json")
  $ms="$tmdbDir\$k.1"
  $fs=[IO.File]::Create($ms); $gz=New-Object IO.Compression.GZipStream($fs,[IO.Compression.CompressionMode]::Compress)
  $gz.Write($bodyBytes,0,$bodyBytes.Length); $gz.Close(); $fs.Close()
  # .0 元数据(与真实响应同形:17头)
  $hdrs=@(
    "content-type: application/json;charset=utf-8",
    "date: $dateStr",
    "content-encoding: gzip",
    "server: openresty",
    "x-gateway-cache-status: MISS",
    "etag: W/`"seed-$id`"",
    "x-az: us-east-1b",
    "x-task-id: 1c18c4cbb3f64ca28fa37d09cc100$id",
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
  $s0=(Get-Item "$tmdbDir\$k.0").Length; $s1=(Get-Item "$tmdbDir\$k.1").Length
  $entries+=,@($k,$s0,$s1)
}

# 3) 重写 journal(丢掉 127.0.0.1 时代的两条旧 mock 条目)
Remove-Item "$tmdbDir\d34ed845d01cbec865c27cd3883a31c2.*","$tmdbDir\5afb3f89fbcc55d11d69e7a39c03767a.*" -ErrorAction SilentlyContinue
$j=@('libcore.io.DiskLruCache','1','201105','2','')
foreach($e in $entries){ $j+="DIRTY $($e[0])"; $j+="CLEAN $($e[0]) $($e[1]) $($e[2])" }
[IO.File]::WriteAllLines("$tmdbDir\journal",$j,[Text.Encoding]::ASCII)
Write-Host "tmdb entries: $($entries.Count)  (1 list + 20 detail)"

# 4) Coil 图片:19 张 w780 backdrop + 20 张 w185 thumbnail 追加进 image_cache
$icDir="$assets\image_cache"
# 抓 w185 缩略图(看单/小组件用)直接落盘为 coil 键名文件
$wc=New-Object Net.WebClient
try { $wc.Proxy=[Net.WebRequest]::GetSystemWebProxy() } catch {}
$got=0;$bf=0
foreach($m in $json.results){
  if($m.poster_path){
    $tu="https://image.tmdb.org/t/p/w185$($m.poster_path)"; $tk=ShaHex $tu
    if(-not (Test-Path "$icDir\$tk.0")){ try{ $b=$wc.DownloadData($tu); [IO.File]::WriteAllBytes("$icDir\$tk.0",$b); $got++ } catch { $bf++ }; Start-Sleep -Milliseconds 250 }
  }
}
Write-Host "w185 新增 $got 失败 $bf"
$added=0
foreach($m in $json.results){
  if($m.backdrop_path){
    $bu="https://image.tmdb.org/t/p/w780$($m.backdrop_path)"; $hk=ShaHex $bu; $f="$icDir\$hk.0"
    if(-not (Test-Path $f)){ Copy-Item "$dir\backdrops\$($m.id).jpg" $f; $added++ }
    if($ij -notcontains "CLEAN $hk $((Get-Item $f).Length)"){ } # journal 重新统一追加
  }
}
# 重建 image journal:遍历所有 .0 文件
$ij=@('libcore.io.DiskLruCache','1','1','1','')
Get-ChildItem $icDir -Filter '*.0' | Sort-Object Name | ForEach-Object { $ij+="DIRTY $($_.BaseName)"; $ij+="CLEAN $($_.BaseName) $($_.Length)" }
[IO.File]::WriteAllLines("$icDir\journal",$ij,[Text.Encoding]::ASCII)
Write-Host "image entries: $((Get-ChildItem $icDir -Filter '*.0').Count) (+$added)"

# 5) 统计体积
$z1=[math]::Round(((Get-ChildItem $tmdbDir | Measure-Object Length -Sum).Sum/1MB),2)
$z2=[math]::Round(((Get-ChildItem $icDir | Measure-Object Length -Sum).Sum/1MB),2)
Write-Host "size: tmdb=$z1 MB image=$z2 MB"
