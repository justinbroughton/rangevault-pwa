/**
 * Defense-in-depth PII redaction run on the server before forwarding OCR text to Gemini.
 * Preserves dates ("Confirmed Nov 23, 2026", "Paid · Nov 23, 2026"), product descriptions,
 * quantities, and prices while stripping contact/address/payment blocks and identifiers.
 */
const SECTION_DROP_RE =
  /^(?:contact|bill\s+to|ship\s+to|shipping\s+address|billing\s+address|customer\s+information|terms\s+and\s+policies)\b/i;
const SECTION_KEEP_RE =
  /^(?:order\s+summary|order\s+items|order\s+date|qty\s+code|items\s+in\s+this\s+shipment|subtotal|shipping|taxes?|total|paid)\b/i;
const PAYMENT_LINE_RE =
  /^(?:payment|mastercard|visa|amex|american\s+express|discover|paypal|apple\s+pay|google\s+pay)\b/i;
const EMAIL_RE = /\b[\w.+-]+@[\w-]+\.[\w.-]+\b/g;
const PHONE_RE = /(?:\+?1[-.\s]?)?\(?\d{3}\)?[-.\s]\d{3}[-.\s]\d{4}\b/g;
const LONG_DIGIT_RE = /\b\d{10,22}\b/g;
const CARD_LAST4_RE = /(?:·|ending\s+in)\s*\d{4}\b/gi;
const DATE_RE =
  /\b(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\s+\d{1,2},?\s+\d{4}\b/i;

export function redactPiiText(raw: string, maxChars = 8000): string {
  const normalized = raw.replace(/\r\n/g, "\n").replace(/\r/g, "\n");
  const out: string[] = [];
  let inDropSection = false;

  for (const rawLine of normalized.split("\n")) {
    const line = rawLine.trim();
    if (!line) continue;

    if (SECTION_DROP_RE.test(line)) {
      inDropSection = true;
      continue;
    }
    if (inDropSection) {
      if (SECTION_KEEP_RE.test(line)) {
        inDropSection = false;
      } else {
        // Still keep a standalone purchase date if it appeared inside a payment/contact block
        const dateMatch = line.match(DATE_RE);
        if (dateMatch && /paid|confirmed|order\s+date/i.test(line)) {
          out.push(dateMatch[0]);
        }
        continue;
      }
    }
    if (PAYMENT_LINE_RE.test(line)) {
      const dateMatch = line.match(DATE_RE);
      if (dateMatch) out.push(`Paid ${dateMatch[0]}`);
      continue;
    }

    const cleaned = line
      .replace(EMAIL_RE, "[email]")
      .replace(PHONE_RE, "[phone]")
      .replace(CARD_LAST4_RE, "[card]")
      .replace(LONG_DIGIT_RE, "[id]")
      .trim();

    if (cleaned) out.push(cleaned);
  }

  return out.join("\n").slice(0, maxChars);
}
