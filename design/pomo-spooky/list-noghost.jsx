// Lists every traced shape near the ghost: fill colour, size and centre (from the top of the artboard).
var dir = new File($.fileName).parent.fsName;
var doc = app.open(new File(dir + "/pomo-spooky-noghost.ai"));
var t = doc.artboards[0].artboardRect[1];
var out = [];
function col(c) { return c.typename == "RGBColor" ? Math.round(c.red) + "," + Math.round(c.green) + "," + Math.round(c.blue) : c.typename; }
function look(p, kind) {
  var b = p.geometricBounds;
  var cx = (b[0] + b[2]) / 2, cy = t - (b[1] + b[3]) / 2;
  var w = b[2] - b[0], h = b[1] - b[3];
  if (b[2] > 600 && b[0] < 860 && (t - b[3]) > 170 && (t - b[1]) < 430) {
    var f = kind == "P" ? p.fillColor : (p.pathItems.length ? p.pathItems[0].fillColor : null);
    out.push(kind + " fill=" + (f ? col(f) : "none") + " w=" + Math.round(w) + " h=" + Math.round(h) + " c=" + Math.round(cx) + "," + Math.round(cy) + " parent=" + p.parent.typename);
  }
}
for (var i = 0; i < doc.pathItems.length; i++) if (doc.pathItems[i].parent.typename != "CompoundPathItem") look(doc.pathItems[i], "P");
for (var i = 0; i < doc.compoundPathItems.length; i++) look(doc.compoundPathItems[i], "C");
doc.close(SaveOptions.DONOTSAVECHANGES);
out.join("\n");
