<#
.SYNOPSIS
  Local smoke test: builds the services, starts them on the host against the Docker
  infrastructure, checks health and Eureka registration, and runs the order flow.

.DESCRIPTION
  Infrastructure must already be running:  docker compose up -d
  Each service reads extra environment variables from <service>/.env (KEY=VALUE lines),
  e.g. DB_USER / DB_PASSWORD for product and order. Values are never printed.

  The order flow calls product, order and notification directly (not through the gateway),
  because the gateway needs a Keycloak PKCE token that requires a browser login.
  The gateway is checked for health and for rejecting requests without a token.

.EXAMPLE
  ./scripts/smoke-test.ps1                 # build, start, test, stop
  ./scripts/smoke-test.ps1 -SkipBuild      # reuse existing jars
  ./scripts/smoke-test.ps1 -KeepRunning    # leave the services running afterwards
  ./scripts/smoke-test.ps1 -NoStart        # services are already running (e.g. from IntelliJ)
#>
param(
    [switch]$SkipBuild,
    [switch]$NoStart,
    [switch]$KeepRunning,
    [string]$MongoUri = 'mongodb://localhost:27017/userdb'
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$LogDir = Join-Path $Root 'logs\smoke'
$script:Failures = 0
$script:Pids = @()

function Write-Pass([string]$msg) { Write-Host "  [PASS] $msg" -ForegroundColor Green }
function Write-Fail([string]$msg) { Write-Host "  [FAIL] $msg" -ForegroundColor Red; $script:Failures++ }
function Write-Step([string]$msg) { Write-Host "`n== $msg" -ForegroundColor Cyan }

function Test-Port([int]$port) {
    $client = New-Object Net.Sockets.TcpClient
    try { $client.ConnectAsync('127.0.0.1', $port).Wait(1000) -and $client.Connected } catch { $false } finally { $client.Dispose() }
}

function Invoke-Http([string]$method, [string]$url, $body = $null, [hashtable]$headers = @{}) {
    $params = @{ Method = $method; Uri = $url; Headers = $headers; UseBasicParsing = $true; TimeoutSec = 30 }
    # -InputObject (not the pipeline) keeps a one-item array a JSON array
    if ($null -ne $body) { $params.Body = (ConvertTo-Json -InputObject $body -Depth 5); $params.ContentType = 'application/json' }
    try {
        $r = Invoke-WebRequest @params
        return [pscustomobject]@{ Status = [int]$r.StatusCode; Body = $r.Content }
    } catch {
        if ($_.Exception.Response) { return [pscustomobject]@{ Status = [int]$_.Exception.Response.StatusCode; Body = $null } }
        return [pscustomobject]@{ Status = 0; Body = $_.Exception.Message }
    }
}

function Wait-Until([scriptblock]$check, [int]$timeoutSec) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    while ((Get-Date) -lt $deadline) {
        if (& $check) { return $true }
        Start-Sleep -Seconds 2
    }
    return $false
}

function Get-JavaExe {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) { return "$env:JAVA_HOME\bin\java.exe" }
    # Resolve the real java.exe; the Oracle "javapath" shim spawns a child process we could not stop.
    $props = & cmd /c "java -XshowSettings:properties -version 2>&1"
    $home_ = ($props | Select-String 'java.home = (.+)$').Matches[0].Groups[1].Value.Trim()
    return Join-Path $home_ 'bin\java.exe'
}

function Read-EnvFile([string]$service) {
    $vars = @{}
    $file = Join-Path $Root "$service\.env"
    if (Test-Path $file) {
        foreach ($line in Get-Content $file) {
            if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') { $vars[$Matches[1]] = $Matches[2].Trim().Trim('"') }
        }
    }
    return $vars
}

