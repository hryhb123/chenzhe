$ErrorActionPreference='Continue'
$dir='D:\chenzhe\yingyongkaifa\MovieTracker\seed'
New-Item -ItemType Directory -Force "$dir\details" | Out-Null
New-Item -ItemType Directory -Force "$dir\backdrops" | Out-Null
$KEY='004f7d8c4452c34526eed5792039259e'
# 用 .NET WebClient(跟随系统代理,与 App 走同一条网络路径)
Add-Type -AssemblyName System.Net
$wc=New-Object Net.WebClient
try {
  $pr=[Net.WebRequest]::GetSystemWebProxy(); $wc.Proxy=$pr
} catch {}
$sha=[Security.Cryptography.SHA256]::Create()
function Hex256($s){ ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($s))|ForEach-Object{$_.ToString('x2')}) -join '' }
# 已有 coil 缓存键,用来跳过已下载图片
$ic='D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache\image_cache'
$names=Get-ChildItem $ic -Filter '*.0' | ForEach-Object { $_.Name -replace '\.0$','' }

$json=Get-Content "$dir\popular.json" -Raw -Encoding UTF8 | ConvertFrom-Json
Write-Host "list count: $($json.results.Count)"
$okD=0; $failD=@(); $okB=0; $failB=@(); $skipB=0
foreach($m in $json.results){
  $id=$m.id
  # --- 详情 JSON ---
  $du="https://api.themoviedb.org/3/movie/$id`?api_key=$KEY&language=zh-CN"
  try {
    $bytes=$wc.DownloadData($du)
    [IO.File]::WriteAllBytes("$dir\details\$id.json",$bytes)
    $okD++
  } catch { $failD+=$id }
  Start-Sleep -Milliseconds 350
  # --- 背景图 w780 ---
  if($m.backdrop_path){
    $bu="https://image.tmdb.org/t/p/w780$($m.backdrop_path)"
    if($names -contains (Hex256 $bu)){ $skipB++; Write-Host "bd cached: $id" }
    else {
      try { $b=$wc.DownloadData($bu); [IO.File]::WriteAllBytes("$dir\backdrops\$id.jpg",$b); $okB++ }
      catch { $failB+=$id }
      Start-Sleep -Milliseconds 350
    }
  }
}
Write-Host "details OK=$okD FAIL=[$($failD -join ',')]"
Write-Host "backdrops OK=$okB CACHED=$skipB FAIL=[$($failB -join ',')]"
