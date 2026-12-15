# Repository guidance

- Keep the app fully functional offline. The only approved network exception is optional Google Sheets sync via Google OAuth and file selection, off by default. Never add analytics, ads, other cloud services or mandatory accounts.
- Persist business data in Room; preserve immutable snapshots in historical records.
- Keep calculations, export, and backup logic independently unit-testable.
- User-visible text is Simplified Chinese unless a standard technical label is clearer.
- Run data validators, unit tests, lint, and debug assembly before declaring completion.
