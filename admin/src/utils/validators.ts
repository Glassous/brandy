export function isValidEmail(v: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v.trim());
}

export function isValidHttpUrl(v: string): boolean {
  return /^https?:\/\/\S+$/i.test(v.trim());
}
