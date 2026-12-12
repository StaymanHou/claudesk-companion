// M2 WP4.1: what the Mac's U.S. keyboard layout really types for a key sequence, read with
// UCKeyTranslate from the layout's own data (com.apple.keylayout.US). Read-only: it takes no focus,
// opens no window and sends no keys, so it is safe on the shared Mac.
//
//   swift probes/m2wp4/option-table.swift --dump          every ⌥ / ⌥⇧ key and every dead key + base key
//   swift probes/m2wp4/option-table.swift < keymap.tsv     check KeyMapper's table (exported by KeyMapperTest)
//
// keymap.tsv lines: `<code point hex>\t<mods>:<usage>,<mods>:<usage>…`, where mods are HID modifier
// bits (0x02 ⇧, 0x04 ⌥) and usage is the HID keyboard usage, both hex. Check mode prints one line per
// row (`ok` or `MISMATCH`) and exits 1 on any mismatch, 2 on bad input or no layout.
import Carbon
import Foundation

// HID keyboard usage → macOS virtual key code (ANSI), for every key KeyMapper uses.
let usageToVK: [Int: UInt16] = [
    0x04: 0x00, 0x05: 0x0B, 0x06: 0x08, 0x07: 0x02, 0x08: 0x0E, 0x09: 0x03, 0x0A: 0x05, 0x0B: 0x04,
    0x0C: 0x22, 0x0D: 0x26, 0x0E: 0x28, 0x0F: 0x25, 0x10: 0x2E, 0x11: 0x2D, 0x12: 0x1F, 0x13: 0x23,
    0x14: 0x0C, 0x15: 0x0F, 0x16: 0x01, 0x17: 0x11, 0x18: 0x20, 0x19: 0x09, 0x1A: 0x0D, 0x1B: 0x07,
    0x1C: 0x10, 0x1D: 0x06,
    0x1E: 0x12, 0x1F: 0x13, 0x20: 0x14, 0x21: 0x15, 0x22: 0x17, 0x23: 0x16, 0x24: 0x1A, 0x25: 0x1C,
    0x26: 0x19, 0x27: 0x1D,
    0x2C: 0x31, 0x2D: 0x1B, 0x2E: 0x18, 0x2F: 0x21, 0x30: 0x1E, 0x31: 0x2A, 0x33: 0x29, 0x34: 0x27,
    0x35: 0x32, 0x36: 0x2B, 0x37: 0x2F, 0x38: 0x2C,
]

func fail(_ msg: String, _ code: Int32) -> Never {
    FileHandle.standardError.write((msg + "\n").data(using: .utf8)!)
    exit(code)
}

guard
    let list = TISCreateInputSourceList(
        [kTISPropertyInputSourceID as String: "com.apple.keylayout.US"] as CFDictionary, true
    )?.takeRetainedValue() as? [TISInputSource],
    let source = list.first,
    let raw = TISGetInputSourceProperty(source, kTISPropertyUnicodeKeyLayoutData)
else { fail("no com.apple.keylayout.US layout data", 2) }
let layoutData = Unmanaged<CFData>.fromOpaque(raw).takeUnretainedValue() as Data

/// Type [steps] (HID mods, usage) in order, carrying dead-key state; the text the layout produces.
func type(_ steps: [(Int, Int)]) -> String? {
    var dead: UInt32 = 0
    var out = ""
    for (mods, usage) in steps {
        guard let vk = usageToVK[usage] else { return nil }
        // HID bits → Carbon modifier state (>> 8): ⇧ 0x02, ⌥ 0x08, ⌃ 0x10, ⌘ 0x01.
        var carbon: UInt32 = 0
        if mods & 0x02 != 0 { carbon |= 0x02 }
        if mods & 0x04 != 0 { carbon |= 0x08 }
        if mods & 0x01 != 0 { carbon |= 0x10 }
        if mods & 0x08 != 0 { carbon |= 0x01 }
        var chars = [UniChar](repeating: 0, count: 8)
        var len = 0
        let status = layoutData.withUnsafeBytes { buf -> OSStatus in
            UCKeyTranslate(
                buf.bindMemory(to: UCKeyboardLayout.self).baseAddress!, vk, UInt16(kUCKeyActionDown),
                carbon, UInt32(LMGetKbdType()), 0, &dead, chars.count, &len, &chars
            )
        }
        if status != noErr { return nil }
        out += String(utf16CodeUnits: chars, count: len)
    }
    return out
}

func hex(_ s: String) -> String { s.unicodeScalars.map { String(format: "U+%04X", $0.value) }.joined(separator: " ") }

if CommandLine.arguments.contains("--dump") {
    // Single ⌥ and ⌥⇧ keys, then each dead key (a ⌥ key that types nothing) followed by every
    // printable base key, plain and shifted.
    let usages = usageToVK.keys.sorted()
    var deadKeys: [(Int, Int)] = []
    for mods in [0x04, 0x06] {
        for u in usages {
            guard let t = type([(mods, u)]) else { continue }
            if t.isEmpty { deadKeys.append((mods, u)); continue }
            print(String(format: "single\t%02x:%02x\t", mods, u) + "\(t)\t\(hex(t))")
        }
    }
    for (dm, du) in deadKeys {
        for bm in [0x00, 0x02] {
            for u in usages {
                guard let t = type([(dm, du), (bm, u)]), t.count == 1 else { continue }
                print(String(format: "dead\t%02x:%02x,%02x:%02x\t", dm, du, bm, u) + "\(t)\t\(hex(t))")
            }
        }
    }
    exit(0)
}

var mismatches = 0
var rows = 0
while let line = readLine() {
    if line.isEmpty || line.hasPrefix("#") { continue }
    let cols = line.split(separator: "\t")
    guard cols.count == 2, let cp = UInt32(cols[0], radix: 16), let scalar = Unicode.Scalar(cp) else {
        fail("bad line: \(line)", 2)
    }
    var steps: [(Int, Int)] = []
    for step in cols[1].split(separator: ",") {
        let p = step.split(separator: ":")
        guard p.count == 2, let m = Int(p[0], radix: 16), let u = Int(p[1], radix: 16) else { fail("bad step: \(line)", 2) }
        steps.append((m, u))
    }
    rows += 1
    let expected = String(Character(scalar))
    let got = type(steps)
    if got == expected {
        print("ok\t\(expected)\t\(cols[1])")
    } else {
        mismatches += 1
        print("MISMATCH\t\(hex(expected))\t\(cols[1])\tgot \(got.map(hex) ?? "untranslatable")")
    }
}
print("rows=\(rows) mismatches=\(mismatches)")
exit(mismatches == 0 && rows > 0 ? 0 : 1)
