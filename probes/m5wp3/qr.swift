// M5 WP3: the stand-in's QR helper, on macOS CoreImage only (no app opens, nothing installed).
//
//   swift probes/m5wp3/qr.swift render <text-file> <png>   QR (ECC M, 12 px modules, 4-module quiet zone) → PNG
//   swift probes/m5wp3/qr.swift matrix <text-file>         the module grid, one row per line of 0/1 (for a terminal view)
//   swift probes/m5wp3/qr.swift decode <png>               the payload CIDetector reads back, on stdout
//
// The payload is read from a file (mode 600 in the run dir), never from argv, so it never shows in `ps`.
import AppKit
import CoreImage

let a = CommandLine.arguments
func fail(_ m: String) -> Never { FileHandle.standardError.write((m + "\n").data(using: .utf8)!); exit(2) }
guard a.count >= 3 else { fail("usage: qr.swift render <text-file> <png> | matrix <text-file> | decode <png>") }

func code(_ path: String) -> CIImage {
    guard let text = try? String(contentsOfFile: path, encoding: .utf8) else { fail("unreadable payload file") }
    let f = CIFilter(name: "CIQRCodeGenerator")!
    f.setValue(text.trimmingCharacters(in: .newlines).data(using: .utf8), forKey: "inputMessage")
    f.setValue("M", forKey: "inputCorrectionLevel")
    return f.outputImage!
}

switch a[1] {
case "render":
    guard a.count == 4 else { fail("render <text-file> <png>") }
    let big = code(a[2]).transformed(by: CGAffineTransform(scaleX: 12, y: 12))
    let m: CGFloat = 48
    let moved = big.transformed(by: CGAffineTransform(translationX: m, y: m))
    let page = CIImage(color: .white).cropped(to: CGRect(x: 0, y: 0, width: big.extent.width + 2 * m,
                                                         height: big.extent.height + 2 * m))
    let rep = NSBitmapImageRep(ciImage: moved.composited(over: page))
    do { try rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: a[3])) } catch {
        fail("couldn't write the PNG")
    }
case "matrix":
    let img = code(a[2])
    let ctx = CIContext()
    guard let cg = ctx.createCGImage(img, from: img.extent) else { fail("render failed") }
    let rep = NSBitmapImageRep(cgImage: cg)
    var out = ""
    for y in 0..<rep.pixelsHigh {
        for x in 0..<rep.pixelsWide {
            let c = rep.colorAt(x: x, y: y)!.usingColorSpace(.deviceGray)!
            out += c.whiteComponent < 0.5 ? "1" : "0"
        }
        out += "\n"
    }
    print(out, terminator: "")
case "decode":
    guard let img = CIImage(contentsOf: URL(fileURLWithPath: a[2])) else { fail("unreadable PNG") }
    let det = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])!
    guard let f = det.features(in: img).first as? CIQRCodeFeature, let s = f.messageString else { fail("no QR found") }
    print(s)
default:
    fail("unknown mode")
}
