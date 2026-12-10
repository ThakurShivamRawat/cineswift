export const POPULAR_CITIES = [
  { name: 'Gwalior', state: 'Madhya Pradesh' },
  { name: 'Indore', state: 'Madhya Pradesh' },
  { name: 'Bhopal', state: 'Madhya Pradesh' },
  { name: 'Delhi NCR', state: 'Delhi' },
  { name: 'Mumbai', state: 'Maharashtra' },
  { name: 'Bengaluru', state: 'Karnataka' },
];

export const ALL_CITIES = [
  ...POPULAR_CITIES,
  { name: 'Pune', state: 'Maharashtra' },
  { name: 'Hyderabad', state: 'Telangana' },
  { name: 'Chennai', state: 'Tamil Nadu' },
  { name: 'Kolkata', state: 'West Bengal' },
  { name: 'Jaipur', state: 'Rajasthan' },
  { name: 'Ahmedabad', state: 'Gujarat' },
];

export function parseVotesCount(votesStr) {
  if (typeof votesStr === 'number') return votesStr;
  const cleaned = String(votesStr || '0').trim().toUpperCase();
  const num = parseFloat(cleaned) || 0;
  if (cleaned.endsWith('M')) return num * 1_000_000;
  if (cleaned.endsWith('K')) return num * 1_000;
  return num;
}

export function parseDurationMinutes(durationStr) {
  if (typeof durationStr === 'number') return durationStr;
  const match = String(durationStr || '').match(/(?:(\d+)h)?\s*(?:(\d+)m)?/i);
  if (!match) return 0;
  const hours = parseInt(match[1] || '0', 10);
  const mins = parseInt(match[2] || '0', 10);
  return hours * 60 + mins;
}

export const AGE_ADVISORIES = {
  A: 'Adults Only (18+): Strictly restricted to adult audiences. Valid government photo ID required at cinema entry.',
  'UA 16+': 'Parental Guidance advised for children below 16 years due to intense action and thriller sequences.',
  'UA 13+': 'Parental Guidance advised for children below 13 years. Contains mild action and thematic intensity.',
  U: 'Universal: Suitable for family audiences of all ages.',
};

export const DEFAULT_TRAILER_FALLBACK_URL =
  'https://media.w3.org/2010/05/sintel/trailer.mp4';

export function getShowtimeSeatKey({ movieId, cinemaId, dateIso, showtimeTime }) {
  return `${movieId}__${cinemaId}__${dateIso}__${showtimeTime}`;
}
