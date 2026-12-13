import Foundation
import UIKit
import CoreGraphics
import ComposeApp

/// Normalizes UIImage orientation, renders an RGBA pixel buffer (<= 480 px) for the shared Kotlin
/// SplatterburstCv detector, and produces JPEG preview + <= 42 KB Firestore-synced thumbnail URLs.
enum IosTargetPhotoHelper {
    private static let maxDecodeEdge: CGFloat = 1600
    private static let cvMaxDim: CGFloat = 480
    private static let previewMaxEdge: CGFloat = 960
    private static let maxThumbnailChars = 42_000

    static func process(image: UIImage) -> String? {
        let oriented = normalizeAndScale(image: image, maxEdge: maxDecodeEdge)
        let naturalW = max(1, Int(round(oriented.size.width)))
        let naturalH = max(1, Int(round(oriented.size.height)))

        let cvScale = min(1.0, cvMaxDim / CGFloat(max(naturalW, naturalH)))
        let cvW = max(32, Int(round(CGFloat(naturalW) * cvScale)))
        let cvH = max(32, Int(round(CGFloat(naturalH) * cvScale)))

        let rgbaBase64 = renderRgbaBase64(image: oriented, width: cvW, height: cvH) ?? ""
        let previewDataUrl = encodeJpegDataUrl(image: oriented, maxEdge: previewMaxEdge, quality: 0.82)
        guard !previewDataUrl.isEmpty else { return nil }

        let thumbnailDataUrl = encodeSyncedThumbnailDataUrl(image: oriented)
        let byteSize = (previewDataUrl.count * 3) / 4

        return IosTargetAnalyzerHelper.shared.analyzeAndBuildPhotoJson(
            rgbaBase64: rgbaBase64,
            cvWidth: Int32(cvW),
            cvHeight: Int32(cvH),
            naturalWidth: Int32(naturalW),
            naturalHeight: Int32(naturalH),
            previewDataUrl: previewDataUrl,
            thumbnailDataUrl: thumbnailDataUrl,
            byteSize: Int32(byteSize)
        )
    }

    private static func normalizeAndScale(image: UIImage, maxEdge: CGFloat) -> UIImage {
        let rawW = max(1, image.size.width * image.scale)
        let rawH = max(1, image.size.height * image.scale)
        let longEdge = max(rawW, rawH)
        let ratio = longEdge > maxEdge ? (maxEdge / longEdge) : 1.0
        let targetSize = CGSize(
            width: max(1, floor(rawW * ratio)),
            height: max(1, floor(rawH * ratio))
        )

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
    }

    private static func renderRgbaBase64(image: UIImage, width: Int, height: Int) -> String? {
        guard let cgImage = image.cgImage else { return nil }
        let bytesPerRow = width * 4
        var buffer = [UInt8](repeating: 0, count: height * bytesPerRow)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue

        guard let ctx = CGContext(
            data: &buffer,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: bytesPerRow,
            space: colorSpace,
            bitmapInfo: bitmapInfo
        ) else {
            return nil
        }

        ctx.interpolationQuality = .medium
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))
        return Data(buffer).base64EncodedString()
    }

    private static func encodeJpegDataUrl(image: UIImage, maxEdge: CGFloat, quality: CGFloat) -> String {
        let scaled = normalizeAndScale(image: image, maxEdge: maxEdge)
        guard let data = scaled.jpegData(compressionQuality: quality) else { return "" }
        return "data:image/jpeg;base64,\(data.base64EncodedString())"
    }

    private static func encodeSyncedThumbnailDataUrl(image: UIImage) -> String {
        let attempts: [(CGFloat, CGFloat)] = [
            (420, 0.65),
            (360, 0.55),
            (280, 0.48)
        ]
        var lastUrl = ""
        for (edge, quality) in attempts {
            lastUrl = encodeJpegDataUrl(image: image, maxEdge: edge, quality: quality)
            if lastUrl.count <= maxThumbnailChars {
                return lastUrl
            }
        }
        return lastUrl
    }
}
