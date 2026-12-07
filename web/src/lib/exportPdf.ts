import { localDateKey } from './money';
import { ACCOUNT_LABELS, CATEGORY_LABELS, type ApiTransaction } from '../types';

const encoder = new TextEncoder();

function escapePdfText(raw: string): string {
  // Type1 Helvetica uses WinAnsi; replace non-ASCII cleanly so glyphs never corrupt.
  const ascii = raw.replace(/[^\x20-\x7E]/g, ' ');
  return ascii.replace(/\\/g, '\\\\').replace(/\(/g, '\\(').replace(/\)/g, '\\)');
}

function formatBdtAscii(minor: number, signed = false): string {
  const abs = (Math.abs(minor) / 100).toFixed(2);
  if (!signed) return `BDT ${abs}`;
  return `${minor >= 0 ? '+' : '-'}BDT ${abs}`;
}

function pdfLine(x: number, y: number, font: 'F1' | 'F2', size: number, text: string): string {
  return `BT /${font} ${size} Tf ${x} ${y} Td (${escapePdfText(text)}) Tj ET`;
}

function truncate(s: string, max: number): string {
  return s.length <= max ? s : `${s.slice(0, max - 1)}.`;
}

export function buildTransactionsPdf(
  transactions: ApiTransaction[],
  title = 'HisabKora Monthly Report',
  periodLabel = 'All Transactions',
): Uint8Array {
  const incomeMinor = transactions
    .filter((t) => t.kind === 'INCOME')
    .reduce((sum, t) => sum + Math.abs(t.amountMinor), 0);
  const expenseMinor = transactions
    .filter((t) => t.kind === 'EXPENSE')
    .reduce((sum, t) => sum + Math.abs(t.amountMinor), 0);
  const netMinor = incomeMinor - expenseMinor;

  const pageStreams: string[] = [];
  const rowsPerPageFirst = 28;
  const rowsPerPageNext = 34;

  const chunks: ApiTransaction[][] = [];
  if (transactions.length === 0) {
    chunks.push([]);
  } else {
    chunks.push(transactions.slice(0, rowsPerPageFirst));
    for (let i = rowsPerPageFirst; i < transactions.length; i += rowsPerPageNext) {
      chunks.push(transactions.slice(i, i + rowsPerPageNext));
    }
  }

  chunks.forEach((chunk, pageIndex) => {
    const ops: string[] = [];
    let y = 800;
    if (pageIndex === 0) {
      ops.push(pdfLine(40, y, 'F2', 16, title));
      y -= 20;
      ops.push(pdfLine(40, y, 'F1', 10, `Period: ${periodLabel} | Rows: ${transactions.length}`));
      y -= 18;
      ops.push(
        pdfLine(
          40,
          y,
          'F2',
          10,
          `Income: ${formatBdtAscii(incomeMinor)}   Expense: ${formatBdtAscii(expenseMinor)}   Net: ${formatBdtAscii(netMinor, true)}`,
        ),
      );
      y -= 24;
    } else {
      ops.push(pdfLine(40, y, 'F2', 12, `${title} (Page ${pageIndex + 1})`));
      y -= 22;
    }

    ops.push(
      pdfLine(
        40,
        y,
        'F2',
        9,
        'Date        Merchant                 Category         Account     Type     Source  Amount',
      ),
    );
    y -= 12;
    ops.push(`0.8 w 40 ${y + 4} m 555 ${y + 4} l S`);
    y -= 10;

    if (chunk.length === 0) {
      ops.push(pdfLine(40, y, 'F1', 10, 'No transactions in selected period.'));
    } else {
      for (const tx of chunk) {
        const date = localDateKey(tx.occurredAt).padEnd(11, ' ');
        const merchant = truncate(tx.merchant, 23).padEnd(24, ' ');
        const category = truncate(CATEGORY_LABELS[tx.category] ?? tx.category, 15).padEnd(16, ' ');
        const account = truncate(ACCOUNT_LABELS[tx.accountTag] ?? tx.accountTag, 11).padEnd(12, ' ');
        const kind = tx.kind.padEnd(8, ' ');
        const src = tx.source.padEnd(7, ' ');
        const signedMinor = tx.kind === 'INCOME' ? Math.abs(tx.amountMinor) : -Math.abs(tx.amountMinor);
        const amt = formatBdtAscii(signedMinor, true);
        ops.push(
          pdfLine(40, y, 'F1', 8.5, `${date} ${merchant} ${category} ${account} ${kind} ${src} ${amt}`),
        );
        y -= 18;
      }
    }

    pageStreams.push(ops.join('\n'));
  });

  // Objects: 1=Catalog, 2=Pages, 3=Font F1 (Helvetica), 4=Font F2 (Helvetica-Bold),
  // then per page: Page obj + Content stream obj.
  const objects: string[] = [];
  const pageObjectIds: number[] = [];

  for (let i = 0; i < pageStreams.length; i++) {
    const pageId = 5 + i * 2;
    pageObjectIds.push(pageId);
  }

  objects.push('1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n');
  objects.push(
    `2 0 obj\n<< /Type /Pages /Kids [${pageObjectIds.map((id) => `${id} 0 R`).join(' ')}] /Count ${pageObjectIds.length} >>\nendobj\n`,
  );
  objects.push('3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n');
  objects.push('4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n');

  pageStreams.forEach((stream, idx) => {
    const pageId = 5 + idx * 2;
    const contentId = pageId + 1;
    const streamLen = encoder.encode(stream).length;
    objects.push(
      `${pageId} 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${contentId} 0 R >>\nendobj\n`,
    );
    objects.push(
      `${contentId} 0 obj\n<< /Length ${streamLen} >>\nstream\n${stream}\nendstream\nendobj\n`,
    );
  });

  const chunksOut: Uint8Array[] = [encoder.encode('%PDF-1.4\n')];
  const offsets: number[] = [0];
  let cursor = chunksOut[0]!.length;

  for (const obj of objects) {
    offsets.push(cursor);
    const bytes = encoder.encode(obj);
    chunksOut.push(bytes);
    cursor += bytes.length;
  }

  const xrefOffset = cursor;
  const xrefLines = [`xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`];
  for (let i = 1; i <= objects.length; i++) {
    xrefLines.push(`${String(offsets[i]!).padStart(10, '0')} 00000 n \n`);
  }
  xrefLines.push(
    `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`,
  );
  chunksOut.push(encoder.encode(xrefLines.join('')));

  const totalLen = chunksOut.reduce((sum, c) => sum + c.length, 0);
  const out = new Uint8Array(totalLen);
  let pos = 0;
  for (const c of chunksOut) {
    out.set(c, pos);
    pos += c.length;
  }
  return out;
}
