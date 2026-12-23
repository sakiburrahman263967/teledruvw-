import type { ContactItem } from '../types';

export const VCARD_BACKUP_FILENAME = 'teledruvw_contacts_backup.vcf';
export const VCARD_MIME = 'text/vcard';

export interface ParsedVCardContact {
  name: string;
  phone: string;
  email: string;
  address: string;
  note: string;
  isFavorite?: boolean;
}

export function normalizePhone(raw: string): string {
  const trimmed = raw.trim();
  const hasPlus = trimmed.startsWith('+');
  const digits = trimmed.replace(/\D/g, '');
  if (!digits) return '';
  if (hasPlus) return digits;
  if (digits.startsWith('00') && digits.length > 6) return digits.slice(2);
  return digits;
}

export function phoneDigitsForLink(raw: string): string {
  return raw.replace(/\D/g, '');
}

export function isSamePhone(normalizedA: string, normalizedB: string): boolean {
  if (!normalizedA || !normalizedB) return false;
  if (normalizedA === normalizedB) return true;
  if (Math.min(normalizedA.length, normalizedB.length) >= 10) {
    return normalizedA.slice(-10) === normalizedB.slice(-10);
  }
  return false;
}

export function isValidPhone(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed) return false;
  if (!/^[+]?[0-9\s\-().]+$/.test(trimmed)) return false;
  const digits = trimmed.replace(/\D/g, '');
  return digits.length >= 6 && digits.length <= 18;
}

export function buildWhatsAppUrl(phone: string): string {
  return `https://wa.me/${phoneDigitsForLink(phone)}`;
}

export function buildTelegramUrl(phone: string): string {
  return `https://t.me/+${phoneDigitsForLink(phone)}`;
}

function escapeVCard(value: string): string {
  return value
    .replace(/\\/g, '\\\\')
    .replace(/\r\n/g, '\\n')
    .replace(/\n/g, '\\n')
    .replace(/\r/g, '\\n')
    .replace(/;/g, '\\;')
    .replace(/,/g, '\\,');
}

function unescapeVCard(value: string): string {
  let out = '';
  for (let i = 0; i < value.length; i += 1) {
    const ch = value[i];
    if (ch === '\\' && i + 1 < value.length) {
      const next = value[i + 1];
      if (next === 'n' || next === 'N') out += '\n';
      else out += next;
      i += 1;
    } else {
      out += ch;
    }
  }
  return out;
}

function unfoldLines(content: string): string[] {
  const raw = content.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n');
  const out: string[] = [];
  for (const line of raw) {
    if ((line.startsWith(' ') || line.startsWith('\t')) && out.length > 0) {
      out[out.length - 1] += line.slice(1);
    } else {
      out.push(line);
    }
  }
  return out;
}

export function serializeVCard(contacts: ContactItem[]): string {
  const chunks: string[] = [];
  for (const c of contacts) {
    chunks.push('BEGIN:VCARD');
    chunks.push('VERSION:3.0');
    chunks.push(`FN:${escapeVCard(c.name.trim())}`);
    chunks.push(`N:;${escapeVCard(c.name.trim())};;;`);
    chunks.push(`TEL;TYPE=CELL:${c.phone.trim()}`);
    if (c.email.trim()) chunks.push(`EMAIL;TYPE=INTERNET:${escapeVCard(c.email.trim())}`);
    if (c.address.trim()) chunks.push(`ADR;TYPE=HOME:;;${escapeVCard(c.address.trim())};;;;`);
    if (c.note.trim()) chunks.push(`NOTE:${escapeVCard(c.note.trim())}`);
    chunks.push(c.isFavorite ? 'CATEGORIES:Teledruvw,Favorites' : 'CATEGORIES:Teledruvw');
    chunks.push('END:VCARD');
  }
  return `${chunks.join('\r\n')}\r\n`;
}

export function parseVCard(content: string): ParsedVCardContact[] {
  const lines = unfoldLines(content);
  const results: ParsedVCardContact[] = [];
  let inside = false;
  let fn = '';
  let n = '';
  let phone = '';
  let email = '';
  let address = '';
  let note = '';
  let isFavorite = false;

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (/^BEGIN:VCARD$/i.test(line)) {
      inside = true;
      fn = '';
      n = '';
      phone = '';
      email = '';
      address = '';
      note = '';
      isFavorite = false;
      continue;
    }
    if (/^END:VCARD$/i.test(line)) {
      if (inside) {
        const resolvedName = (fn || n || phone).trim();
        if (resolvedName && phone.trim()) {
          results.push({
            name: resolvedName,
            phone: phone.trim(),
            email: email.trim(),
            address: address.trim(),
            note: note.trim(),
            isFavorite,
          });
        }
      }
      inside = false;
      continue;
    }
    if (!inside) continue;

    const colonIdx = line.indexOf(':');
    if (colonIdx <= 0) continue;
    const keyPart = line.slice(0, colonIdx).toUpperCase();
    const valPart = line.slice(colonIdx + 1);
    const prop = keyPart.split(';')[0].split('.').pop() ?? '';

    if (prop === 'FN' && !fn) {
      fn = unescapeVCard(valPart);
    } else if (prop === 'N' && !n) {
      const parts = valPart.split(';').map((p) => unescapeVCard(p).trim());
      n = [parts[1], parts[0]].filter(Boolean).join(' ');
    } else if (prop === 'TEL' && (!phone || keyPart.includes('PREF'))) {
      const cleaned = unescapeVCard(valPart).trim();
      if (cleaned) phone = cleaned;
    } else if (prop === 'EMAIL' && !email) {
      email = unescapeVCard(valPart);
    } else if (prop === 'ADR' && !address) {
      address = valPart
        .split(';')
        .map((p) => unescapeVCard(p).trim())
        .filter(Boolean)
        .join(', ');
    } else if (prop === 'NOTE' && !note) {
      note = unescapeVCard(valPart);
    } else if (prop === 'CATEGORIES') {
      const cats = valPart
        .split(',')
        .map((c) => unescapeVCard(c).trim().toLowerCase());
      if (cats.includes('favorites') || cats.includes('favorite') || cats.includes('starred')) {
        isFavorite = true;
      }
    }
  }
  return results;
}

export function downloadVcfFile(contacts: ContactItem[], filename = VCARD_BACKUP_FILENAME): void {
  const vcf = serializeVCard(contacts);
  const blob = new Blob([vcf], { type: 'text/vcard;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 5_000);
}
