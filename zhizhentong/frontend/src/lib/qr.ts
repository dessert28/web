/* ------------------------------------------------------------------
 * 零依赖 ISO/IEC 18004 二维码编码器（Byte 模式 · ECC-L · Version 1–10）
 *
 * 用于「就诊摘要」页给医生生成一次性扫码直达链接的紧凑内联 SVG 二维码。
 * 支持最多 271 UTF-8 字节（Version 10 ECC-L 上限），覆盖典型分享 URL
 * （约 80–120 字节）且完全在浏览器本地完成，不外传任何链接或 token。
 * ------------------------------------------------------------------ */

interface VersionSpec {
  version: number;
  size: number;
  dataCodewords: number;
  ecPerBlock: number;
  /** 每个纠错块的字节长度（Group 1 在前，Group 2 在后） */
  blockSizes: number[];
  /** 对齐图形中心坐标表（Version 1 无对齐图形） */
  align: number[];
}

const VERSIONS: VersionSpec[] = [
  { version: 1, size: 21, dataCodewords: 19, ecPerBlock: 7, blockSizes: [19], align: [] },
  { version: 2, size: 25, dataCodewords: 34, ecPerBlock: 10, blockSizes: [34], align: [6, 18] },
  { version: 3, size: 29, dataCodewords: 55, ecPerBlock: 15, blockSizes: [55], align: [6, 22] },
  { version: 4, size: 33, dataCodewords: 80, ecPerBlock: 20, blockSizes: [80], align: [6, 26] },
  { version: 5, size: 37, dataCodewords: 108, ecPerBlock: 26, blockSizes: [108], align: [6, 30] },
  { version: 6, size: 41, dataCodewords: 136, ecPerBlock: 18, blockSizes: [68, 68], align: [6, 34] },
  { version: 7, size: 45, dataCodewords: 156, ecPerBlock: 20, blockSizes: [78, 78], align: [6, 22, 38] },
  { version: 8, size: 49, dataCodewords: 194, ecPerBlock: 24, blockSizes: [97, 97], align: [6, 24, 42] },
  { version: 9, size: 53, dataCodewords: 232, ecPerBlock: 30, blockSizes: [116, 116], align: [6, 26, 46] },
  {
    version: 10,
    size: 57,
    dataCodewords: 274,
    ecPerBlock: 18,
    blockSizes: [68, 68, 69, 69],
    align: [6, 28, 50],
  },
];

function maxByteCapacity(spec: VersionSpec): number {
  const countBits = spec.version <= 9 ? 8 : 16;
  return Math.floor((spec.dataCodewords * 8 - 4 - countBits) / 8);
}

/* -------------------- GF(256) 与 Reed-Solomon 纠错 -------------------- */

const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);

(() => {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) {
    GF_EXP[i] = GF_EXP[i - 255]!;
  }
})();

function gfMul(a: number, b: number): number {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a]! + GF_LOG[b]!]!;
}

function rsGeneratorPoly(degree: number): Uint8Array {
  let poly = new Uint8Array([1]);
  for (let i = 0; i < degree; i++) {
    const next = new Uint8Array(poly.length + 1);
    const root = GF_EXP[i]!;
    for (let j = 0; j < poly.length; j++) {
      next[j]! ^= poly[j]!;
      next[j + 1]! ^= gfMul(poly[j]!, root);
    }
    poly = next;
  }
  return poly;
}

function rsRemainder(data: Uint8Array, ecLen: number): Uint8Array {
  const gen = rsGeneratorPoly(ecLen);
  const rem = new Uint8Array(ecLen);
  for (let i = 0; i < data.length; i++) {
    const factor = data[i]! ^ rem[0]!;
    for (let j = 0; j < ecLen - 1; j++) {
      rem[j] = rem[j + 1]!;
    }
    rem[ecLen - 1] = 0;
    if (factor !== 0) {
      for (let j = 0; j < ecLen; j++) {
        rem[j]! ^= gfMul(gen[j + 1]!, factor);
      }
    }
  }
  return rem;
}

/* -------------------- 比特打包与分块交织 -------------------- */

function pushBits(buf: number[], value: number, len: number): void {
  for (let i = len - 1; i >= 0; i--) {
    buf.push((value >>> i) & 1);
  }
}

