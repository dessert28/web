import { describe, expect, it } from 'vitest';
import { encodeQrMatrix, qrToSvgPath } from './qr';

function expectFinderPatternAt(matrix: boolean[][], top: number, left: number): void {
  for (let dr = 0; dr < 7; dr++) {
    for (let dc = 0; dc < 7; dc++) {
      const dist = Math.max(Math.abs(dr - 3), Math.abs(dc - 3));
      const expected = dist !== 2;
      expect(matrix[top + dr]![left + dc]).toBe(expected);
    }
  }
}

describe('QR encoder (ISO/IEC 18004 Byte-mode ECC-L v1–v10)', () => {
  it('encodes short URLs (<= 17 bytes) into 21×21 (Version 1)', () => {
    const matrix = encodeQrMatrix('https://a.co/1');
    expect(matrix).toHaveLength(21);
    expect(matrix.every((row) => row.length === 21)).toBe(true);
  });

  it('encodes medium share URLs (~85 bytes) into 37×37 or 41×41', () => {
    // 85 bytes: fits in v5 (max 106 bytes -> 37×37)
    const medium = 'https://example.com/doctor/brief?token=0123456789abcdef0123456789abcdef0123456789abcd';
    expect(new TextEncoder().encode(medium).length).toBe(85);
    const matrix = encodeQrMatrix(medium);
    expect([37, 41]).toContain(matrix.length);
  });

  it('encodes long URLs (~220 bytes) into Version 9 (53×53)', () => {
    const longUrl = `https://example.com/doctor/brief?token=${'a'.repeat(181)}`;
    expect(new TextEncoder().encode(longUrl).length).toBe(220);
    const matrix = encodeQrMatrix(longUrl);
    expect(matrix).toHaveLength(53);
  });

  it('encodes maximum 271 UTF-8 bytes into Version 10 (57×57) and throws at 272 bytes', () => {
    const maxPayload = 'x'.repeat(271);
    const matrix = encodeQrMatrix(maxPayload);
    expect(matrix).toHaveLength(57);

    expect(() => encodeQrMatrix('x'.repeat(272))).toThrow();
    // Multi-byte UTF-8 check: 91 Chinese chars = 273 bytes > 271
    expect(() => encodeQrMatrix('医'.repeat(91))).toThrow();
  });

  it('places three 7×7 corner finder patterns, timing patterns, and dark module', () => {
    for (const sample of ['hi', 'https://example.com/doctor/brief?token=' + '9'.repeat(60)]) {
      const matrix = encodeQrMatrix(sample);
      const size = matrix.length;

      // 3 corner 7×7 finder patterns
      expectFinderPatternAt(matrix, 0, 0);
      expectFinderPatternAt(matrix, 0, size - 7);
      expectFinderPatternAt(matrix, size - 7, 0);

      // Timing patterns at row 6 and col 6 between 8 .. size-9
      for (let i = 8; i <= size - 9; i++) {
        const expected = i % 2 === 0;
        expect(matrix[6]![i]).toBe(expected);
        expect(matrix[i]![6]).toBe(expected);
      }

      // Fixed dark module at (size - 8, 8) = (4v + 9, 8)
      expect(matrix[size - 8]![8]).toBe(true);
    }
  });

  it('generates valid SVG path starting with M and matching quiet-zone size', () => {
    const matrix = encodeQrMatrix('https://zhidao.example/doctor/brief?token=abc123');
    const { size, path } = qrToSvgPath(matrix, 4);
    expect(size).toBe(matrix.length + 8);
    expect(path.startsWith('M')).toBe(true);
    expect(path).toMatch(/^M\d+ \d+h\d+v1h-\d+z/);
  });
});
