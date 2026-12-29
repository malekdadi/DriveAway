// Preserve useful domain feedback, never expose infrastructure diagnostics.
export function userMessage(detail: unknown, fallback: string): string {
  if (typeof detail !== 'string' || !detail.trim() || detail.length > 400) return fallback;
  return /gateway|eureka|keycloak|swagger|rabbitmq|localhost|\b(?:api|jwt|http|https|sql|exception)\b|[a-z]+-service|stacktrace/i.test(
    detail,
  )
    ? fallback
    : detail.trim();
}