function encodeCodewords(bytes: Uint8Array, spec: VersionSpec): Uint8Array {
  const bits: number[] = [];
  const countBits = spec.version <= 9 ? 8 : 16;

  // Byte 模式指示符 0100 + 字符计数字段 + UTF-8 字节流
  pushBits(bits, 0b0100, 4);
  pushBits(bits, bytes.length, countBits);
  for (let i = 0; i < bytes.length; i++) {
    pushBits(bits, bytes[i]!, 8);
  }

  const totalDataBits = spec.dataCodewords * 8;
  const terminatorLen = Math.min(4, totalDataBits - bits.length);
  for (let i = 0; i < terminatorLen; i++) bits.push(0);
  while (bits.length % 8 !== 0) bits.push(0);

  const data = new Uint8Array(spec.dataCodewords);
  let idx = 0;
  for (let i = 0; i < bits.length; i += 8) {
    let byte = 0;
    for (let b = 0; b < 8; b++) {
      byte = (byte << 1) | bits[i + b]!;
    }
    data[idx++] = byte;
  }

  let padToggle = 0;
  while (idx < spec.dataCodewords) {
    data[idx++] = padToggle === 0 ? 0xec : 0x11;
    padToggle ^= 1;
  }

  // 分块计算 RS 校验码并按数据块 → 校验块顺序交织
  const dataBlocks: Uint8Array[] = [];
  const ecBlocks: Uint8Array[] = [];
  let offset = 0;
  let maxDataBlockLen = 0;
  for (const blockLen of spec.blockSizes) {
    const block = data.subarray(offset, offset + blockLen);
    dataBlocks.push(block);
    ecBlocks.push(rsRemainder(block, spec.ecPerBlock));
    if (blockLen > maxDataBlockLen) maxDataBlockLen = blockLen;
    offset += blockLen;
  }

  const totalCodewords = spec.dataCodewords + spec.blockSizes.length * spec.ecPerBlock;
  const out = new Uint8Array(totalCodewords);
  let outIdx = 0;

  for (let i = 0; i < maxDataBlockLen; i++) {
    for (const block of dataBlocks) {
      if (i < block.length) out[outIdx++] = block[i]!;
    }
  }
  for (let i = 0; i < spec.ecPerBlock; i++) {
    for (const ec of ecBlocks) {
      out[outIdx++] = ec[i]!;
    }
  }

  return out;
}

/* -------------------- 矩阵构建、功能图形与掩码评估 -------------------- */

function bchFormatBits(mask: number): number {
  const data = (0b01 << 3) | mask; // ECC-L = 01
  let d = data << 10;
  for (let i = 4; i >= 0; i--) {
    if ((d >>> (i + 10)) & 1) {
      d ^= 0x537 << i;
    }
  }
  return ((data << 10) | d) ^ 0x5412;
}

function bchVersionBits(version: number): number {
  let d = version << 12;
  for (let i = 5; i >= 0; i--) {
    if ((d >>> (i + 12)) & 1) {
      d ^= 0x1f25 << i;
    }
  }
  return (version << 12) | d;
}

function makeGrid<T>(size: number, fill: T): T[][] {
  return Array.from({ length: size }, () => Array<T>(size).fill(fill));
}

