# Windows + WSL. Run with powershell.exe -NoProfile -File Docker\Start-StripeTest.ps1
[CmdletBinding()]
param([switch]$Status)

$ErrorActionPreference = 'Stop'
$profileDir = Join-Path $env:USERPROFILE '.config\driveaway'
$cli = Join-Path $profileDir 'stripe.exe'
$envFile = Join-Path $profileDir 'stripe-test.env'
$names = @('STRIPE_SECRET_KEY','STRIPE_PUBLISHABLE_KEY','STRIPE_WEBHOOK_SECRET','STRIPE_SUCCESS_URL','STRIPE_CANCEL_URL','STRIPE_TEST_CURRENCY')
$original = @{}
foreach ($key in ($names + @('WSLENV','STRIPE_API_KEY'))) {
    $original[$key] = [Environment]::GetEnvironmentVariable($key)
}

. "$PSScriptRoot\DriveAwayCompose.ps1"

function Read-StripeValue([string]$label) {
    $value = Read-Host $label -AsSecureString
    return [Net.NetworkCredential]::new('', $value).Password
}

function Wait-DriveAwayBilling {
    # Docker health alone does not mean the gateway has refreshed its Eureka cache.
    Write-Host 'Facturation demarre. Verification de la route via Angular et la Gateway...'
    $deadline = [DateTime]::UtcNow.AddSeconds(210)
    $ready = 0
    do {
        try {
            $registry = Invoke-RestMethod 'http://127.0.0.1:8761/eureka/apps' -Headers @{Accept='application/json'} -TimeoutSec 5
            $instances = @($registry.applications.application | Where-Object name -eq 'FACTURATION-SERVICE' | ForEach-Object { $_.instance } | Where-Object status -eq 'UP')
            $api = Invoke-RestMethod 'http://127.0.0.1:4200/facturation-service/v3/api-docs' -TimeoutSec 6
            if ($instances.Count -eq 1 -and $api.paths.'/api/factures/{id}/checkout'.post -and $api.paths.'/api/stripe/webhook'.post) {
                $ready++
            } else { $ready = 0 }
            if ($ready -ge 3) {
                Write-Host 'Facturation accessible depuis le navigateur.'
                return
            }
        } catch {
            # A stale route can return 500 until Eureka republishes the instance.
            $ready = 0
        }
        Start-Sleep -Seconds 3
    } while ([DateTime]::UtcNow -lt $deadline)
    throw 'Facturation ne repond pas via le port 4200. Verifier la Gateway et Eureka.'
}

Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    if ($Status) {
        Invoke-DriveAwayCompose ps
        Wait-DriveAwayBilling
        return
    }
    if (!(Test-Path -LiteralPath $cli)) {
        $cli = (Get-Command stripe.exe -ErrorAction Stop).Source
    }
    if (Test-Path -LiteralPath $envFile) {
        foreach ($line in [IO.File]::ReadAllLines($envFile)) {
            if ($line -match '^\s*(STRIPE_[A-Z_]+)\s*=(.*)$' -and $names -contains $Matches[1]) {
                [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2].Trim())
            }
        }
    }
    if (!$env:STRIPE_SECRET_KEY) {
        $env:STRIPE_SECRET_KEY = Read-StripeValue 'Cle secrete du sandbox Stripe (saisie masquee)'
    }
    if ($env:STRIPE_SECRET_KEY -cnotmatch '^sk_test_[a-zA-Z0-9]+$' -or
        ($env:STRIPE_PUBLISHABLE_KEY -and $env:STRIPE_PUBLISHABLE_KEY -cnotmatch '^pk_test_[a-zA-Z0-9]+$')) {
        throw 'Seules les cles de test Stripe sont acceptees.'
    }
    if (!$env:STRIPE_SUCCESS_URL) { $env:STRIPE_SUCCESS_URL = 'http://localhost:4200/facturation?stripe=success' }
    if (!$env:STRIPE_CANCEL_URL) { $env:STRIPE_CANCEL_URL = 'http://localhost:4200/facturation?stripe=cancel' }

    $headers = @{Authorization = 'Bearer ' + $env:STRIPE_SECRET_KEY}
    try {
        $account = Invoke-RestMethod -Uri 'https://api.stripe.com/v1/account' -Headers $headers -MaximumRedirection 0 -TimeoutSec 20
        if ($account.country -notmatch '^[A-Z]{2}$') { throw 'Pays inconnu.' }
        $spec = Invoke-RestMethod -Uri ("https://api.stripe.com/v1/country_specs/" + $account.country) -Headers $headers -MaximumRedirection 0 -TimeoutSec 20
    } catch {
        throw 'Impossible de verifier le compte Stripe Test. Verifier le reseau, les droits et la cle du sandbox.'
    }
    if (!$env:STRIPE_TEST_CURRENCY) {
        if ($spec.supported_payment_currencies -contains 'tnd') { $env:STRIPE_TEST_CURRENCY = 'TND' }
        else { $env:STRIPE_TEST_CURRENCY = 'EUR' }
    }
    $env:STRIPE_TEST_CURRENCY = $env:STRIPE_TEST_CURRENCY.ToUpperInvariant()
    if ($env:STRIPE_TEST_CURRENCY -notin @('EUR','USD','TND') -or
        $spec.supported_payment_currencies -notcontains $env:STRIPE_TEST_CURRENCY) {
        throw 'Devise de test non prise en charge par ce compte. Les factures restent en TND.'
    }
    Write-Host "Factures en TND. Checkout de test en $env:STRIPE_TEST_CURRENCY. Le taux de demonstration est affiche avant le paiement."

    $env:STRIPE_API_KEY = $env:STRIPE_SECRET_KEY
    $events = 'checkout.session.completed,checkout.session.expired,checkout.session.async_payment_succeeded,checkout.session.async_payment_failed'
    $listener = @('listen','--events',$events,'--forward-to','http://127.0.0.1:8080/api/stripe/webhook')
    $secret = & $cli @listener --print-secret 2>$null | Where-Object { $_ -cmatch '^whsec_[a-zA-Z0-9]+$' } | Select-Object -Last 1
    if (!$secret -or $LASTEXITCODE -ne 0) { throw 'Stripe CLI ne peut pas ouvrir le webhook du sandbox. Verifier les droits CLI.' }
    $env:STRIPE_WEBHOOK_SECRET = $secret
    $env:WSLENV = (($names | ForEach-Object { $_ + '/u' }) -join ':') + ':' + $original['WSLENV']
    Invoke-DriveAwayCompose up -d --no-build --pull never --no-recreate
    Invoke-DriveAwayCompose up -d --no-build --pull never --no-deps --wait --wait-timeout 180 facturation-service
    $state = Invoke-RestMethod 'http://127.0.0.1:8083/api/paiements/disponibilite' -TimeoutSec 15
    if (!$state.stripeConfigured -or !$state.webhookConfigured) { throw 'Configuration Stripe non chargee.' }
    Wait-DriveAwayBilling
    Write-Host 'DriveAway http://localhost:4200/facturation - garder cette console ouverte pour les webhooks.'
    $ErrorActionPreference = 'Continue'
    & $cli @listener 2>&1 | ForEach-Object {
        $message = $_.ToString()
        if ($message -match 'whsec_') { Write-Host 'Ecoute Stripe active.' }
        elseif ($message -match '(?:-->|<--).*checkout\.session\.' -and $message -notmatch '(sk_|rk_|pk_|Bearer)') {
            Write-Host $message
        }
    }
    if ($LASTEXITCODE -ne 0) { throw 'Ecoute Stripe interrompue. Verifier les droits CLI et le reseau.' }
} finally {
    foreach ($key in $original.Keys) { [Environment]::SetEnvironmentVariable($key,$original[$key]) }
    Pop-Location
}
