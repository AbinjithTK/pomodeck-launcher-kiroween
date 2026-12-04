// Opens the traced Pomo, takes the ghost out, and fills the tomato and background where it was.
// Saves pomo-spooky-noghost.ai with layers: Pomo (traced art), Tomato fill, Background.
var dir = new File($.fileName).parent.fsName;
var doc = app.open(new File(dir + "/pomo-spooky-exact.ai"));
var art = doc.layers[0];

// The ghost sits top right: x 610..840, y 180..410 from the top of the 1024 artboard.
function inGhost(b) { // b = [left, top, right, bottom], y up from the artboard bottom-left in this doc
  var t = doc.artboards[0].artboardRect[1];
  var l = b[0], r = b[2], top = t - b[1], bot = t - b[3];
  var cx = (l + r) / 2, cy = (top + bot) / 2;
  return cx > 610 && cx < 845 && cy > 180 && cy < 415 && (r - l) < 260 && (bot - top) < 260;
}
function lightness(c) {
  if (c.typename == "RGBColor") return (c.red + c.green + c.blue) / 3;
  if (c.typename == "GrayColor") return 255 - c.gray * 2.55;
  return -1;
}
function isRed(c) { return c.typename == "RGBColor" && c.red > 150 && c.green < 80 && c.blue < 80; }

var removed = 0;
var all = [];
for (var i = 0; i < doc.pathItems.length; i++) all.push(doc.pathItems[i]);
for (var i = 0; i < doc.compoundPathItems.length; i++) all.push(doc.compoundPathItems[i]);
for (var i = all.length - 1; i >= 0; i--) {
  var p = all[i];
  var fill = p.typename == "PathItem" ? p.fillColor : (p.pathItems.length ? p.pathItems[0].fillColor : null);
  if (!fill) continue;
  var L = lightness(fill);
  // White and pale grey ghost body, and its small dark eyes.
  if (inGhost(p.geometricBounds) && (L > 170 || (L >= 0 && L < 60 && !isRed(fill)))) {
    var b = p.geometricBounds;
    var w = b[2] - b[0];
    if (L < 60 && w > 400) continue; // the black background spans the artboard; the ghost's dark edge and eyes are small
    p.remove(); removed++;
  }
}

// Where the ghost was, the tomato and the night show through: a red body shape slipped in just under the traced red,
// and above the traced black background, so it only shows in the gap the ghost left.
var abr = doc.artboards[0].artboardRect;
var t = abr[1];
var redBody = null, night = null;
for (var i = 0; i < doc.compoundPathItems.length; i++) {
  var c = doc.compoundPathItems[i];
  var f = c.pathItems.length ? c.pathItems[0].fillColor : null;
  var w = c.geometricBounds[2] - c.geometricBounds[0];
  if (f && f.typename == "RGBColor" && f.red > 180 && f.green < 40 && w > 500 && w < 700) redBody = c;
  if (f && f.typename == "RGBColor" && f.red < 10 && w > 1000) night = c;
}
// The ghost's paws left small dark bits that belong to the background shape itself; take those parts out of it.
for (var k = night.pathItems.length - 1; k >= 0; k--) {
  var sp = night.pathItems[k];
  var sb = sp.geometricBounds;
  if ((sb[2] - sb[0]) < 120 && inGhost(sb)) { sp.remove(); removed++; }
}
var red = new RGBColor(); red.red = 217; red.green = 2; red.blue = 1;
// Tomato body: centre (513, 541) from the top, as wide and tall as the traced red shape.
var rb = redBody.geometricBounds;
var e = art.pathItems.ellipse(rb[1], rb[0], rb[2] - rb[0], rb[1] - rb[3]);
e.fillColor = red; e.stroked = false; e.name = "Tomato under ghost";
e.move(redBody, ElementPlacement.PLACEAFTER);
// The tomato's shoulder is fuller than an ellipse where the ghost's paws sat; two small patches round it out.
// The shoulder follows a circle (centre 513,548 from the top, radius 296) better than the ellipse does.
var cr = 296, ccx = 513, ccy = 548;
// It is clipped to the patch where the ghost was, so the rest of the tomato's edge is untouched.
var clipGroup = art.groupItems.add(); clipGroup.name = "Shoulder fill";
var shoulder = clipGroup.pathItems.ellipse(t - (ccy - cr), ccx - cr, cr * 2, cr * 2);
shoulder.fillColor = red; shoulder.stroked = false;
var win = clipGroup.pathItems.rectangle(t - 180, 600, 260, 240); // x 600..860, y 180..420 from the top
win.clipping = true;
clipGroup.clipped = true;
clipGroup.move(redBody, ElementPlacement.PLACEAFTER);
// And night behind everything, for the part of the gap outside the tomato.
var black = new RGBColor(); black.red = 2; black.green = 2; black.blue = 3;
var sky = art.pathItems.rectangle(abr[1], abr[0], abr[2] - abr[0], abr[1] - abr[3]);
sky.fillColor = black; sky.stroked = false; sky.name = "Night";
sky.move(night, ElementPlacement.PLACEAFTER);
art.name = "Pomo";

var save = new IllustratorSaveOptions(); save.pdfCompatible = true;
doc.saveAs(new File(dir + "/pomo-spooky-noghost.ai"), save);
var png = new ExportOptionsPNG24(); png.artBoardClipping = true;
doc.exportFile(new File(dir + "/pomo-spooky-noghost-preview.png"), ExportType.PNG24, png);
doc.close(SaveOptions.DONOTSAVECHANGES);
"removed " + removed;
