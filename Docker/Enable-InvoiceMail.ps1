# Configure only the running DriveAway billing service. Use an app password for Gmail.
[CmdletBinding()]
param(
    [string]$SmtpHost = 'smtp.gmail.com',
    [ValidateRange(1,65535)][int]$Port = 587
)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\DriveAwayCompose.ps1"
$names = @('SMTP_USER','SMTP_PASSWORD','SMTP_HOST','SMTP_PORT','SMTP_AUTH','SMTP_STARTTLS','MAIL_FROM')
$original = @{}
foreach ($name in ($names + 'WSLENV')) {
    $original[$name] = [Environment]::GetEnvironmentVariable($name)
}
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    $state = Invoke-RestMethod 'http://127.0.0.1:8083/api/paiements/disponibilite' -TimeoutSec 10
    Write-Host "Serveur SMTP $SmtpHost sur le port $Port (STARTTLS)"
    Write-Host 'Seules les nouvelles factures soldees via Stripe seront envoyees aux adresses de facturation.'
    $gmail = $SmtpHost -eq 'smtp.gmail.com'
    Write-Host "Le destinataire est l'adresse de la facture. Vous pouvez y garder votre adresse ESPRIT."
    if ($gmail) {
        Write-Host "Envoi : choisissez un compte Gmail avec la validation en deux etapes."
        Write-Host "Creez le mot de passe d'application DriveAway sur https://myaccount.google.com/apppasswords"
        Write-Host "N'entrez jamais votre mot de passe habituel Gmail ou ESPRIT."
    }
    :account while ($true) {
        $address = (Read-Host 'Adresse du compte expediteur (Entree pour quitter)').Trim()
        if (!$address) { return }
        if ($address -notmatch '^[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+$') {
            Write-Warning 'Adresse invalide.'
            continue
        }
        if ($gmail -and $address -notmatch '@(gmail|googlemail)\.com$') {
            Write-Host "Une adresse scolaire ou professionnelle doit utiliser Gmail pour envoyer sur ce serveur."
            if ((Read-Host "Avez-vous genere un mot de passe d'application Google pour ce compte ? (oui/non)") -ne 'oui') {
                Write-Host 'Choisissez un autre compte Gmail pour envoyer les factures.'
                continue
            }
        }
        while ($true) {
            $secret = Read-Host "Mot de passe d'application (saisie masquee, Entree pour changer de compte)" -AsSecureString
            try {
                if (!$secret.Length) { continue account }
                $password = [Net.NetworkCredential]::new('', $secret).Password
                if ($gmail) {
                    $password = $password -replace '\s',''
                    if ($password -cnotmatch '^[a-zA-Z0-9]{16}$') {
                        Write-Warning "Google fournit 16 caracteres en 4 groupes. Copiez les 4 groupes depuis la page Google."
                        continue
                    }
                }
                $env:SMTP_PASSWORD = $password
                break account
            } finally {
                $password = $null
                $secret.Dispose()
            }
        }
    }
    $env:SMTP_USER = $env:MAIL_FROM = $address
    $env:SMTP_HOST = $SmtpHost
    $env:SMTP_PORT = "$Port"
    $env:SMTP_AUTH = $env:SMTP_STARTTLS = 'true'
    $env:WSLENV = (($names | ForEach-Object { $_ + '/u' }) -join ':') + ':' + $original['WSLENV']
    Write-Host 'Verification de la connexion SMTP sans envoi de message...'
    $check = @'
import os, smtplib, ssl, sys
try:
    with smtplib.SMTP(os.environ['SMTP_HOST'], int(os.environ['SMTP_PORT']), timeout=10) as smtp:
        smtp.starttls(context=ssl.create_default_context())
        smtp.login(os.environ['SMTP_USER'], os.environ['SMTP_PASSWORD'])
except smtplib.SMTPAuthenticationError:
    sys.exit('Authentification SMTP refusee. Verifiez le compte et le mot de passe application.')
except Exception:
    sys.exit('Connexion SMTP impossible. Verifiez le serveur, le port et STARTTLS.')
'@
    & wsl.exe -d Ubuntu-24.04 --exec python3 -c ($check.Replace("`r",""))
    if ($LASTEXITCODE -ne 0) { throw 'Configuration inchangee.' }
    Invoke-DriveAwayCompose up -d --no-build --pull never --no-deps --wait --wait-timeout 180 facturation-service
    $after = Invoke-RestMethod 'http://127.0.0.1:8083/api/paiements/disponibilite' -TimeoutSec 10
    if (!$after.mailConfigured -or ($state.stripeConfigured -and !$after.stripeConfigured)) {
        throw 'Configuration incomplete. Verifiez les parametres du service.'
    }
    Write-Host 'Configuration chargee. Apres le prochain paiement, consultez le suivi dans Details.'
} finally {
    foreach ($name in $original.Keys) {
        [Environment]::SetEnvironmentVariable($name, $original[$name])
    }
    Pop-Location
}
