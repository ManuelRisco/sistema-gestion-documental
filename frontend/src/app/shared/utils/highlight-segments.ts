export interface HighlightSegment {
  text: string;
  highlight: boolean;
}

/**
 * Divide texto plano en segmentos para resaltar coincidencias sin generar HTML
 * ni usar [innerHTML], manteniendo inmunidad frente a XSS.
 */
export function splitHighlightSegments(
  text: string | null | undefined,
  query: string | null | undefined,
): HighlightSegment[] {
  if (!text) {
    return [];
  }

  const terms = extractUniqueTerms(query);
  if (terms.length === 0) {
    return [{ text, highlight: false }];
  }

  const escaped = terms.map((term) => term.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
  const regex = new RegExp(`(${escaped.join('|')})`, 'gi');

  const segments: HighlightSegment[] = [];
  let cursor = 0;

  let match: RegExpExecArray | null;
  while ((match = regex.exec(text)) !== null) {
    if (match[0].length === 0) {
      break;
    }
    if (match.index > cursor) {
      segments.push({ text: text.slice(cursor, match.index), highlight: false });
    }
    segments.push({ text: match[0], highlight: true });
    cursor = match.index + match[0].length;
  }

  if (cursor < text.length) {
    segments.push({ text: text.slice(cursor), highlight: false });
  }

  return segments.length > 0 ? segments : [{ text, highlight: false }];
}

function extractUniqueTerms(query: string | null | undefined): string[] {
  if (!query) {
    return [];
  }

  const normalized = query
    .trim()
    .split(/\s+/)
    .map((term) => term.trim())
    .filter((term) => term.length > 0);

  const uniqueLower = new Map<string, string>();
  for (const term of normalized) {
    const key = term.toLowerCase();
    if (!uniqueLower.has(key)) {
      uniqueLower.set(key, term);
    }
  }

  return Array.from(uniqueLower.values()).sort((a, b) => b.length - a.length);
}
