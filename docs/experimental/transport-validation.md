# Native transport validation

Base checkpoint: native-persistent-session-working

## Results

- Multiple HTTPS destinations: passed
- Standard TLS certificate verification: passed
- Connection reuse: confirmed for all three destinations
- Sustained session: 199.20 seconds
- Sustained HTTPS requests: 12/12 successful
- Idle intervals: three intervals of 60 seconds
- Native static analysis: passed
- Native production source: unchanged

## Regression results

- Initial regression suite: 18/19 passed
- Concurrent bridge test: intermittent dial timeout
- Isolated retries: 3/3 passed
- Concurrent TLS connections during retries: 12/12

## Limitations

- Intermittent timeout root cause remains unknown.
- Android bridge diagnostics remain restricted to example.com.
- Network switching recovery is unverified.
- Application playback integration is unverified.

## Android network recovery

- Manual network interruption test: passed.
- Connectivity recovered without restarting the native session.
- Existing installed APK used without recompilation.
- Extended outages and Wi-Fi/mobile network switching remain unverified.