function Start-EcomService([string]$service) {
    $jar = Get-ChildItem "$Root\$service\target\*.jar" | Where-Object Name -notmatch 'original|plain' | Select-Object -First 1
    if (-not $jar) { throw "No jar for $service. Run without -SkipBuild." }
    $vars = Read-EnvFile $service
    if ($service -eq 'user' -and -not $vars.ContainsKey('MONGO_URI') -and -not $env:MONGO_URI) { $vars['MONGO_URI'] = $MongoUri }
    $saved = @{}
    foreach ($k in $vars.Keys) { $saved[$k] = [Environment]::GetEnvironmentVariable($k); [Environment]::SetEnvironmentVariable($k, $vars[$k]) }
    try {
        $p = Start-Process -FilePath $script:Java -ArgumentList '-jar', "`"$($jar.FullName)`"" -WorkingDirectory $Root `
            -RedirectStandardOutput "$LogDir\$service.out" -RedirectStandardError "$LogDir\$service.err" -WindowStyle Hidden -PassThru
    } finally {
        foreach ($k in $saved.Keys) { [Environment]::SetEnvironmentVariable($k, $saved[$k]) }
    }
    $script:Pids += $p.Id
    Set-Content -Path "$LogDir\pids.txt" -Value $script:Pids
    Write-Host "  started $service (pid $($p.Id))"
}

function Test-Health([string]$name, [int]$port) {
    $ok = Wait-Until { (Invoke-Http GET "http://localhost:$port/actuator/health").Status -eq 200 } 120
    if ($ok) { Write-Pass "$name is UP on $port" } else {
        $r = Invoke-Http GET "http://localhost:$port/actuator/health"
        Write-Fail "$name health on $port returned $($r.Status) (see logs\smoke\$name.out)"
    }
    return $ok
}

$services = [ordered]@{ configserver = 8888; eureka = 8761; product = 8081; user = 8082; order = 8083; notification = 8084; gateway = 8080 }

