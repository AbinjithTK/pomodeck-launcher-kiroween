# Opens pomo-spooky.svg in Illustrator, saves it as pomo-spooky.ai, and exports a PNG preview.
$ErrorActionPreference = 'Stop'
$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$ai = New-Object -ComObject Illustrator.Application
$ai.UserInteractionLevel = -1  # no dialogs
$doc = $ai.Open((Join-Path $dir 'pomo-spooky.svg'))
# The SVG opens as one layer holding one group per part. Give each part its own named layer, in the same stacking order.
$jsx = @'
var doc = app.activeDocument;
var src = doc.layers[0];
var groups = [];
for (var i = 0; i < src.groupItems.length; i++) if (src.groupItems[i].parent == src) groups.push(src.groupItems[i]);
for (var i = 0; i < groups.length; i++) { // top part first; each next layer lands just under it
  var g = groups[i];
  var l = doc.layers.add();
  l.name = g.name || ("Part " + i);
  l.move(src, ElementPlacement.PLACEBEFORE);
  g.move(l, ElementPlacement.PLACEATBEGINNING);
}
for (var i = 0; i < doc.layers.length; i++) {
  var l = doc.layers[i];
  if (l.name == "Reference") { l.visible = false; l.locked = true; }
  if (l.name == "Background") l.locked = true;
}
if (src.pageItems.length == 0) src.remove();
'@
$ai.DoJavaScript($jsx) | Out-Null
$save = New-Object -ComObject Illustrator.IllustratorSaveOptions
$save.PDFCompatible = $true
$doc.SaveAs((Join-Path $dir 'pomo-spooky.ai'), $save)
$png = New-Object -ComObject Illustrator.ExportOptionsPNG24
$png.ArtBoardClipping = $true
$png.HorizontalScale = 100; $png.VerticalScale = 100
$doc.Export((Join-Path $dir 'pomo-spooky-preview.png'), 5, $png)
"layers: " + (($doc.Layers | ForEach-Object { $_.Name }) -join ', ')
$doc.Close(2)  # do not save changes again
"done"
