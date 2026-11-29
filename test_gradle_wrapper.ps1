# Run on Windows with JAVA_HOME configured for this project.
# Exercises the real wrapper: successful Gradle execution must return 0,
# while a rejected task must still return a failure to callers/CI.
$ErrorActionPreference = 'Stop'
$wrapper = Join-Path $PSScriptRoot 'gradlew.bat'
$checks = @(
    @{ Name = 'successful invocation'; Arguments = @('--version'); ExpectSuccess = $true },
    @{ Name = 'invalid task'; Arguments = @('__wrapper_regression_missing_task__', '--offline', '--console=plain'); ExpectSuccess = $false }
)
$failures = @()
Push-Location $PSScriptRoot
try {
    foreach ($check in $checks) {
        $arguments = $check.Arguments
        # Windows PowerShell wraps native stderr as ErrorRecord, even for JVM startup notices.
        $ErrorActionPreference = 'Continue'
        try {
            $output = & $wrapper @arguments 2>&1
            $wrapperExit = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = 'Stop'
        }
        if (($wrapperExit -eq 0) -ne $check.ExpectSuccess) {
            $failures += "$($check.Name): unexpected exit code $wrapperExit"
            Write-Output $output
        } else {
            Write-Output "PASS: $($check.Name), exit code $wrapperExit"
        }
    }
} finally {
    Pop-Location
}
if ($failures.Count -gt 0) { throw ($failures -join [Environment]::NewLine) }
