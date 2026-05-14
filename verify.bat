@echo off
echo KORTEX STRUCTURAL TEST RUNNER
echo ===================================

setlocal enabledelayedexpansion
set "PASS=0"
set "FAIL=0"

REM --- 1. Check key Kotlin files exist ---
echo.
echo [STRUCTURE TESTS]

for %%F in (
    "kortex-core\src\main\kotlin\io\kortex\chain\Chain.kt"
    "kortex-core\src\main\kotlin\io\kortex\chain\RetryDecorator.kt"
    "kortex-core\src\main\kotlin\io\kortex\chain\FallbackChain.kt"
    "kortex-core\src\main\kotlin\io\kortex\error\KortexError.kt"
    "kortex-core\src\main\kotlin\io\kortex\memory\TokenWindowMemory.kt"
    "kortex-core\src\main\kotlin\io\kortex\memory\EntityMemory.kt"
    "kortex-core\src\main\kotlin\io\kortex\observability\EventListener.kt"
    "kortex-core\src\main\kotlin\io\kortex\graph\GraphChain.kt"
    "kortex-core\src\main\kotlin\io\kortex\prompt\TemplateEngine.kt"
    "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\MultiQueryVectorStore.kt"
    "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\ParentChildVectorStore.kt"
    "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\Reranker.kt"
) do (
    if exist %%~F (
        echo   [PASS] Found: %%~F
        set /a PASS+=1
    ) else (
        echo   [FAIL] Missing: %%~F
        set /a FAIL+=1
    )
)

REM --- 2. Check key patterns in source ---
echo.
echo [PATTERN CHECKS]

findstr /M "interface TypedChain" "kortex-core\src\main\kotlin\io\kortex\chain\Chain.kt" >nul && (echo   [PASS] TypedChain interface) || (echo   [FAIL] Missing TypedChain & set /a FAIL+=1)
findstr /M "sealed class KortexError" "kortex-core\src\main\kotlin\io\kortex\error\KortexError.kt" >nul && (echo   [PASS] KortexError sealed class) || (echo   [FAIL] Missing KortexError & set /a FAIL+=1)
findstr /M "class TokenWindowMemory" "kortex-core\src\main\kotlin\io\kortex\memory\TokenWindowMemory.kt" >nul && (echo   [PASS] TokenWindowMemory) || (echo   [FAIL] Missing TokenWindowMemory & set /a FAIL+=1)
findstr /M "class GraphChain" "kortex-core\src\main\kotlin\io\kortex\graph\GraphChain.kt" >nul && (echo   [PASS] GraphChain) || (echo   [FAIL] Missing GraphChain & set /a FAIL+=1)
findstr /M "class MultiQueryVectorStore" "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\MultiQueryVectorStore.kt" >nul && (echo   [PASS] MultiQueryVectorStore) || (echo   [FAIL] Missing MultiQueryVectorStore & set /a FAIL+=1)
findstr /M "class ParentChildVectorStore" "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\ParentChildVectorStore.kt" >nul && (echo   [PASS] ParentChildVectorStore) || (echo   [FAIL] Missing ParentChildVectorStore & set /a FAIL+=1)
findstr /M "interface Reranker" "kortex-rag\src\main\kotlin\io\kortex\rag\vectorstore\Reranker.kt" >nul && (echo   [PASS] Reranker interface) || (echo   [FAIL] Missing Reranker & set /a FAIL+=1)
findstr /M "interface TemplateEngine" "kortex-core\src\main\kotlin\io\kortex\prompt\TemplateEngine.kt" >nul && (echo   [PASS] TemplateEngine) || (echo   [FAIL] Missing TemplateEngine & set /a FAIL+=1)

REM --- 3. Check test files ---
echo.
echo [TEST FILES]

for %%T in (
    "kortex-core\src\test\kotlin\io\kortex\KortexTestSuite.kt"
    "kortex-core\src\test\kotlin\io\kortex\MainTestRunner.kt"
) do (
    if exist %%~T (
        echo   [PASS] Test file: %%~T
        set /a PASS+=1
    ) else (
        echo   [FAIL] Missing test: %%~T
        set /a FAIL+=1
    )
)

REM --- 4. Check build scripts ---
echo.
echo [BUILD SCRIPTS]

findstr /M "maven-publish" "publish.gradle.kts" >nul && (echo   [PASS] Maven publish setup) || (echo   [FAIL] Missing maven-publish & set /a FAIL+=1)
findstr /M "libraryVersion" "build.gradle.kts" >nul && (echo   [PASS] Version management) || (echo   [FAIL] Missing version mgmt & set /a FAIL+=1)
findstr /M "withJavadocJar" "kortex-core\build.gradle.kts" >nul && (echo   [PASS] Javadoc packaging) || (echo   [FAIL] Missing javadoc & set /a FAIL+=1)

REM --- 5. Check docs ---
echo.
echo [DOCUMENTATION]

for %%D in (README.md USAGE.md TESTING.md OPEN_SOURCE_GUIDE.md CHANGELOG.md LICENSE) do (
    if exist %%D (
        echo   [PASS] Doc: %%D
        set /a PASS+=1
    ) else (
        echo   [FAIL] Missing doc: %%D
        set /a FAIL+=1
    )
)

REM --- 6. Count code ---
echo.
echo [PROJECT STATS]
for /f %%A in ('dir /s /b kortex-core\ kortex-rag\ kortex-agents\ kortex-compose\ kortex-providers\ kortex-local\ *.kt 2^>nul ^| find /c /v "" ') do set "KOTLIN_FILES=%%A"
for /f %%A in ('findstr /R /N "^" kortex-core\src\main\kotlin\io\kortex\*.kt 2^>nul ^| find /c /v "" ') do set "KOTLIN_LINES=%%A"
echo   Kotlin source files: %KOTLIN_FILES%
echo   Approx lines of code: %KOTLIN_LINES%

REM --- Total ---
echo.
echo ===================================
echo RESULTS: %PASS% passed, %FAIL% failed
echo ===================================

if %FAIL% gtr 0 (
    echo.
    echo FAILED: %FAIL% test(s) failed.
    exit /b 1
) else (
    echo.
    echo ALL STRUCTURAL CHECKS PASSED.
    echo Ready for compiler tests.
    exit /b 0
)
