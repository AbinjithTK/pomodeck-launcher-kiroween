// Traces the AI image into an editable vector that matches it exactly, then saves pomo-spooky-exact.ai.
// Run from build-exact.ps1 (Illustrator COM). Paths are next to this file.
var dir = new File($.fileName).parent.fsName;
var doc = app.documents.add(DocumentColorSpace.RGB, 1024, 1024);
var img = new File(dir + "/reference-ai.png");
var placed = doc.layers[0].placedItems.add();
placed.file = img;
// Fit the 1254 px image to the 1024 artboard.
var ab = doc.artboards[0].artboardRect; // [left, top, right, bottom]
placed.width = ab[2] - ab[0];
placed.height = ab[1] - ab[3];
placed.left = ab[0];
placed.top = ab[1];

var traced = placed.trace();
var o = traced.tracing.tracingOptions;
o.tracingMode = TracingModeType.TRACINGMODECOLOR;
o.tracingColorTypeValue = TracingColorType.TRACINGLIMITEDCOLOR;
o.colorFidelity = 70;
o.colors = 14;
o.pathFidelity = 92;
o.cornerFidelity = 85;
o.noiseFidelity = 6;
o.tracingMethod = TracingMethodType.TRACINGMETHODABUTTING;
o.fills = true;
o.strokes = false;
o.snapCurveToLines = false;
o.ignoreWhite = false;
app.redraw();
var art = traced.tracing.expandTracing();
art.name = "Pomo traced";
doc.layers[0].name = "Pomo";

var save = new IllustratorSaveOptions();
save.pdfCompatible = true;
doc.saveAs(new File(dir + "/pomo-spooky-exact.ai"), save);

var png = new ExportOptionsPNG24();
png.artBoardClipping = true;
png.horizontalScale = 100; png.verticalScale = 100;
doc.exportFile(new File(dir + "/pomo-spooky-exact-preview.png"), ExportType.PNG24, png);

var count = art.typename == "GroupItem" ? art.pageItems.length : 1;
doc.close(SaveOptions.DONOTSAVECHANGES);
"paths: " + count;
