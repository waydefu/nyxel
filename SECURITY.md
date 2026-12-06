# Security policy

## Reporting a vulnerability

Report privately through GitHub: **Security → Report a vulnerability** on this repository (private vulnerability reporting). Do not open a public issue, and do not post logs that contain cookies, account data or download URLs.

Please include the app version, Android version, device, and steps to reproduce. Expect an acknowledgement within 7 days.

## Scope

In scope:

- Leakage of stored login cookies or account data
- Code or file execution from untrusted input (shared links, web pages, downloaded files)
- Exported Android components that other apps can abuse
- Update or download integrity issues (tampered yt-dlp or app binaries)

Out of scope: vulnerabilities in upstream yt-dlp or ffmpeg themselves (report to those projects), and sites changing their formats.

## Supported versions

Only the latest release receives fixes.
