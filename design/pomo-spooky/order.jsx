// Prints the stacking order inside the traced group, top first, so fixes go to the right depth.
var dir = new File($.fileName).parent.fsName;
var doc = app.open(new File(dir + "/pomo-spooky-noghost.ai"));
var g = doc.groupItems[0];
var out = [];
for (var i = 0; i < g.pageItems.length; i++) {
  var p = g.pageItems[i];
  var f = p.typename == "PathItem" ? p.fillColor : (p.pathItems && p.pathItems.length ? p.pathItems[0].fillColor : null);
  var c = f && f.typename == "RGBColor" ? Math.round(f.red) + "," + Math.round(f.green) + "," + Math.round(f.blue) : "?";
  var b = p.geometricBounds;
  out.push(i + " " + p.typename + " " + (p.name || "") + " fill=" + c + " w=" + Math.round(b[2] - b[0]) + (p.typename == "CompoundPathItem" ? " parts=" + p.pathItems.length : ""));
}
var n = doc.groupItems.length;
doc.close(SaveOptions.DONOTSAVECHANGES);
"groups=" + n + "\n" + out.join("\n");