function placeFunctionPatterns(spec: VersionSpec): {
  base: boolean[][];
  isFunction: boolean[][];
} {
  const { size, version, align } = spec;
  const base = makeGrid(size, false);
  const isFunction = makeGrid(size, false);

  const setFn = (r: number, c: number, dark: boolean): void => {
    base[r]![c] = dark;
    isFunction[r]![c] = true;
  };

  // 三个角落 7×7 定位符及外围 1 模块白边分隔区
  const drawFinder = (top: number, left: number): void => {
    for (let dr = -1; dr <= 7; dr++) {
      for (let dc = -1; dc <= 7; dc++) {
        const r = top + dr;
        const c = left + dc;
        if (r < 0 || r >= size || c < 0 || c >= size) continue;
        if (dr === -1 || dr === 7 || dc === -1 || dc === 7) {
          setFn(r, c, false);
        } else {
          const dist = Math.max(Math.abs(dr - 3), Math.abs(dc - 3));
          setFn(r, c, dist !== 2);
        }
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(0, size - 7);
  drawFinder(size - 7, 0);

  // 对齐图形（跳过与三个定位符重叠的角落）
  for (const r of align) {
    for (const c of align) {
      if ((r <= 8 && c <= 8) || (r <= 8 && c >= size - 8) || (r >= size - 8 && c <= 8)) {
        continue;
      }
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          const dist = Math.max(Math.abs(dr), Math.abs(dc));
          setFn(r + dr, c + dc, dist !== 1);
        }
      }
    }
  }

  // 时序图形（第 6 行与第 6 列，8 .. size-9）
  for (let i = 8; i <= size - 9; i++) {
    const dark = i % 2 === 0;
    setFn(6, i, dark);
    setFn(i, 6, dark);
  }

  // 固定深色模块 (4v + 9, 8) = (size - 8, 8)
  setFn(size - 8, 8, true);

  // 预留 15 位格式信息区（实际比特随掩码写入）
  for (let i = 0; i <= 8; i++) {
    if (i !== 6) {
      isFunction[8]![i] = true;
      isFunction[i]![8] = true;
    }
  }
  for (let i = size - 8; i < size; i++) {
    isFunction[8]![i] = true;
  }
  for (let i = size - 7; i < size; i++) {
    isFunction[i]![8] = true;
  }

  // Version ≥ 7 写入 18 位版本信息（左下与右上两块 6×3）
  if (version >= 7) {
    const verBits = bchVersionBits(version);
    for (let i = 0; i < 18; i++) {
      const dark = ((verBits >>> i) & 1) === 1;
      const a = Math.floor(i / 3);
      const b = size - 11 + (i % 3);
      setFn(b, a, dark);
      setFn(a, b, dark);
    }
  }

  return { base, isFunction };
}

function writeFormatBits(grid: boolean[][], mask: number): void {
  const size = grid.length;
  const bits = bchFormatBits(mask);
  for (let i = 0; i < 15; i++) {
    const dark = ((bits >>> i) & 1) === 1;

    // 第一份：左上角定位符外围（bit 0 在 (0, 8)，bit 14 在 (8, 0)）
    if (i < 6) grid[i]![8] = dark;
    else if (i === 6) grid[7]![8] = dark;
    else if (i === 7) grid[8]![8] = dark;
    else if (i === 8) grid[8]![7] = dark;
    else grid[8]![14 - i] = dark;

    // 第二份：右上 + 左下分割区（bit 0 在 (8, size-1)，bit 14 在 (size-1, 8)）
    if (i < 8) grid[8]![size - 1 - i] = dark;
    else grid[size - 15 + i]![8] = dark;
  }
}

function placeDataBits(
  base: boolean[][],
  isFunction: boolean[][],
  codewords: Uint8Array,
): void {
  const size = base.length;
  const totalBits = codewords.length * 8;
  let bitIndex = 0;
  let upward = true;

  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let vert = 0; vert < size; vert++) {
      const r = upward ? size - 1 - vert : vert;
      for (let j = 0; j < 2; j++) {
        const c = right - j;
        if (isFunction[r]![c]) continue;
        let dark = false;
        if (bitIndex < totalBits) {
          const byte = codewords[bitIndex >>> 3]!;
          dark = ((byte >>> (7 - (bitIndex & 7))) & 1) === 1;
        }
        base[r]![c] = dark;
        bitIndex++;
      }
    }
    upward = !upward;
  }
}

const MASK_PREDICATES: Array<(r: number, c: number) => boolean> = [
  (r, c) => (r + c) % 2 === 0,
  (r) => r % 2 === 0,
  (_r, c) => c % 3 === 0,
  (r, c) => (r + c) % 3 === 0,
  (r, c) => (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0,
  (r, c) => ((r * c) % 2) + ((r * c) % 3) === 0,
  (r, c) => (((r * c) % 2) + ((r * c) % 3)) % 2 === 0,
  (r, c) => (((r + c) % 2) + ((r * c) % 3)) % 2 === 0,
];

function applyMask(
  base: boolean[][],
  isFunction: boolean[][],
  mask: number,
): boolean[][] {
  const size = base.length;
  const pred = MASK_PREDICATES[mask]!;
  const out = base.map((row) => row.slice());
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      if (!isFunction[r]![c] && pred(r, c)) {
        out[r]![c] = !out[r]![c];
      }
    }
  }
  writeFormatBits(out, mask);
  return out;
}

