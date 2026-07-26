# Repository guidance

- This is a fully offline Android app. Never add `INTERNET` permission, remote APIs, analytics, ads, accounts, or cloud services.
- Persist business data in Room; preserve immutable snapshots in historical records.
- Keep calculations, export, and backup logic independently unit-testable.
- User-visible text is Simplified Chinese unless a standard technical label is clearer.
- Run data validators, unit tests, lint, and debug assembly before declaring completion.
