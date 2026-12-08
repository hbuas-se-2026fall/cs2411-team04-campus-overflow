<#
.SYNOPSIS
    问题列表接口压测：并发 10 / 50 / 100 三档，每档 60 秒。

.DESCRIPTION
    打 GET /api/v1/questions?page=1&size=20，记录 P50 / P95 / P99 延迟、QPS、错误率，
    并在每档前后抓一次 Micrometer 指标，验证列表缓存是否真的命中（T4-06 验收第 5、6 条）。

    为什么用 PowerShell 而不是 Node：
      - 仓库里已有 http/auth-smoke.ps1 与 http/docker-check.ps1，工具链统一，不额外引依赖；
      - 本机没有全局 Node（CI 与开发机的 node 来自不同来源），用 PS 只需 Windows 自带环境；
      - 真正需要高并发的场景才值得上 wrk/k6，本卡打的是「单机单实例能扛多少」的量级，
        PS 的 Runspace 池足够，而且能顺带验证接口鉴权与 Cookie 会话在真实浏览器外也成立。

    并发模型：用 Runspace 池起 N 个 worker，每个 worker 在 60 秒窗口内循环「发请求 → 记延迟」。
    所有延迟样本汇总后算分位数。不使用 Start-Job（进程级，开销会盖过被测接口的耗时）。

.PARAMETER BaseUrl
    被测服务地址，默认 http://localhost:8080

.PARAMETER Username
    登录用学号，默认 2023001（演示数据里的「小明」）

.PARAMETER Password
    登录密码，默认 Campus2026（见 DemoDataSeeder）

.PARAMETER DurationSeconds
    每档压测时长，默认 60 秒

.PARAMETER Levels
    并发档位，默认 10,50,100

.PARAMETER SkipWarmup
    跳过预热（不推荐：不预热时第一档会把 JIT 与连接池初始化的耗时算进 P99）

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File http/load-test.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File http/load-test.ps1 -DurationSeconds 15 -Levels 10,50
#>
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$Username = '2023001',
    [string]$Password = 'Campus2026',
    [int]$DurationSeconds = 60,
    [int[]]$Levels = @(10, 50, 100),
    [switch]$SkipWarmup
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http | Out-Null

# ---------------------------------------------------------------- 基础设施

function Get-CsrfToken {
    param([string]$Base, [Microsoft.PowerShell.Commands.WebRequestSession]$Session)
    # 先打一次 csrf 端点，让服务端下发 XSRF-TOKEN Cookie（双提交 Cookie 模式）
    Invoke-RestMethod -Uri "$Base/api/v1/auth/csrf" -WebSession $Session -Method Get | Out-Null
    $cookie = $Session.Cookies.GetCookies($Base)['XSRF-TOKEN']
    if (-not $cookie) { throw '未能取得 XSRF-TOKEN，CSRF 保护可能未按预期工作' }
    return [System.Uri]::UnescapeDataString($cookie.Value)
}

function Connect-Session {
    <#
      登录并返回一个可复用的 WebRequestSession。
      用 WebRequestSession 而不是手工拼 Cookie 头：服务端在登录成功后会轮换会话，
      手工拼的旧 Cookie 会在压测中途失效，表现为一片 401 而不是真实性能。
    #>
    param([string]$Base, [string]$User, [string]$Pass)

    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $token = Get-CsrfToken -Base $Base -Session $session
    $body = @{ username = $User; password = $Pass } | ConvertTo-Json -Compress
    Invoke-RestMethod -Uri "$Base/api/v1/auth/login" -WebSession $session -Method Post `
        -ContentType 'application/json' -Body $body -Headers @{ 'X-XSRF-TOKEN' = $token } | Out-Null
    return $session
}

function Get-MetricByLabel {
    <#
      从 Prometheus 端点按「指标名 + result 标签」求和。抓不到返回 $null——
      指标缺失不应该让压测脚本崩掉，报告里会把它标成「未取得」。
    #>
    param([string]$Base, [string]$MetricName, [string]$Result)

    try {
        $text = (Invoke-WebRequest -Uri "$Base/actuator/prometheus" -UseBasicParsing -TimeoutSec 5).Content
    } catch {
        return $null
    }

    $pattern = '^\s*' + [regex]::Escape($MetricName) + '\{[^}]*result="' + [regex]::Escape($Result) + '"[^}]*\}\s+([0-9.eE+-]+)'
    $total = 0.0
    $found = $false
    foreach ($line in ($text -split "`n")) {
        if ($line -match $pattern) {
            $total += [double]$Matches[1]
            $found = $true
        }
    }
    if ($found) { return $total } else { return $null }
}

