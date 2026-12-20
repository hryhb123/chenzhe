# 第二轮离线种子抓取：now_playing / popular p2 / similar / 新增详情与图片
$ErrorActionPreference='Continue'
$dir='D:\chenzhe\yingyongkaifa\MovieTracker\seed'
$KEY='004f7d8c4452c34526eed5792039259e'
New-Item -ItemType Directory -Force "$dir\similar" | Out-Null
New-Item -ItemType Directory -Force "$dir\details" | Out-Null
New-Item -ItemType Directory -Force "$dir\posters" | Out-Null
New-Item -ItemType Directory -Force "$dir\backdrops" | Out-Null

Add-Type -AssemblyName System.Net
$wc=New-Object Net.WebClient
try { $pr=[Net.WebRequest]::GetSystemWebProxy(); $wc.Proxy=$pr } catch {}
function Save-Json($url,$path){ $b=$wc.DownloadData($url); [IO.File]::WriteAllBytes($path,$b) }

# 1) 两个列表端点
$npUrl="https://api.themoviedb.org/3/movie/now_playing?api_key=$KEY&language=zh-CN&page=1"
$p2Url="https://api.themoviedb.org/3/movie/popular?api_key=$KEY&language=zh-CN&page=2"
try { Save-Json $npUrl "$dir\now_playing.json"; "now_playing OK" } catch { "now_playing FAIL: $_" }
try { Save-Json $p2Url "$dir\popular2.json"; "popular2 OK" } catch { "popular2 FAIL: $_" }
Start-Sleep -Milliseconds 300

$np=Get-Content "$dir\now_playing.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$p2=Get-Content "$dir\popular2.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$p1=Get-Content "$dir\popular.json" -Raw -Encoding UTF8 | ConvertFrom-Json
"list sizes: np=$($np.results.Count) p2=$($p2.results.Count) p1=$($p1.results.Count)"

# 2) popular p1 每部的相似列表
$simCount=0
foreach($m in $p1.results){
  $u="https://api.themoviedb.org/3/movie/$($m.id)/similar?api_key=$KEY&language=zh-CN&page=1"
  try { Save-Json $u "$dir\similar\$($m.id).json"; $simCount++ } catch { "similar $($m.id) FAIL" }
  Start-Sleep -Milliseconds 250
}
"similar OK=$simCount/$($p1.results.Count)"

# 3) 需要详情的 id 集合：p1 ∪ p2 ∪ now_playing ∪ 每部 similar 前 6
$needIds=New-Object System.Collections.Generic.List[int]
$seen=@{}
function Add-Id($id){ if($id -and -not $seen.ContainsKey([string]$id)){ $seen[[string]$id]=1; $needIds.Add([int]$id) } }
foreach($m in $p1.results){ Add-Id $m.id }
foreach($m in $p2.results){ Add-Id $m.id }
foreach($m in $np.results){ Add-Id $m.id }
foreach($f in Get-ChildItem "$dir\similar" -Filter *.json){
  $j=Get-Content $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
  $i=0
  foreach($m in $j.results){ if($i -ge 6){break}; Add-Id $m.id; $i++ }
}
"need details: $($needIds.Count)"

$okD=0;$failD=@()
foreach($id in $needIds){
  if(Test-Path "$dir\details\$id.json"){ continue }
  $u="https://api.themoviedb.org/3/movie/$id`?api_key=$KEY&language=zh-CN"
  try { $b=$wc.DownloadData($u); [IO.File]::WriteAllBytes("$dir\details\$id.json",$b); $okD++ } catch { $failD+=$id }
  Start-Sleep -Milliseconds 250
}
"details new OK=$okD FAIL=[$($failD -join ',')]"

# 4) 图片：按「图片路径」而非电影 id 去重——同一电影在不同接口可能返回不同 poster/backdrop
$sha=[Security.Cryptography.SHA256]::Create()
function ShaHex($s){ ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($s))|ForEach-Object{$_.ToString('x2')}) -join '' }
$icDir='D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache\image_cache'
$paths=@{}
foreach($m in ($p1.results+$p2.results+$np.results)){
  if($m.poster_path){ $paths[[string]$m.poster_path]=1 }
}
foreach($f in Get-ChildItem "$dir\similar" -Filter *.json){
  $j=Get-Content $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
  $i=0
  foreach($m in $j.results){ if($i -ge 6){break}; if($m.poster_path){ $paths[[string]$m.poster_path]=1 }; $i++ }
}
$okP=0;$skipP=0;$failP=0
foreach($pp in $paths.Keys){
  $pu="https://image.tmdb.org/t/p/w342$pp"; $tk=ShaHex $pu
  if((Test-Path "$icDir\$tk.0") -or (Test-Path "$dir\posters\$tk.jpg")){ $skipP++; continue }
  try { $b=$wc.DownloadData($pu); [IO.File]::WriteAllBytes("$dir\posters\$tk.jpg",$b); $okP++ } catch { $failP++ }
  Start-Sleep -Milliseconds 150
}
"posters w342 OK=$okP skip=$skipP fail=$failP"
# 背景:以详情 JSON 里的 backdrop_path 为准(详情页 hero 用的是它)
$bds=@{}
foreach($id in ($p2.results.id + $np.results.id)){
  $dt="$dir\details\$id.json"
  if(Test-Path $dt){
    $d=Get-Content $dt -Raw -Encoding UTF8 | ConvertFrom-Json
    if($d.backdrop_path){ $bds[[string]$d.backdrop_path]=1 }
  }
}
$okB=0;$skipB=0;$failB=0
foreach($bp in $bds.Keys){
  $bu="https://image.tmdb.org/t/p/w780$bp"; $bk=ShaHex $bu
  if((Test-Path "$icDir\$bk.0") -or (Test-Path "$dir\backdrops\$bk.jpg")){ $skipB++; continue }
  try { $b=$wc.DownloadData($bu); [IO.File]::WriteAllBytes("$dir\backdrops\$bk.jpg",$b); $okB++ } catch { $failB++ }
  Start-Sleep -Milliseconds 150
}
"backdrops OK=$okB skip=$skipB fail=$failB"
