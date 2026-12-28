#!/usr/bin/env python3
"""
Generates print-ready 300-DPI vector PDFs for the E2 Gun Vault x RangeVault 4x6 insert card.

Outputs:
  1. C:\\temp\\E2_Gun_Vault_4x6_Postcard.pdf  (6" x 4" landscape, Page 1 = Front, Page 2 = Back)
  2. C:\\temp\\E2_Gun_Vault_Letter_2Up.pdf    (US Letter 8.5" x 11", 2 cards per side with crop marks)

Uses a pure-Python ISO/IEC 18004 QR Code encoder (Version 3-M, 29x29 modules) so there are
zero external Python dependencies, and renders vector PDFs via Microsoft Edge headless mode.
"""

from __future__ import annotations

import os
import subprocess
import sys
import tempfile
from pathlib import Path

TARGET_URL = "https://range-vault.web.app/e2"
PARTNER_CODE = "E2VAULT"
OUT_DIR = Path(r"C:\temp")
EDGE_PATHS = [
    Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"),
    Path(r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"),
]


# ---------------------------------------------------------------------------
# Minimal ISO/IEC 18004 QR Code Encoder (Byte Mode, Version 3, EC Level M)
# Capacity: 42 bytes | 29x29 modules | 1 block: 44 data cw + 26 EC cw
# ---------------------------------------------------------------------------

def _gf_init() -> tuple[list[int], list[int]]:
    exp = [0] * 512
    log = [0] * 256
    x = 1
    for i in range(255):
        exp[i] = x
        log[x] = i
        x <<= 1
        if x & 0x100:
            x ^= 0x11D
    for i in range(255, 512):
        exp[i] = exp[i - 255]
    return exp, log


_GF_EXP, _GF_LOG = _gf_init()


def _gf_mul(a: int, b: int) -> int:
    if a == 0 or b == 0:
        return 0
    return _GF_EXP[_GF_LOG[a] + _GF_LOG[b]]


def _rs_generator(degree: int) -> list[int]:
    poly = [1]
    for i in range(degree):
        next_poly = [0] * (len(poly) + 1)
        root = _GF_EXP[i]
        for j, coef in enumerate(poly):
            next_poly[j] ^= coef
            next_poly[j + 1] ^= _gf_mul(coef, root)
        poly = next_poly
    return poly


def _rs_encode(data: list[int], ec_len: int) -> list[int]:
    gen = _rs_generator(ec_len)
    buf = data + [0] * ec_len
    for i in range(len(data)):
        factor = buf[i]
        if factor != 0:
            for j, g in enumerate(gen):
                buf[i + j] ^= _gf_mul(g, factor)
    return buf[len(data):]


def _encode_data_v3_m(payload: bytes) -> list[int]:
    if len(payload) > 42:
        raise ValueError(f"Payload too long for QR v3-M ({len(payload)} > 42 bytes)")
    bits: list[int] = []

    def push_bits(val: int, count: int) -> None:
        for shift in range(count - 1, -1, -1):
            bits.append((val >> shift) & 1)

    push_bits(0b0100, 4)          # Byte mode
    push_bits(len(payload), 8)    # Char count (8 bits for v1-9)
    for b in payload:
        push_bits(b, 8)
    data_bits_cap = 44 * 8
    push_bits(0, min(4, data_bits_cap - len(bits)))
    while len(bits) % 8 != 0:
        bits.append(0)
    codewords = [
        int("".join(str(b) for b in bits[i:i + 8]), 2)
        for i in range(0, len(bits), 8)
    ]
    pad_bytes = [0xEC, 0x11]
    idx = 0
    while len(codewords) < 44:
        codewords.append(pad_bytes[idx % 2])
        idx += 1
    ec = _rs_encode(codewords, 26)
    return codewords + ec


def _format_bits(ec_bits: int, mask_id: int) -> int:
    # ec_bits for M = 0b00
    data = (ec_bits << 3) | mask_id
    rem = data << 10
    gen = 0b10100110111
    for i in range(14, 9, -1):
        if (rem >> i) & 1:
            rem ^= gen << (i - 10)
    return ((data << 10) | rem) ^ 0b101010000010010


def _mask_cond(mask_id: int, r: int, c: int) -> bool:
    if mask_id == 0:
        return (r + c) % 2 == 0
    if mask_id == 1:
        return r % 2 == 0
    if mask_id == 2:
        return c % 3 == 0
    if mask_id == 3:
        return (r + c) % 3 == 0
    if mask_id == 4:
        return ((r // 2) + (c // 3)) % 2 == 0
    if mask_id == 5:
        return ((r * c) % 2 + (r * c) % 3) == 0
    if mask_id == 6:
        return (((r * c) % 2 + (r * c) % 3) % 2) == 0
    return (((r + c) % 2 + (r * c) % 3) % 2) == 0


def _build_qr_matrix(url: str) -> list[list[bool]]:
    size = 29  # Version 3
    codewords = _encode_data_v3_m(url.encode("utf-8"))
    stream: list[int] = []
    for cw in codewords:
        for shift in range(7, -1, -1):
            stream.append((cw >> shift) & 1)
    # Version 3 requires 7 remainder bits
    stream.extend([0] * 7)

    base: list[list[int | None]] = [[None] * size for _ in range(size)]
    reserved: list[list[bool]] = [[False] * size for _ in range(size)]

    def set_fn(r: int, c: int, val: int) -> None:
        base[r][c] = val
        reserved[r][c] = True

    def place_finder(r0: int, c0: int) -> None:
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = r0 + dr, c0 + dc
                if not (0 <= r < size and 0 <= c < size):
                    continue
                if 0 <= dr <= 6 and 0 <= dc <= 6:
                    border = dr in (0, 6) or dc in (0, 6)
                    center = 2 <= dr <= 4 and 2 <= dc <= 4
                    set_fn(r, c, 1 if (border or center) else 0)
                else:
                    set_fn(r, c, 0)

    def place_alignment(cr: int, cc: int) -> None:
        for dr in range(-2, 3):
            for dc in range(-2, 3):
                val = 1 if (abs(dr) == 2 or abs(dc) == 2 or (dr == 0 and dc == 0)) else 0
                set_fn(cr + dr, cc + dc, val)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)
    place_alignment(22, 22)  # Version 3 alignment center

    for i in range(8, size - 8):
        set_fn(6, i, 1 if i % 2 == 0 else 0)
        set_fn(i, 6, 1 if i % 2 == 0 else 0)

    # Dark module
    set_fn(size - 8, 8, 1)

    # Reserve format info cells
    for i in range(9):
        if not reserved[8][i]:
            set_fn(8, i, 0)
        if not reserved[i][8]:
            set_fn(i, 8, 0)
    for i in range(8):
        if not reserved[8][size - 1 - i]:
            set_fn(8, size - 1 - i, 0)
        if not reserved[size - 1 - i][8]:
            set_fn(size - 1 - i, 8, 0)

    # Place data bits in zig-zag columns
    bit_idx = 0
    col = size - 1
    upward = True
    while col > 0:
        if col == 6:
            col -= 1
        rows = range(size - 1, -1, -1) if upward else range(size)
        for r in rows:
            for dc in (0, -1):
                c = col + dc
                if not reserved[r][c]:
                    base[r][c] = stream[bit_idx] if bit_idx < len(stream) else 0
                    bit_idx += 1
        col -= 2
        upward = not upward

    def apply_mask(mask_id: int) -> list[list[bool]]:
        mat = [[bool(base[r][c]) for c in range(size)] for r in range(size)]
        for r in range(size):
            for c in range(size):
                if not reserved[r][c] and _mask_cond(mask_id, r, c):
                    mat[r][c] = not mat[r][c]
        fmt = _format_bits(0b00, mask_id)  # EC Level M = 00
        # Format bits around top-left finder
        coords_a = [
            (8, 0), (8, 1), (8, 2), (8, 3), (8, 4), (8, 5), (8, 7), (8, 8),
            (7, 8), (5, 8), (4, 8), (3, 8), (2, 8), (1, 8), (0, 8),
        ]
        # Format bits split between bottom-left and top-right
        coords_b = [
            (size - 1, 8), (size - 2, 8), (size - 3, 8), (size - 4, 8),
            (size - 5, 8), (size - 6, 8), (size - 7, 8),
            (8, size - 8), (8, size - 7), (8, size - 6), (8, size - 5),
            (8, size - 4), (8, size - 3), (8, size - 2), (8, size - 1),
        ]
        for i in range(15):
            bit = bool((fmt >> (14 - i)) & 1)
            ra, ca = coords_a[i]
            rb, cb = coords_b[i]
            mat[ra][ca] = bit
            mat[rb][cb] = bit
        return mat

    def penalty(mat: list[list[bool]]) -> int:
        score = 0
        # Rule 1: runs of 5+
        for r in range(size):
            run = 1
            for c in range(1, size):
                if mat[r][c] == mat[r][c - 1]:
                    run += 1
                    if run == 5:
                        score += 3
                    elif run > 5:
                        score += 1
                else:
                    run = 1
        for c in range(size):
            run = 1
            for r in range(1, size):
                if mat[r][c] == mat[r - 1][c]:
                    run += 1
                    if run == 5:
                        score += 3
                    elif run > 5:
                        score += 1
                else:
                    run = 1
        # Rule 2: 2x2 blocks
        for r in range(size - 1):
            for c in range(size - 1):
                v = mat[r][c]
                if v == mat[r][c + 1] == mat[r + 1][c] == mat[r + 1][c + 1]:
                    score += 3
        # Rule 4: dark ratio
        dark = sum(1 for r in range(size) for c in range(size) if mat[r][c])
        pct = (dark * 100.0) / (size * size)
        score += int(abs(pct - 50.0) // 5) * 10
        return score

    best_mat = min((apply_mask(m) for m in range(8)), key=penalty)
    return best_mat


def qr_svg_markup(url: str) -> str:
    mat = _build_qr_matrix(url)
    size = len(mat)
    quiet = 3
    total = size + quiet * 2
    rects = [
        f'<rect x="{c + quiet}" y="{r + quiet}" width="1" height="1" fill="#14171A"/>'
        for r in range(size)
        for c in range(size)
        if mat[r][c]
    ]
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {total} {total}" '
        f'shape-rendering="crispEdges" class="qr-svg">'
        f'<rect width="{total}" height="{total}" fill="#FFFFFF"/>'
        + "".join(rects)
        + "</svg>"
    )


CARD_CSS = """
* { box-sizing: border-box; -webkit-print-color-adjust: exact !important; print-color-adjust: exact !important; }
html, body { margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; }
.card {
  width: 6in;
  height: 4in;
  overflow: hidden;
  position: relative;
}
.front {
  background: radial-gradient(circle at 82% 28%, rgba(255,112,67,0.18) 0%, rgba(255,112,67,0) 48%),
              linear-gradient(135deg, #14171A 0%, #1B1F24 58%, #22272E 100%);
  color: #F2F4F7;
  padding: 0.34in 0.38in;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.watermark {
  position: absolute;
  right: -0.7in;
  top: 50%;
  transform: translateY(-50%);
  width: 2.9in;
  height: 2.9in;
  opacity: 0.10;
}
.front-top {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16pt;
  font-weight: 800;
  letter-spacing: -0.02em;
}
.shop-badge {
  border: 1px solid #3A3F47;
  background: rgba(36,39,43,0.92);
  color: #DDE3EA;
  padding: 5px 11px;
  border-radius: 999px;
  font-size: 8pt;
  font-weight: 700;
  letter-spacing: 0.05em;
}
.front-hero {
  position: relative;
  z-index: 2;
  max-width: 4.5in;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.free-pill {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 6px 15px;
  border-radius: 999px;
  background: rgba(76,175,80,0.22);
  border: 1.5px solid rgba(76,175,80,0.65);
  color: #81C784;
  font-size: 12pt;
  font-weight: 800;
  letter-spacing: 0.04em;
}
.dot { width: 8px; height: 8px; border-radius: 50%; background: #4CAF50; }
.front-hero h1 {
  margin: 0;
  font-size: 27pt;
  line-height: 1.1;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: #FFFFFF;
}
.front-sub {
  margin: 0;
  font-size: 10.5pt;
  color: #B3BAC5;
}
.front-bottom {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-top: 1px solid rgba(58,63,71,0.85);
  padding-top: 10px;
}
.front-meta { font-size: 8.5pt; color: #9AA3B0; font-weight: 500; }
.flip-cta {
  background: #FF7043;
  color: #140A07;
  font-size: 9pt;
  font-weight: 800;
  padding: 6px 12px;
  border-radius: 7px;
}
.back {
  background: #FFFFFF;
  color: #14171A;
  padding: 0.30in 0.34in;
  display: flex;
  align-items: center;
  gap: 0.22in;
}
.back-left {
  flex: 1 1 63%;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 10px;
}
.back-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #2E7D32;
  font-size: 8.5pt;
  font-weight: 800;
  letter-spacing: 0.04em;
}
.dot-dark { width: 6px; height: 6px; border-radius: 50%; background: #2E7D32; }
.feat-list {
  list-style: none;
  margin: 4px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 5.5px;
  font-size: 8.7pt;
  line-height: 1.3;
  color: #2D333B;
}
.feat-list li { display: flex; gap: 6px; align-items: flex-start; }
.chk { color: #2E7D32; font-weight: 800; }
.bonus-box {
  background: #FFF4EF;
  border: 1px solid #FFCCBC;
  border-left: 4px solid #FF7043;
  border-radius: 8px;
  padding: 9px 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.bonus-title { color: #BF360C; font-size: 9.2pt; font-weight: 800; }
.bonus-copy { margin: 0; font-size: 8.2pt; line-height: 1.32; color: #2D333B; }
.bonus-note { margin: 0; font-size: 7.7pt; line-height: 1.28; color: #4E5764; font-style: italic; }
.back-right {
  flex: 0 0 1.72in;
  border-left: 1px solid #E2E6EC;
  padding-left: 0.18in;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 6px;
}
.qr-frame {
  border: 2px solid #14171A;
  border-radius: 8px;
  padding: 5px;
  background: #FFFFFF;
}
.qr-svg { width: 1.32in; height: 1.32in; display: block; }
.scan-title { font-size: 8pt; font-weight: 800; letter-spacing: 0.04em; color: #14171A; }
.scan-sub { font-size: 7.8pt; color: #4E5764; }
.code-section {
  width: 100%;
  border-top: 1px solid #E2E6EC;
  padding-top: 6px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}
.code-label { font-size: 7.2pt; font-weight: 700; letter-spacing: 0.08em; color: #4E5764; }
.code-pill {
  background: #14171A;
  color: #FF7043;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 13pt;
  font-weight: 800;
  letter-spacing: 0.12em;
  padding: 4px 12px;
  border-radius: 6px;
}
.url-foot { font-size: 7.6pt; color: #4E5764; font-weight: 600; }
"""


def card_front_html() -> str:
    return """
<div class="card front">
  <svg class="watermark" viewBox="0 0 200 200" fill="none">
    <circle cx="100" cy="100" r="88" stroke="#FF7043" stroke-width="2"/>
    <circle cx="100" cy="100" r="62" stroke="#F2F4F7" stroke-width="1.5"/>
    <circle cx="100" cy="100" r="36" stroke="#FF7043" stroke-width="2"/>
    <circle cx="100" cy="100" r="10" fill="#FF7043"/>
    <line x1="100" y1="0" x2="100" y2="200" stroke="#F2F4F7" stroke-width="1.2"/>
    <line x1="0" y1="100" x2="200" y2="100" stroke="#F2F4F7" stroke-width="1.2"/>
  </svg>
  <div class="front-top">
    <div class="brand">
      <svg width="24" height="24" viewBox="0 0 32 32" fill="none">
        <circle cx="16" cy="16" r="13" stroke="#FF7043" stroke-width="2.5"/>
        <circle cx="16" cy="16" r="7" stroke="#FF7043" stroke-width="2"/>
        <circle cx="16" cy="16" r="2.5" fill="#FF7043"/>
        <line x1="16" y1="1" x2="16" y2="6" stroke="#FF7043" stroke-width="2.2" stroke-linecap="round"/>
        <line x1="16" y1="26" x2="16" y2="31" stroke="#FF7043" stroke-width="2.2" stroke-linecap="round"/>
        <line x1="1" y1="16" x2="6" y2="16" stroke="#FF7043" stroke-width="2.2" stroke-linecap="round"/>
        <line x1="26" y1="16" x2="31" y2="16" stroke="#FF7043" stroke-width="2.2" stroke-linecap="round"/>
      </svg>
      RangeVault
    </div>
    <span class="shop-badge">COMPLIMENTS OF E2 GUN VAULT</span>
  </div>
  <div class="front-hero">
    <span class="free-pill"><span class="dot"></span>100% FREE FOREVER</span>
    <h1>Track Your New Firearm</h1>
    <p class="front-sub">Round counts &bull; Cleaning reminders &bull; Dry-fire timer &bull; 100% private</p>
  </div>
  <div class="front-bottom">
    <span class="front-meta">iPhone &amp; Android &bull; No account tracking</span>
    <span class="flip-cta">Flip over for QR code &amp; 90-day Pro bonus &rarr;</span>
  </div>
</div>
"""


def card_back_html(qr_svg: str) -> str:
    return f"""
<div class="card back">
  <div class="back-left">
    <div>
      <div class="back-eyebrow"><span class="dot-dark"></span>INCLUDED &mdash; FREE FOREVER</div>
      <ul class="feat-list">
        <li><span class="chk">&#10003;</span><span><strong>Round Counts &amp; Cleaning Alerts</strong> &mdash; know when it&rsquo;s due for a clean or spring check</span></li>
        <li><span class="chk">&#10003;</span><span><strong>Range Log &amp; Ammo Notes</strong> &mdash; log sessions, loads &amp; takeaways offline</span></li>
        <li><span class="chk">&#10003;</span><span><strong>Dry-Fire Par Timer</strong> &mdash; built-in practice timer with click detection</span></li>
        <li><span class="chk">&#10003;</span><span><strong>100% Private</strong> &mdash; your firearm list is never shared with any shop</span></li>
      </ul>
    </div>
    <div class="bonus-box">
      <div class="bonus-title">Bonus from E2 Gun Vault: 90 Days of Pro Free</div>
      <p class="bonus-copy">
        Try AI target measuring, accuracy trends &amp; auto range timing.
        <strong>No credit card. No auto-charge.</strong>
        Your logbook stays free forever after.
      </p>
      <p class="bonus-note">
        Optional: Opt in to set E2 Gun Vault as your preferred gunsmith for deep cleans, optic installs &amp; parts.
      </p>
    </div>
  </div>
  <div class="back-right">
    <div class="qr-frame">{qr_svg}</div>
    <div>
      <div class="scan-title">SCAN TO DOWNLOAD</div>
      <div class="scan-sub">iPhone &amp; Android</div>
    </div>
    <div class="code-section">
      <div class="code-label">PARTNER CODE</div>
      <div class="code-pill">{PARTNER_CODE}</div>
      <div class="url-foot">range-vault.web.app/e2</div>
    </div>
  </div>
</div>
"""


def render_pdf(edge_exe: Path, html: str, out_pdf: Path) -> None:
    with tempfile.NamedTemporaryFile(mode="w", suffix=".html", encoding="utf-8", delete=False) as tf:
        tf.write(html)
        html_path = Path(tf.name)
    try:
        file_url = html_path.resolve().as_uri()
        cmd = [
            str(edge_exe),
            "--headless",
            "--disable-gpu",
            "--no-pdf-header-footer",
            f"--print-to-pdf={out_pdf}",
            file_url,
        ]
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=60)
        if res.returncode != 0 or not out_pdf.exists():
            raise RuntimeError(f"Edge PDF render failed ({res.returncode}): {res.stderr}")
    finally:
        html_path.unlink(missing_ok=True)


def main() -> int:
    edge_exe = next((p for p in EDGE_PATHS if p.exists()), None)
    if edge_exe is None:
        print("Microsoft Edge not found for PDF rendering.", file=sys.stderr)
        return 1

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    qr_svg = qr_svg_markup(TARGET_URL)
    front = card_front_html()
    back = card_back_html(qr_svg)

    # 1. Pre-cut 4x6 Postcard PDF (6" x 4" landscape, Page 1 = Front, Page 2 = Back)
    postcard_html = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><style>
@page {{ size: 6in 4in; margin: 0; }}
{CARD_CSS}
.page {{ page-break-after: always; width: 6in; height: 4in; }}
.page:last-child {{ page-break-after: auto; }}
</style></head><body>
<div class="page">{front}</div>
<div class="page">{back}</div>
</body></html>"""
    postcard_pdf = OUT_DIR / "E2_Gun_Vault_4x6_Postcard.pdf"
    render_pdf(edge_exe, postcard_html, postcard_pdf)

    # 2. US Letter 8.5" x 11" (2-up stacked with hairline trim marks)
    letter_html = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><style>
@page {{ size: 8.5in 11in; margin: 0; }}
{CARD_CSS}
.sheet {{
  width: 8.5in;
  height: 11in;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.5in;
  page-break-after: always;
  background: #FFFFFF;
}}
.sheet:last-child {{ page-break-after: auto; }}
.trim-wrap {{
  outline: 0.5pt dashed #9AA3B0;
  outline-offset: 2pt;
}}
</style></head><body>
<div class="sheet">
  <div class="trim-wrap">{front}</div>
  <div class="trim-wrap">{front}</div>
</div>
<div class="sheet">
  <div class="trim-wrap">{back}</div>
  <div class="trim-wrap">{back}</div>
</div>
</body></html>"""
    letter_pdf = OUT_DIR / "E2_Gun_Vault_Letter_2Up.pdf"
    render_pdf(edge_exe, letter_html, letter_pdf)

    print(f"Generated: {postcard_pdf} ({postcard_pdf.stat().st_size} bytes)")
    print(f"Generated: {letter_pdf} ({letter_pdf.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