function Get-CacheStats {
    <#
      命中率证据。co_qa_list_cache_total 带 result=hit/miss/error 标签，
      这里按标签分别求和后算出命中率。返回 $null 表示指标不可用（服务未起或端点未暴露）。
    #>
    param([string]$Base)

    $hit = Get-MetricByLabel -Base $Base -MetricName 'co_qa_list_cache_total' -Result 'hit'
    $miss = Get-MetricByLabel -Base $Base -MetricName 'co_qa_list_cache_total' -Result 'miss'
    $error = Get-MetricByLabel -Base $Base -MetricName 'co_qa_list_cache_total' -Result 'error'

    if ($null -eq $hit -and $null -eq $miss) { return $null }

    $hitValue = if ($null -eq $hit) { 0.0 } else { $hit }
    $missValue = if ($null -eq $miss) { 0.0 } else { $miss }
    $errorValue = if ($null -eq $error) { 0.0 } else { $error }
    $total = $hitValue + $missValue

    return [pscustomobject]@{
        Hit      = $hitValue
        Miss     = $missValue
        Error    = $errorValue
        HitRate  = if ($total -gt 0) { $hitValue / $total } else { $null }
    }
}

function Get-MetricByLabel {
    param([string]$Base, [string]$MetricName, [string]$Result)

    try {
        $text = (Invoke-WebRequest -Uri "$Base/actuator/prometheus" -UseBasicParsing -TimeoutSec 5).Content
    } catch {
        return $null
    }

    $pattern = '^\s*' + [regex]::Escape($MetricName) + '\{[^}]*result="' + [regex]::Escape($Result) + '"[^}]*\}\s+([0-9.eE+-]+)'
    $total = 0.0
    $found = $false
    foreach ($line in ($text -split "`n")) {
        if ($line -match $pattern) {
            $total += [double]$Matches[1]
            $found = $true
        }
    }
    if ($found) { return $total } else { return $null }
}

function Get-Percentile {
    param([double[]]$Sorted, [double]$P)
    if ($Sorted.Count -eq 0) { return 0 }
    if ($Sorted.Count -eq 1) { return $Sorted[0] }
    # 最近秩法（nearest-rank）：小样本下比线性插值更贴近「用户实际遇到的那个慢请求」
    $rank = [math]::Ceiling($P / 100.0 * $Sorted.Count) - 1
    $index = [math]::Max(0, [math]::Min($rank, $Sorted.Count - 1))
    return $Sorted[$index]
}

# ---------------------------------------------------------------- 压测核心