try {
    # ------------------------------------------------------------------ infrastructure
    Write-Step 'Infrastructure (docker compose)'
    $infra = [ordered]@{ PostgreSQL = 5432; MongoDB = 27017; Keycloak = 8443; Kafka = 9092; RabbitMQ = 5672; Redis = 6379; Zipkin = 9411 }
    foreach ($k in $infra.Keys) { if (Test-Port $infra[$k]) { Write-Pass "$k on $($infra[$k])" } else { Write-Fail "$k is not reachable on $($infra[$k])" } }
    if ($script:Failures) { throw 'Infrastructure is not complete. Run: docker compose up -d' }

    # ------------------------------------------------------------------ build + start
    if (-not $NoStart) {
        $busy = @($services.Keys | Where-Object { $_ -ne 'notification' -and (Test-Port $services[$_]) })
        if ($busy) { throw "Ports already in use for: $($busy -join ', '). Stop them or use -NoStart." }

        if (-not $SkipBuild) {
            Write-Step 'Build'
            foreach ($s in $services.Keys) {
                Push-Location "$Root\$s"
                & .\mvnw.cmd -q -DskipTests package *> "$env:TEMP\smoke-build-$s.log"
                $code = $LASTEXITCODE
                Pop-Location
                if ($code -ne 0) { throw "Build failed for $s (see $env:TEMP\smoke-build-$s.log)" }
                Write-Pass "built $s"
            }
        }

        Write-Step 'Start services'
        New-Item -ItemType Directory -Force $LogDir | Out-Null
        $script:Java = Get-JavaExe
        Start-EcomService configserver
        if (-not (Test-Health configserver 8888)) { throw 'Config server did not start.' }
        Start-EcomService eureka
        $eurekaUp = Wait-Until { (Invoke-Http GET 'http://localhost:8761/').Status -eq 200 } 120
        if (-not $eurekaUp) { throw 'Eureka did not start.' }
        foreach ($s in 'product', 'user', 'order', 'notification', 'gateway') { Start-EcomService $s }
    }

    # ------------------------------------------------------------------ health
    Write-Step 'Health'
    Write-Pass 'configserver and eureka are up'
    foreach ($s in 'product', 'user', 'order') { Test-Health $s $services[$s] | Out-Null }
    # The gateway secures every path, /actuator/health included, so 401 means it is up.
    if (Wait-Until { (Invoke-Http GET 'http://localhost:8080/actuator/health').Status -in 200, 401 } 120) {
        Write-Pass 'gateway is responding on 8080'
    } else { Write-Fail 'gateway is not responding on 8080 (see logs\smoke\gateway.out)' }
    $notifLog = "$LogDir\notification.out"
    # Where to read the notification log: our own log file, or the container when running in Docker
    $script:NotifSource = $null
    if (-not $NoStart) { $script:NotifSource = 'file' }
    elseif ((docker ps --filter 'name=^notification$' --format '{{.Names}}' 2>$null) -eq 'notification') { $script:NotifSource = 'docker' }
    function Test-NotificationLog([string]$pattern) {
        if ($script:NotifSource -eq 'file') { return (Test-Path $notifLog) -and (Select-String -Path $notifLog -Pattern $pattern -Quiet) }
        if ($script:NotifSource -eq 'docker') { return [bool]((docker logs notification 2>&1 | Out-String) -match $pattern) }
        return $false
    }
    if ($script:NotifSource) {
        if (Wait-Until { Test-NotificationLog 'Started NotificationApplication' } 120) {
            Write-Pass "notification started ($($script:NotifSource) log)"
        } else { Write-Fail "notification did not start ($($script:NotifSource) log)" }
    }

    # ------------------------------------------------------------------ config server
    Write-Step 'Config server'
    foreach ($app in 'gateway-service', 'product-service', 'user-service', 'order-service') {
        $r = Invoke-Http GET "http://localhost:8888/$app/default"
        if ($r.Status -eq 200 -and ($r.Body | ConvertFrom-Json).propertySources.Count -gt 0) { Write-Pass "$app config served" } else { Write-Fail "$app config returned $($r.Status)" }
    }

    # ------------------------------------------------------------------ eureka
    Write-Step 'Eureka registration'
    $expected = 'GATEWAY-SERVICE', 'PRODUCT-SERVICE', 'USER-SERVICE', 'ORDER-SERVICE'
    $registered = @()
    Wait-Until {
        try { $script:apps = Invoke-RestMethod 'http://localhost:8761/eureka/apps' -Headers @{ Accept = 'application/json' } } catch { return $false }
        $names = @($script:apps.applications.application | ForEach-Object { $_.name })
        @($expected | Where-Object { $names -notcontains $_ }).Count -eq 0
    } 90 | Out-Null
    $registered = @($script:apps.applications.application | ForEach-Object { $_.name })
    foreach ($e in $expected) { if ($registered -contains $e) { Write-Pass "$e registered" } else { Write-Fail "$e not registered" } }

    # ------------------------------------------------------------------ gateway
    Write-Step 'Gateway security'
    $r = Invoke-Http GET 'http://localhost:8080/api/products'
    if ($r.Status -eq 401) { Write-Pass 'request without token is rejected (401)' } else { Write-Fail "request without token returned $($r.Status), expected 401" }

    # ------------------------------------------------------------------ order flow
    Write-Step 'Order flow (direct to services)'
    $productId = $null
    $users = Invoke-Http GET 'http://localhost:8082/api/users'
    $userId = $null
    if ($users.Status -eq 200) {
        # Pipe through ForEach-Object so an empty JSON array gives 0 items, not 1 (PowerShell 5.1)
        $list = @($users.Body | ConvertFrom-Json | ForEach-Object { $_ })
        Write-Pass "user-service lists users ($($list.Count))"
        # Cart and order identify the caller by the Keycloak id (the JWT subject that the gateway puts
        # in X-User-ID), so only users that have one can order.
        $withKc = @($list | Where-Object { $_.keycloakId })
        if ($withKc.Count -gt 0) { $userId = [string]$withKc[0].keycloakId }
    } else { Write-Fail "GET /api/users returned $($users.Status)" }

    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $created = Invoke-Http POST 'http://localhost:8081/api/products' @{
        name = "smoke-test-$stamp"; description = 'created by scripts/smoke-test.ps1'; price = 10.5
        stockQuantity = 5; category = 'smoke-test'; imageUrl = 'http://example.com/x.png'
    }
    if ($created.Status -eq 201 -or $created.Status -eq 200) {
        $productId = [string]($created.Body | ConvertFrom-Json).id
        Write-Pass "product created (id $productId)"
    } else { Write-Fail "POST /api/products returned $($created.Status)" }

    if (-not $userId) {
        Write-Fail 'no user with a keycloakId to order with; create one through POST /api/users and rerun'
    } elseif ($productId) {
        $h = @{ 'X-User-ID' = $userId }
        # Right after startup the order service may not yet see product-service in its Eureka
        # cache (refreshed every 30s) and answers 400; keep trying for a while.
        $cart = $null
        Wait-Until {
            $script:cart = Invoke-Http POST 'http://localhost:8083/api/cart' @{ productId = $productId; quantity = 2 } $h
            $script:cart.Status -in 200, 201
        } 90 | Out-Null
        $cart = $script:cart
        if ($cart.Status -eq 201 -or $cart.Status -eq 200) { Write-Pass "added to cart (user $userId)" } else { Write-Fail "POST /api/cart returned $($cart.Status)" }

        $order = Invoke-Http POST 'http://localhost:8083/api/orders' $null $h
        if ($order.Status -eq 201 -or $order.Status -eq 200) {
            $orderBody = if ($order.Body) { $order.Body | ConvertFrom-Json } else { $null }
            $orderId = if ($orderBody) { [string]$orderBody.id } else { '' }
            if ($orderId) { Write-Pass "order created (id $orderId)" } else { Write-Fail "order created ($($order.Status)) but the response has no order id" }
            # 2 x 10.5: the cart must use the product's real price and multiply by quantity
            if ($orderBody -and [decimal]$orderBody.totalAmount -eq 21) { Write-Pass 'order total is price x quantity (21.00)' }
            elseif ($orderBody) { Write-Fail "order total is $($orderBody.totalAmount), expected 21.00" }
            if (-not $orderId) {
                Write-Host '  (skipping the Kafka check: no order id to look for)'
            } elseif (-not $script:NotifSource) {
                Write-Host '  (check the notification log yourself: it is not reachable from this script)'
            } elseif (Wait-Until { Test-NotificationLog "Received order created event for order : $orderId\b" } 60) {
                Write-Pass 'notification received the Kafka event'
            } else { Write-Fail "notification did not log order $orderId within 60s" }
        } else { Write-Fail "POST /api/orders returned $($order.Status)" }

        # Stock: created with 5, the order took 2
        $stock = { [int]((Invoke-Http GET "http://localhost:8081/api/products/$productId").Body | ConvertFrom-Json).stockQuantity }
        $left = & $stock
        if ($left -eq 3) { Write-Pass 'order decreased the stock (5 -> 3)' } else { Write-Fail "stock is $left after the order, expected 3" }

        $tooMany = Invoke-Http POST 'http://localhost:8081/api/products/stock/reserve' @(@{ productId = $productId; quantity = 999 })
        $after = & $stock
        if ($tooMany.Status -eq 409 -and $after -eq 3) { Write-Pass 'reserving more than the stock is refused (409) and changes nothing' }
        else { Write-Fail "reserving 999 returned $($tooMany.Status), stock is now $after (expected 409 and 3)" }

        $negative = Invoke-Http POST 'http://localhost:8081/api/products/stock/reserve' @(@{ productId = $productId; quantity = -5 })
        if ($negative.Status -eq 400 -and (& $stock) -eq 3) { Write-Pass 'a negative quantity is refused (400)' }
        else { Write-Fail "reserving -5 returned $($negative.Status) (expected 400)" }
    }

    if ($productId) {
        $del = Invoke-Http DELETE "http://localhost:8081/api/products/$productId"
        if ($del.Status -lt 300) { Write-Pass 'test product deleted' } else { Write-Host "  (could not delete test product: $($del.Status))" }
    }
} catch {
    Write-Fail $_.Exception.Message
} finally {
    if ($script:Pids.Count -and -not $KeepRunning) {
        Write-Step 'Stop services'
        foreach ($id in $script:Pids) { Stop-Process -Id $id -Force -ErrorAction SilentlyContinue }
        Remove-Item "$LogDir\pids.txt" -ErrorAction SilentlyContinue
        Write-Host "  stopped $($script:Pids.Count) processes"
    } elseif ($script:Pids.Count) {
        Write-Host "`nServices left running. PIDs are in logs\smoke\pids.txt"
    }
    Write-Host ''
    if ($script:Failures) { Write-Host "SMOKE TEST FAILED ($($script:Failures) failures)" -ForegroundColor Red; exit 1 }
    Write-Host 'SMOKE TEST PASSED' -ForegroundColor Green
}
