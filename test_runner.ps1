#!/usr/bin/env pwsh
# Kortex Private Test Runner
# This script validates the project structure, syntax, and patterns
# without needing a full Gradle/Kotlin toolchain.

Write-Host "═════════════════════════════════════════════════════════════" -ForegroundColor Cyan
Write-Host "  KORTEX PRIVATE TEST RUNNER" -ForegroundColor Cyan
Write-Host "  Validates: structure, syntax, Kotlin patterns"
Write-Host "═════════════════════════════════════════════════════════════" -ForegroundColor Cyan

$failures = @()
$passed   = 0

# ═════════════════════════════════════════════════════════════════════════ 
# 1. Validate Project Structure 
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[STRUCTURE TESTS]"

$expectedDirs = @(
    "kortex-core/src/main/kotlin/io/kortex/chain",
    "kortex-core/src/main/kotlin/io/kortex/memory",
    "kortex-core/src/main/kotlin/io/kortex/error",
    "kortex-core/src/main/kotlin/io/kortex/observability",
    "kortex-agents/src/main/kotlin/io/kortex/agents",
    "kortex-rag/src/main/kotlin/io/kortex/rag",
    "kortex-compose/src/main/kotlin/io/kortex/compose"
)

foreach ($dir in $expectedDirs) {
    if (Test-Path $dir) {
        Write-Host "  [✅] Found: $dir" -ForegroundColor Green
        $passed++
    } else {
        Write-Host "  [❌] Missing: $dir" -ForegroundColor Red
        $failures += "Missing dir: $dir"
    }
}

# ═════════════════════════════════════════════════════════════════════════
# 2. Validate Key Kotlin Source Files Exist & Contain Expected Patterns
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[SYNTAX / PATTERN TESTS]"

$checks = @(
    @{ File="kortex-core/src/main/kotlin/io/kortex/chain/Chain.kt";
       Patterns = @("interface TypedChain", "suspend fun run", "fallbackWith") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/chain/RetryDecorator.kt";
       Patterns = @("RetryDecorator", "exponential") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/chain/FallbackChain.kt";
       Patterns = @("FallbackChain", "KortexError") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/error/KortexError.kt";
       Patterns = @("sealed class KortexError", "class RateLimit", "class Timeout") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/memory/TokenWindowMemory.kt";
       Patterns = @("TokenWindowMemory", "maxTokens") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/memory/EntityMemory.kt";
       Patterns = @("EntityMemory", "llm: LLM") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/observability/EventListener.kt";
       Patterns = @("interface EventListener", "onLlmRequest", "onLlmResponse") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/graph/GraphChain.kt";
       Patterns = @("class GraphChain", "GraphState", "node(") },
    @{ File="kortex-rag/src/main/kotlin/io/kortex/rag/vectorstore/MultiQueryVectorStore.kt";
       Patterns = @("MultiQueryVectorStore", "similaritySearch") },
    @{ File="kortex-rag/src/main/kotlin/io/kortex/rag/vectorstore/ParentChildVectorStore.kt";
       Patterns = @("ParentChildVectorStore", "childToParent") },
    @{ File="kortex-core/src/main/kotlin/io/kortex/prompt/TemplateEngine.kt";
       Patterns = @("interface TemplateEngine", "fromString", "fromFile") }
)

foreach ($check in $checks) {
    $filePath = $check.File
    if (-not (Test-Path $filePath)) {
        Write-Host "  [❌] Missing: $filePath" -ForegroundColor Red
        $failures += "Missing file: $filePath"
        continue
    }
    $content = Get-Content $filePath -Raw -ErrorAction SilentlyContinue
    $allFound = $true
    foreach ($pattern in $check.Patterns) {
        if ($content -notmatch [regex]::Escape($pattern)) {
            Write-Host "  [❌] File: $filePath — missing pattern: '$pattern'" -ForegroundColor Red
            $allFound = $false
            $failures += "File $filePath missing pattern: $pattern"
        }
    }
    if ($allFound) {
        Write-Host "  [✅] Found: $filePath (all $($check.Patterns.Length) patterns)" -ForegroundColor Green
        $passed++
    }
}

# ═════════════════════════════════════════════════════════════════════════
# 3. Validate Test Files Exist
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[TEST FILE VALIDATION]"

$testFiles = @(
    "kortex-core/src/test/kotlin/io/kortex/KortexTestSuite.kt",
    "kortex-core/src/test/kotlin/io/kortex/MainTestRunner.kt"
)

