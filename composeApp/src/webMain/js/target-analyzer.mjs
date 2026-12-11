// Offline client-side HTML5 Canvas computer-vision analyzer for 12" Splatterburst & bullseye targets.
// Runs 100% locally in-browser with zero external network calls.

/**
 * Analyzes an offscreen canvas containing a target photo:
 * 1. Auto-detects the dark circular target disc + outer rim radius.
 * 2. Refines the aim center (POA) using the red center bullseye.
 * 3. Detects chartreuse splatter shot candidates while suppressing thin yellow ring/crosshair lines,
 *    black paster slivers, and off-target cardboard holes.
 */
export function analyzeTargetImage(img) {
  const naturalW = img.naturalWidth || img.width || 1;
  const naturalH = img.naturalHeight || img.height || 1;
  const aspectRatio = naturalW / naturalH;

  const maxDim = 480;
  const scale = Math.min(1, maxDim / Math.max(naturalW, naturalH));
  const w = Math.max(32, Math.round(naturalW * scale));
  const h = Math.max(32, Math.round(naturalH * scale));

  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d", { willReadFrequently: true });
  ctx.drawImage(img, 0, 0, w, h);
  const { data } = ctx.getImageData(0, 0, w, h);

  // --- 1. Detect dark circular target disc via X/Y density projections ---
  const rowDark = new Int32Array(h);
  const colDark = new Int32Array(w);
  for (let y = 0; y < h; y++) {
    let rowSum = 0;
    const rowOff = y * w * 4;
    for (let x = 0; x < w; x++) {
      const idx = rowOff + x * 4;
      const r = data[idx];
      const g = data[idx + 1];
      const b = data[idx + 2];
      const lum = 0.299 * r + 0.587 * g + 0.114 * b;
      const sat = Math.max(r, g, b) - Math.min(r, g, b);
      // Dark black/charcoal target surface (or red bullseye inside target)
      const isDarkTarget = lum < 88 && sat < 65;
      if (isDarkTarget) {
        rowSum++;
        colDark[x]++;
      }
    }
    rowDark[y] = rowSum;
  }

  let maxRowDark = 0;
  for (let y = 0; y < h; y++) if (rowDark[y] > maxRowDark) maxRowDark = rowDark[y];
  let maxColDark = 0;
  for (let x = 0; x < w; x++) if (colDark[x] > maxColDark) maxColDark = colDark[x];

  let cx = w * 0.5;
  let cy = h * 0.5;
  let radiusPx = Math.min(w, h) * 0.38;
  let autoCalibrated = false;

  if (maxRowDark > w * 0.25 && maxColDark > h * 0.20) {
    const rowThresh = Math.max(12, Math.round(maxRowDark * 0.16));
    const colThresh = Math.max(12, Math.round(maxColDark * 0.16));

    // Find longest contiguous span above threshold in Y and X (ignores stray specks on white backer)
    const [yMin, yMax] = longestSpan(rowDark, rowThresh);
    const [xMin, xMax] = longestSpan(colDark, colThresh);

    if (yMax > yMin + 30 && xMax > xMin + 30) {
      cx = (xMin + xMax) / 2.0;
      cy = (yMin + yMax) / 2.0;
      // Add ~1.8% for the bright yellow outer rim surrounding the dark disc
      radiusPx = (((xMax - xMin) + (yMax - yMin)) / 4.0) * 1.018;
      autoCalibrated = true;
    }
  }

  // --- 2. Refine center (POA) using the red center bullseye ---
  if (autoCalibrated) {
    const searchR = radiusPx * 0.28;
    const x0 = Math.max(0, Math.floor(cx - searchR));
    const x1 = Math.min(w - 1, Math.ceil(cx + searchR));
    const y0 = Math.max(0, Math.floor(cy - searchR));
    const y1 = Math.min(h - 1, Math.ceil(cy + searchR));

    let redSumX = 0;
    let redSumY = 0;
    let redCount = 0;
    for (let y = y0; y <= y1; y++) {
      const rowOff = y * w * 4;
      for (let x = x0; x <= x1; x++) {
        const dx = x - cx;
        const dy = y - cy;
        if (dx * dx + dy * dy > searchR * searchR) continue;
        const idx = rowOff + x * 4;
        const r = data[idx];
        const g = data[idx + 1];
        const b = data[idx + 2];
        if (r > 125 && r - g > 48 && r - b > 48) {
          redSumX += x;
          redSumY += y;
          redCount++;
        }
      }
    }
    if (redCount >= 30) {
      cx = redSumX / redCount;
      cy = redSumY / redCount;
    }
  }

  // --- 3. Detect chartreuse splatter shot candidates inside the 12" rim ---
  const rawMask = new Uint8Array(w * h);
  const innerLimitSq = (radiusPx * 0.92) * (radiusPx * 0.92);

  for (let y = 1; y < h - 1; y++) {
    const dy = y - cy;
    const rowOff = y * w * 4;
    const maskOff = y * w;
    for (let x = 1; x < w - 1; x++) {
      const dx = x - cx;
      if (dx * dx + dy * dy > innerLimitSq) continue;
      const idx = rowOff + x * 4;
      const r = data[idx];
      const g = data[idx + 1];
      const b = data[idx + 2];
      // Bright yellow/chartreuse splatter signature
      if (r >= 145 && g >= 148 && b <= 145 && (g - b) >= 42 && (r - b) >= 35) {
        rawMask[maskOff + x] = 1;
      }
    }
  }

  // Morphological thinning rejection: thin 1-2px yellow crosshair/ring lines have <= 5 of 9 neighbors
  const cleanMask = new Uint8Array(w * h);
  for (let y = 1; y < h - 1; y++) {
    const maskOff = y * w;
    for (let x = 1; x < w - 1; x++) {
      if (!rawMask[maskOff + x]) continue;
      let count = 0;
      for (let ky = -1; ky <= 1; ky++) {
        const kOff = (y + ky) * w + x;
        count += rawMask[kOff - 1] + rawMask[kOff] + rawMask[kOff + 1];
      }
      if (count >= 7) {
        cleanMask[maskOff + x] = 1;
      }
    }
  }

  // BFS connected components
  const visited = new Uint8Array(w * h);
  const minBlobArea = Math.max(12, Math.round(Math.pow(radiusPx * 0.022, 2)));
  const singleShotRefArea = Math.max(45, Math.round(Math.pow(radiusPx * 0.055, 2)));
  const blobs = [];

  for (let y = 1; y < h - 1; y++) {
    for (let x = 1; x < w - 1; x++) {
      const start = y * w + x;
      if (!cleanMask[start] || visited[start]) continue;

      const queue = [start];
      visited[start] = 1;
      let head = 0;
      let sumX = 0;
      let sumY = 0;
      let minX = x, maxX = x, minY = y, maxY = y;

      while (head < queue.length) {
        const curr = queue[head++];
        const py = (curr / w) | 0;
        const px = curr - py * w;
        sumX += px;
        sumY += py;
        if (px < minX) minX = px;
        if (px > maxX) maxX = px;
        if (py < minY) minY = py;
        if (py > maxY) maxY = py;

        const neighbors = [curr - 1, curr + 1, curr - w, curr + w];
        for (let i = 0; i < 4; i++) {
          const nb = neighbors[i];
          if (nb >= 0 && nb < w * h && cleanMask[nb] && !visited[nb]) {
            visited[nb] = 1;
            queue.push(nb);
          }
        }
      }

      const area = queue.length;
      if (area < minBlobArea) continue;

      const bw = maxX - minX + 1;
      const bh = maxY - minY + 1;
      const elongation = Math.max(bw, bh) / Math.max(1, Math.min(bw, bh));
      const fillRatio = area / Math.max(1, bw * bh);

      // Reject thin crescent slivers peeking out from black pasters or thin line intersections
      if (elongation > 3.2 && fillRatio < 0.45) continue;
      if (area < minBlobArea * 2 && elongation > 2.6) continue;

      blobs.push({
        x: (sumX / area) / w,
        y: (sumY / area) / h,
        area,
        isLargeCluster: area > singleShotRefArea * 2.2
      });
    }
  }

  // Keep up to 40 strongest blobs sorted by area descending
  blobs.sort((a, b) => b.area - a.area);
  const topBlobs = blobs.slice(0, 40);
  const hasRaggedCluster = topBlobs.some((b) => b.isLargeCluster);

  return {
    calibration: {
      centerX: clamp01(cx / w),
      centerY: clamp01(cy / h),
      radiusNorm: Math.max(0.08, Math.min(0.49, radiusPx / w)),
      aspectRatio
    },
    candidateShots: topBlobs.map((b) => ({ x: clamp01(b.x), y: clamp01(b.y) })),
    autoCalibrated,
    hasRaggedCluster
  };
}

function longestSpan(arr, threshold) {
  let bestStart = 0;
  let bestEnd = 0;
  let curStart = -1;
  for (let i = 0; i < arr.length; i++) {
    if (arr[i] >= threshold) {
      if (curStart === -1) curStart = i;
      if (i - curStart > bestEnd - bestStart) {
        bestStart = curStart;
        bestEnd = i;
      }
    } else {
      curStart = -1;
    }
  }
  return [bestStart, bestEnd];
}

function clamp01(v) {
  return Math.max(0.0, Math.min(1.0, v));
}
