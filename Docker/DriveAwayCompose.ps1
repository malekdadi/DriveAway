function Invoke-DriveAwayCompose {
    # Keep the other integration configured when updating only Stripe or SMTP.
    # Values stay inside WSL and never appear in the command line or the console.
    $launcher = @'
set -eu
D=$HOME/.local/share/driveaway-main-2221c4f
test -f "$D/local.yml" || exit 42
export DOCKER_CONFIG="$D/config" COMPOSE_PARALLEL_LIMIT=2
compose=(docker compose -p driveawaymain2221 -f docker-compose.yml -f "$D/local.yml")
if [[ $1 == up ]]; then
    current=$("${compose[@]}" ps -q facturation-service)
    if [[ -n "$current" ]]; then
        if [[ -z "${STRIPE_SECRET_KEY:-}" ]]; then
            for name in STRIPE_SECRET_KEY STRIPE_PUBLISHABLE_KEY STRIPE_WEBHOOK_SECRET STRIPE_TEST_CURRENCY STRIPE_SUCCESS_URL STRIPE_CANCEL_URL; do
                value=$(docker exec "$current" printenv "$name")
                export "$name=$value"
            done
        fi
        if [[ -z "${SMTP_USER:-}" ]] && docker exec "$current" printenv SMTP_HOST >/dev/null; then
            for name in SMTP_USER SMTP_PASSWORD SMTP_HOST SMTP_PORT SMTP_AUTH SMTP_STARTTLS MAIL_FROM; do
                value=$(docker exec "$current" printenv "$name")
                export "$name=$value"
            done
        fi
    fi
fi
exec "${compose[@]}" "$@"
'@
    & wsl.exe -d Ubuntu-24.04 --exec bash -c ($launcher.Replace("`r",'').Replace('"','\"')) bash @args
    if ($LASTEXITCODE -ne 0) { throw 'Echec de Compose WSL. Voir Documentation/STRIPE_TEST.md.' }
}