function penaltyLine(line: boolean[]): number {
  let score = 0;
  let runLen = 1;
  for (let i = 1; i < line.length; i++) {
    if (line[i] === line[i - 1]) {
      runLen++;
    } else {
      if (runLen >= 5) score += 3 + (runLen - 5);
      runLen = 1;
    }
  }
  if (runLen >= 5) score += 3 + (runLen - 5);

  // Rule 3: 1011101 前或后接 4 个白模块
  for (let i = 0; i <= line.length - 11; i++) {
    const a =
      !line[i] &&
      !line[i + 1] &&
      !line[i + 2] &&
      !line[i + 3] &&
      line[i + 4] &&
      !line[i + 5] &&
      line[i + 6] &&
      line[i + 7] &&
      line[i + 8] &&
      !line[i + 9] &&
      line[i + 10];
    const b =
      line[i] &&
      !line[i + 1] &&
      line[i + 2] &&
      line[i + 3] &&
      line[i + 4] &&
      !line[i + 5] &&
      line[i + 6] &&
      !line[i + 7] &&
      !line[i + 8] &&
      !line[i + 9] &&
      !line[i + 10];
    if (a || b) score += 40;
  }

  return score;
}

function evaluatePenalty(grid: boolean[][]): number {
  const size = grid.length;
  let score = 0;
  let darkCount = 0;

  // Rule 1 + Rule 3（行与列）
  const col = new Array<boolean>(size);
  for (let r = 0; r < size; r++) {
    const row = grid[r]!;
    score += penaltyLine(row);
    for (let c = 0; c < size; c++) {
      if (row[c]) darkCount++;
      col[c] = grid[c]![r]!;
    }
    score += penaltyLine(col);
  }

  // Rule 2: 2×2 同色块
  for (let r = 0; r < size - 1; r++) {
    for (let c = 0; c < size - 1; c++) {
      const color = grid[r]![c]!;
      if (
        grid[r]![c + 1] === color &&
        grid[r + 1]![c] === color &&
        grid[r + 1]![c + 1] === color
      ) {
        score += 3;
      }
    }
  }

  // Rule 4: 深色模块比例偏离 50%
  const percent = (darkCount * 100) / (size * size);
  score += Math.floor(Math.abs(percent - 50) / 5) * 10;

  return score;
}

/* -------------------- 公开 API -------------------- */

/**
 * 将文本按 UTF-8 Byte 模式（ECC-L）编码为二维码布尔矩阵（true = 黑，false = 白）。
 * 自动选用能容纳输入的最小版本（Version 1–10，上限 271 UTF-8 字节）。
 */
export function encodeQrMatrix(text: string): boolean[][] {
  const bytes = new TextEncoder().encode(text);
  const spec = VERSIONS.find((v) => bytes.length <= maxByteCapacity(v));
  if (!spec) {
    throw new Error(
      `QR 文本过长（${bytes.length} 字节），Version 1–10 ECC-L 最多支持 271 UTF-8 字节`,
    );
  }

  const codewords = encodeCodewords(bytes, spec);
  const { base, isFunction } = placeFunctionPatterns(spec);
  placeDataBits(base, isFunction, codewords);

  let bestMatrix = applyMask(base, isFunction, 0);
  let bestPenalty = evaluatePenalty(bestMatrix);
  for (let mask = 1; mask < 8; mask++) {
    const candidate = applyMask(base, isFunction, mask);
    const penalty = evaluatePenalty(candidate);
    if (penalty < bestPenalty) {
      bestPenalty = penalty;
      bestMatrix = candidate;
    }
  }

  return bestMatrix;
}

/**
 * 将二维码矩阵转换为内联 `<svg>` 可用的 viewBox 尺寸与紧凑 `<path>` 指令字符串。
 */
export function qrToSvgPath(
  matrix: boolean[][],
  margin = 4,
): { size: number; path: string } {
  const n = matrix.length;
  const size = n + margin * 2;
  const parts: string[] = [];

  for (let r = 0; r < n; r++) {
    const row = matrix[r]!;
    let c = 0;
    while (c < n) {
      if (!row[c]) {
        c++;
        continue;
      }
      const start = c;
      while (c < n && row[c]) c++;
      const width = c - start;
      parts.push(`M${start + margin} ${r + margin}h${width}v1h-${width}z`);
    }
  }

  return { size, path: parts.join('') };
}
