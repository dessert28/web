import { describe, expect, it } from 'vitest';
import { extractBriefToken } from './DoctorBriefPage';

describe('extractBriefToken', () => {
  it('accepts a bare token', () => {
    expect(extractBriefToken('ae4wZowKiX1A5f0w2L5yzYP-iKQeWxG2ZG2095gi38')).toBe(
      'ae4wZowKiX1A5f0w2L5yzYP-iKQeWxG2ZG2095gi38',
    );
  });

  it('extracts the token from a full share link', () => {
    expect(
      extractBriefToken('http://localhost:5173/doctor/brief?token=ae4wZowKiX1A5f0w2L5yzYP-iKQeWxG2ZG2095gi38'),
    ).toBe('ae4wZowKiX1A5f0w2L5yzYP-iKQeWxG2ZG2095gi38');
  });

  it('extracts the token from relative links and query strings', () => {
    expect(extractBriefToken('/doctor/brief?token=abc123')).toBe('abc123');
    expect(extractBriefToken('?token=abc123')).toBe('abc123');
    expect(extractBriefToken('doctor/brief?token=abc123')).toBe('abc123');
  });

  it('trims surrounding whitespace', () => {
    expect(extractBriefToken('  abc123  ')).toBe('abc123');
    expect(extractBriefToken(' http://localhost:5173/doctor/brief?token=abc123 ')).toBe('abc123');
  });

  it('returns empty for links without a token', () => {
    expect(extractBriefToken('http://localhost:5173/doctor/brief')).toBe('');
    expect(extractBriefToken('')).toBe('');
    expect(extractBriefToken('   ')).toBe('');
  });
});
