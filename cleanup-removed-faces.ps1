# Removes the 14 dropped background HTMLs from faces-core and syncs Android + PC
$removed = @(
  "02 tlou-part1-window-bg.html"
  "04 tlou-part2-boat-bg.html"
  "09 spirited-away-train-bg.html"
  "11 your-name-comet-bg.html"
  "13 cyberpunk-edgerunners-moon-bg.html"
  "15 chainsawman-darkness-devil-bg.html"
  "16 aurora.html"
  "17 jujutsu-kaisen-bg.html"
  "19 death-note-l-bg.html"
  "20 ballpit.html"
  "21 naruto-dojutsu-bg.html"
  "23 demon-slayer-hinokami-bg.html"
  "24 evangelion-bg.html"
  "33 alpine_meadow_pixel_art_background.html"
)
foreach ($f in $removed) {
  $p = Join-Path "faces-core\bgs" $f
  if (Test-Path $p) {
    Remove-Item -LiteralPath $p -Force
    Write-Host "Removed $p"
  }
}
node scripts/sync-faces.mjs