function Invoke-LoadLevel {
    <#
      单档压测：起 $Concurrency 个 Runspace，各自在 $Duration 秒内循环请求。

      每个 worker 只把自己成功请求的延迟（毫秒）与错误数写回一个同步集合。
      故意不记录每次请求的时间戳——100 并发 × 60 秒会有几十万条，收集本身就会拖慢压测。
      QPS 由「总成功请求数 / 实际墙钟时长」算出，比 worker 自报更准。
    #>
    param(
        [string]$Base,
        [int]$Concurrency,
        [int]$Duration,
        [string]$User,
        [string]$Pass
    )

    $target = "$Base/api/v1/questions?page=1&size=20"
    $latencies = [System.Collections.Concurrent.ConcurrentBag[double]]::new()
    $failures = [System.Collections.Concurrent.ConcurrentBag[string]]::new()

    $workerScript = {
        param($Url, $Base, $User, $Pass, $Deadline, $Latencies, $Failures)

        Add-Type -AssemblyName System.Net.Http | Out-Null

        # 每个 worker 独立会话：共享会话会让服务端在同一个 session 上串行化写操作，
        # 压出来的延迟反映的是锁竞争而不是接口本身。
        try {
            $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
            Invoke-RestMethod -Uri "$Base/api/v1/auth/csrf" -WebSession $session -Method Get -TimeoutSec 10 | Out-Null
            $cookie = $session.Cookies.GetCookies($Base)['XSRF-TOKEN']
            $token = [System.Uri]::UnescapeDataString($cookie.Value)
            $body = @{ username = $User; password = $Pass } | ConvertTo-Json -Compress
            Invoke-RestMethod -Uri "$Base/api/v1/auth/login" -WebSession $session -Method Post `
                -ContentType 'application/json' -Body $body -Headers @{ 'X-XSRF-TOKEN' = $token } -TimeoutSec 10 | Out-Null
        } catch {
            $Failures.Add("login: $($_.Exception.Message)")
            return
        }

        $clock = [System.Diagnostics.Stopwatch]::StartNew()
        while ([DateTime]::UtcNow -lt $Deadline) {
            $sw = [System.Diagnostics.Stopwatch]::StartNew()
            try {
                $resp = Invoke-WebRequest -Uri $Url -WebSession $session -UseBasicParsing -TimeoutSec 15
                $sw.Stop()
                if ($resp.StatusCode -eq 200) {
                    $Latencies.Add($sw.Elapsed.TotalMilliseconds)
                } else {
                    $Failures.Add("status $($resp.StatusCode)")
                }
            } catch {
                $sw.Stop()
                $Failures.Add($_.Exception.Message)
            }
        }
    }

    $deadline = [DateTime]::UtcNow.AddSeconds($Duration)
    $pool = [runspacefactory]::CreateRunspacePool(1, $Concurrency)
    $pool.Open()

    $handles = @()
    for ($i = 0; $i -lt $Concurrency; $i++) {
        $ps = [powershell]::Create()
        $ps.RunspacePool = $pool
        $ps.AddScript($workerScript) | Out-Null
        $ps.AddArgument($target) | Out-Null
        $ps.AddArgument($Base) | Out-Null
        $ps.AddArgument($User) | Out-Null
        $ps.AddArgument($Pass) | Out-Null
        $ps.AddArgument($deadline) | Out-Null
        $ps.AddArgument($latencies) | Out-Null
        $ps.AddArgument($failures) | Out-Null
        $handles += [pscustomobject]@{ PS = $ps; Handle = $ps.BeginInvoke() }
    }

    $wall = [System.Diagnostics.Stopwatch]::StartNew()
    foreach ($h in $handles) {
        $h.PS.EndInvoke($h.Handle) | Out-Null
        $h.PS.Dispose()
    }
    $wall.Stop()
    $pool.Close()
    $pool.Dispose()

    $samples = @($latencies.ToArray() | Sort-Object)
    $failureCount = $failures.Count
    $successCount = $samples.Count
    $attempted = $successCount + $failureCount
    $elapsed = [math]::Max($wall.Elapsed.TotalSeconds, 0.001)

    return [pscustomobject]@{
        Concurrency = $Concurrency
        Success     = $successCount
        Failed      = $failureCount
        ErrorRate   = if ($attempted -gt 0) { $failureCount / $attempted } else { 0 }
        Qps         = $successCount / $elapsed
        P50         = Get-Percentile -Sorted $samples -P 50
        P95         = Get-Percentile -Sorted $samples -P 95
        P99         = Get-Percentile -Sorted $samples -P 99
        Min         = if ($samples.Count -gt 0) { $samples[0] } else { 0 }
        Max         = if ($samples.Count -gt 0) { $samples[-1] } else { 0 }
        Elapsed     = $elapsed
        SampleErrors = @($failures.ToArray() | Select-Object -First 3)
    }
}

# ---------------------------------------------------------------- 主流程

Write-Host "== 问题列表压测 ==" -ForegroundColor Cyan
Write-Host "目标    : $BaseUrl/api/v1/questions?page=1&size=20"
Write-Host "档位    : $($Levels -join ', ') 并发，每档 $DurationSeconds 秒"
Write-Host ""

Write-Host "健康检查..." -NoNewline
try {
    $health = Invoke-RestMethod -Uri "$BaseUrl/actuator/health/readiness" -TimeoutSec 5
    Write-Host " $($health.status)" -ForegroundColor Green
    if ($health.status -ne 'UP') { throw "服务未就绪：$($health.status)" }
} catch {
    Write-Host " 失败" -ForegroundColor Red
    throw "无法连接 $BaseUrl，请先启动后端（见 docs/交付记录 或 README 的启动步骤）：$($_.Exception.Message)"
}

Write-Host "登录预热..." -NoNewline
$null = Connect-Session -Base $BaseUrl -User $Username -Pass $Password
Write-Host " ok" -ForegroundColor Green

if (-not $SkipWarmup) {
    # 预热的作用是让 JIT、连接池、Redis 连接、列表缓存都到位。
    # 不做预热时第一档的 P99 会被「第一次编译这段代码」主导，报告就失真了。
    Write-Host "预热（2 秒）..." -NoNewline
    $warmDeadline = [DateTime]::UtcNow.AddSeconds(2)
    $warmSession = Connect-Session -Base $BaseUrl -User $Username -Pass $Password
    while ([DateTime]::UtcNow -lt $warmDeadline) {
        try {
            Invoke-WebRequest -Uri "$BaseUrl/api/v1/questions?page=1&size=20" -WebSession $warmSession -UseBasicParsing -TimeoutSec 10 | Out-Null
        } catch { }
    }
    Write-Host " ok" -ForegroundColor Green
}

$cacheBefore = Get-CacheStats -Base $BaseUrl
if ($cacheBefore) {
    Write-Host ("缓存（压测前）: hit={0} miss={1} error={2}" -f $cacheBefore.Hit, $cacheBefore.Miss, $cacheBefore.Error)
} else {
    Write-Host "缓存（压测前）: 指标不可用（/actuator/prometheus 未暴露 co_qa_list_cache_total）" -ForegroundColor Yellow
}
Write-Host ""

$results = @()
foreach ($level in $Levels) {
    Write-Host "--- 并发 $level ---" -ForegroundColor Cyan
    $r = Invoke-LoadLevel -Base $BaseUrl -Concurrency $level -Duration $DurationSeconds `
        -User $Username -Pass $Password
    $results += $r
    Write-Host ("  成功 {0} / 失败 {1}（错误率 {2:P2}）" -f $r.Success, $r.Failed, $r.ErrorRate)
    Write-Host ("  QPS {0:N1}   P50 {1:N1}ms   P95 {2:N1}ms   P99 {3:N1}ms   max {4:N1}ms" -f `
        $r.Qps, $r.P50, $r.P95, $r.P99, $r.Max)
    if ($r.SampleErrors.Count -gt 0) {
        Write-Host ("  错误样例: " + ($r.SampleErrors -join ' | ')) -ForegroundColor Yellow
    }
    Write-Host ""
}

$cacheAfter = Get-CacheStats -Base $BaseUrl
if ($cacheBefore -and $cacheAfter) {
    $deltaHit = $cacheAfter.Hit - $cacheBefore.Hit
    $deltaMiss = $cacheAfter.Miss - $cacheBefore.Miss
    $deltaTotal = $deltaHit + $deltaMiss
    $deltaRate = if ($deltaTotal -gt 0) { $deltaHit / $deltaTotal } else { $null }

    Write-Host "== 缓存命中（压测期间增量）==" -ForegroundColor Cyan
    Write-Host ("  hit +{0}   miss +{1}   error +{2}" -f $deltaHit, $deltaMiss, ($cacheAfter.Error - $cacheBefore.Error))
    if ($null -ne $deltaRate) {
        Write-Host ("  命中率 {0:P2}" -f $deltaRate) -ForegroundColor Green
    }
    Write-Host ""
    $cacheDelta = [pscustomobject]@{
        Hit     = $deltaHit
        Miss    = $deltaMiss
        Error   = $cacheAfter.Error - $cacheBefore.Error
        HitRate = $deltaRate
    }
} else {
    $cacheDelta = $null
}

Write-Host "== 汇总 ==" -ForegroundColor Cyan
$results | Format-Table Concurrency, Success, Failed,
    @{ N = '错误率'; E = { '{0:P2}' -f $_.ErrorRate } },
    @{ N = 'QPS'; E = { '{0:N1}' -f $_.Qps } },
    @{ N = 'P50(ms)'; E = { '{0:N1}' -f $_.P50 } },
    @{ N = 'P95(ms)'; E = { '{0:N1}' -f $_.P95 } },
    @{ N = 'P99(ms)'; E = { '{0:N1}' -f $_.P99 } },
    @{ N = 'Max(ms)'; E = { '{0:N1}' -f $_.Max } } -AutoSize | Out-String | Write-Host

# 机器可读的产物，方便直接贴进 docs/reports/load-test.md
$stamp = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss')
$report = [pscustomobject]@{
    GeneratedAt = $stamp
    BaseUrl     = $BaseUrl
    Duration    = $DurationSeconds
    Levels      = $results
    Cache       = $cacheDelta
}
$outFile = Join-Path $PSScriptRoot 'load-test-result.json'
$report | ConvertTo-Json -Depth 5 | Set-Content -Path $outFile -Encoding UTF8
Write-Host "结果已写入 $outFile" -ForegroundColor Green
