<#
.SYNOPSIS
    Applies sample-data\seed-rich-demo-data.sql (>= 30 rows per table across all 17 tables)
    to the running Docker MySQL 8.4 container (loopy-shoe-mysql).
#>
[CmdletBinding()]
param(
    [string]$Container = "loopy-shoe-mysql",
    [string]$Database  = "loopy_shoe_store",
    [string]$User      = "loopy_user",
    [string]$Password  = "loopy_secret_2026"
)

$ErrorActionPreference = "Stop"
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$SeedFile    = Join-Path $ProjectRoot "sample-data\seed-rich-demo-data.sql"

if (-not (Test-Path $SeedFile)) {
    throw "Seed SQL file not found: $SeedFile"
}

Write-Host "==> Applying $SeedFile to Docker container '$Container' ($Database)..." -ForegroundColor Cyan
$sqlBytes = [System.IO.File]::ReadAllBytes($SeedFile)
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = "docker"
$psi.Arguments = "exec -i $Container mysql --default-character-set=utf8mb4 -u$User -p$Password $Database"
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$psi.UseShellExecute = $false
$proc = [System.Diagnostics.Process]::Start($psi)
$proc.StandardInput.BaseStream.Write($sqlBytes, 0, $sqlBytes.Length)
$proc.StandardInput.Close()
$stdout = $proc.StandardOutput.ReadToEnd()
$stderr = $proc.StandardError.ReadToEnd()
$proc.WaitForExit()

if ($stdout) { Write-Host $stdout }
if ($proc.ExitCode -ne 0) {
    Write-Error "MySQL seed failed (exit $($proc.ExitCode)):`n$stderr"
    exit $proc.ExitCode
}

Write-Host "==> Verifying exact row counts across all 20 tables..." -ForegroundColor Cyan
$verifySql = @"
SELECT 'brands' AS table_name, COUNT(*) AS row_count FROM brands
UNION ALL SELECT 'categories', COUNT(*) FROM categories
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'product_variants', COUNT(*) FROM product_variants
UNION ALL SELECT 'employees', COUNT(*) FROM employees
UNION ALL SELECT 'accounts', COUNT(*) FROM accounts
UNION ALL SELECT 'suppliers', COUNT(*) FROM suppliers
UNION ALL SELECT 'customers', COUNT(*) FROM customers
UNION ALL SELECT 'promotions', COUNT(*) FROM promotions
UNION ALL SELECT 'promotion_products', COUNT(*) FROM promotion_products
UNION ALL SELECT 'cash_shifts', COUNT(*) FROM cash_shifts
UNION ALL SELECT 'purchase_orders', COUNT(*) FROM purchase_orders
UNION ALL SELECT 'purchase_order_items', COUNT(*) FROM purchase_order_items
UNION ALL SELECT 'orders', COUNT(*) FROM orders
UNION ALL SELECT 'order_items', COUNT(*) FROM order_items
UNION ALL SELECT 'stock_movements', COUNT(*) FROM stock_movements
UNION ALL SELECT 'audit_logs', COUNT(*) FROM audit_logs
UNION ALL SELECT 'role_permissions', COUNT(*) FROM role_permissions
UNION ALL SELECT 'permission_groups', COUNT(*) FROM permission_groups
UNION ALL SELECT 'permission_group_items', COUNT(*) FROM permission_group_items;
"@
& docker exec $Container mysql "-u$User" "-p$Password" $Database -e $verifySql