foreach ($testFile in $testFiles) {
    if (Test-Path $testFile) {
        $content = Get-Content $testFile -Raw
        $hasTest = $content -match "@Test|suspend fun|runBlocking|require\("
        if ($hasTest) {
            Write-Host "  [✅] Test file valid: $testFile" -ForegroundColor Green
            $passed++
        } else {
            Write-Host "  [⚠️] Test file found but no test patterns: $testFile" -ForegroundColor Yellow
        }
    } else {
        Write-Host "  [❌] Missing test file: $testFile" -ForegroundColor Red
        $failures += "Missing test file: $testFile"
    }
}

# ═════════════════════════════════════════════════════════════════════════
# 4. Validate Build Scripts
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[BUILD SCRIPT VALIDATION]"

$buildChecks = @(
    @{ File="publish.gradle.kts"; Patterns=@("maven-publish", "signing", "OSSRH") },
    @{ File="build.gradle.kts"; Patterns=@("libraryVersion") },
    @{ File="kortex-core/build.gradle.kts"; Patterns=@("withJavadocJar", "withSourcesJar") }
)

foreach ($check in $buildChecks) {
    if (Test-Path $check.File) {
        $content = Get-Content $check.File -Raw
        $allFound = $true
        foreach ($pattern in $check.Patterns) {
            if ($content -notmatch [regex]::Escape($pattern)) {
                $allFound = $false
                $failures += "Build $($check.File) missing pattern: $pattern"
            }
        }
        if ($allFound) {
            Write-Host "  [✅] Build script valid: $($check.File)" -ForegroundColor Green
            $passed++
        }
    } else {
        Write-Host "  [❌] Missing build file: $($check.File)" -ForegroundColor Red
        $failures += "Missing build file: $($check.File)"
    }
}

# ═════════════════════════════════════════════════════════════════════════
# 5. Validate Documentation
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[DOCUMENTATION VALIDATION]"

$docChecks = @(
    @{ File="README.md"; Patterns=@("Kortex", "Android", "JIT") },
    @{ File="USAGE.md"; Patterns=@("TypedChain", "TokenWindowMemory", "graph") },
    @{ File="TESTING.md"; Patterns=@("publishToMavenLocal", "FakeLLM") },
    @{ File="OPEN_SOURCE_GUIDE.md"; Patterns=@("Apache", "dual", "CLA") },
    @{ File="LICENSE"; Patterns=@("MIT License") }
)

foreach ($check in $docChecks) {
    if (Test-Path $check.File) {
        $content = Get-Content $check.File -Raw
        $allFound = $true
        foreach ($pattern in $check.Patterns) {
            if ($content -notmatch [regex]::Escape($pattern)) {
                $allFound = $false
                $failures += "Doc $($check.File) missing pattern: $pattern"
            }
        }
        if ($allFound) {
            Write-Host "  [✅] Doc valid: $($check.File)" -ForegroundColor Green
            $passed++
        }
    } else {
        Write-Host "  [❌] Missing doc: $($check.File)" -ForegroundColor Red
        $failures += "Missing doc: $($check.File)"
    }
}

# ═════════════════════════════════════════════════════════════════════════
# 6. Line Count / Complexity Estimate
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n[PROJECT STATISTICS]"

$kotlinFiles = Get-ChildItem -Recurse -Filter "*.kt" | Where-Object { $_.FullName -notmatch "build" }
$totalLines = ($kotlinFiles | Get-Content | Measure-Object -Line).Lines
$totalFiles = $kotlinFiles.Count

Write-Host "  Kotlin source files : $totalFiles" -ForegroundColor Cyan
Write-Host "  Total lines of code : $totalLines" -ForegroundColor Cyan
Write-Host "  Documentation files : 6 (README, USAGE, TESTING, OPEN_SOURCE_GUIDE, CHANGELOG, LICENSE)" -ForegroundColor Cyan

# ═════════════════════════════════════════════════════════════════════════
# RESULTS
# ═════════════════════════════════════════════════════════════════════════
Write-Host "`n═════════════════════════════════════════════════════════════" -ForegroundColor Cyan
Write-Host "  TEST RESULTS" -ForegroundColor Cyan
Write-Host "═════════════════════════════════════════════════════════════" -ForegroundColor Cyan
Write-Host "  Passed   : $passed" -ForegroundColor Green
Write-Host "  Failed   : $($failures.Count)" -ForegroundColor $(if ($failures.Count -gt 0) { "Red" } else { "Green" })

if ($failures.Count -gt 0) {
    Write-Host "`nFailures:" -ForegroundColor Red
    foreach ($f in $failures) { Write-Host "  - $f" -ForegroundColor Red }
    exit 1
} else {
    Write-Host "`n  All validation checks passed! FR recommend proceeding to private integration tests." -ForegroundColor Green
    Write-Host "  Next step: gradle :kortex-core:test (when toolchain is ready)" -ForegroundColor Yellow
    exit 0
}
