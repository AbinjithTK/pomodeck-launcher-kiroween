// Exports the ghost-free traced Pomo as plain SVG, so the app can draw each part on its own.
var dir = new File($.fileName).parent.fsName;
var doc = app.open(new File(dir + "/pomo-spooky-noghost.ai"));
var o = new ExportOptionsSVG();
o.embedRasterImages = false;
o.coordinatePrecision = 2;
o.fontType = SVGFontType.OUTLINEFONT;
o.cssProperties = SVGCSSPropertyLocation.PRESENTATIONATTRIBUTES;
o.documentEncoding = SVGDocumentEncoding.UTF8;
doc.exportFile(new File(dir + "/pomo-spooky-noghost.svg"), ExportType.SVG, o);
doc.close(SaveOptions.DONOTSAVECHANGES);
"ok";
