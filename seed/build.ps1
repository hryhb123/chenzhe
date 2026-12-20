$ErrorActionPreference='Continue'
$dir='D:\chenzhe\yingyongkaifa\MovieTracker\seed'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$src='D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache\tmdb-http\b49fe0e8e0067a3965b65f910a69e531.1'
$in=[IO.File]::OpenRead($src); $gz=New-Object IO.Compression.GzipStream($in,[IO.Compression.CompressionMode]::Decompress); $out=[IO.File]::Create("$dir\popular.json"); $gz.CopyTo($out); $out.Close(); $gz.Close(); $in.Close()
$json=Get-Content "$dir\popular.json" -Raw | ConvertFrom-Json
Write-Host "results count: $($json.results.Count)"
foreach($r in $json.results){
  $id=$r.id
  $url="https://api.themoviedb.org/3/movie/$id"
  $key=[BitConverter]::ToString(([Security.Cryptography.MD5]::Create()).ComputeHash([Text.Encoding]::UTF8.GetBytes($url))).Replace('-','').ToLower()
  "$id $key"
}
Write-Host '--- actual seed filenames + first detail meta head ---'
Get-ChildItem 'D:\chenzhe\yingyongkaifa\MovieTracker\app\src\main\assets\offline-cache\tmdb-http' | Select-Object Name,Length | Format-Table -AutoSize
