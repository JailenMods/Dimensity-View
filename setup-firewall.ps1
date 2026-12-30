#Requires -RunAsAdministrator
<#
.SYNOPSIS
    Abre los puertos locales de Dimensity View en el Firewall de Windows (solo perfil Privado/Dominio).
#>

Write-Host "Configurando reglas de Firewall para Dimensity View..." -ForegroundColor Cyan

$rules = @(
    @{ Name = "Dimensity View - Discovery (UDP 48620)"; Protocol = "UDP"; Port = 48620 },
    @{ Name = "Dimensity View - Control (TCP 48621)";   Protocol = "TCP"; Port = 48621 }
)

foreach ($r in $rules) {
    Get-NetFirewallRule -DisplayName $r.Name -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    New-NetFirewallRule `
        -DisplayName $r.Name `
        -Direction Inbound `
        -Action Allow `
        -Protocol $r.Protocol `
        -LocalPort $r.Port `
        -Profile Private,Domain `
        -Description "Permite conexiones LAN locales para Dimensity View." | Out-Null
    Write-Host "  [OK] $($r.Name)" -ForegroundColor Green
}

Write-Host "`nListo. Si tu red Wi-Fi figura como 'Publica', cambiala a 'Privada' en Configuracion de Windows -> Red e Internet." -ForegroundColor Yellow
