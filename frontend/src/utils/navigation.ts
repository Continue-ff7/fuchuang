export function safeRedirect(value: unknown, fallback = '/'): string {
  if (
    typeof value !== 'string' ||
    !value.startsWith('/') ||
    value.startsWith('//') ||
    value.includes('\\') ||
    value.split('?')[0] === '/login'
  ) {
    return fallback
  }
  return value
}
