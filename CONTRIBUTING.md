# Contributing to JORDAN HUD

Thanks for your interest! This is an open project and contributions are welcome.

## Ground rules
- By contributing, you agree your contributions are licensed under the
  project’s **GPL‑3.0** license.
- Keep the **name and branding** as described in [`TRADEMARK.md`](TRADEMARK.md).
  Build features, not rebrands of the original.
- Be respectful in issues and pull requests.

## How to contribute
1. **Open an issue first** for anything non-trivial (a bug, or a feature idea) so
   we can agree on the approach before code is written.
2. Fork the repo and create a branch: `git checkout -b feature/my-change`.
3. Keep changes focused and the existing style:
   - Kotlin, 4-space indent, descriptive names.
   - Comments in **English**.
   - No new third-party dependencies without discussion — a big part of this
     project is staying lean (Canvas only, no heavy libraries).
4. Make sure it builds: `./gradlew assembleDebug`.
5. Open a pull request describing **what** changed and **why**.

## Good first contributions
- New HUD themes / accent palettes.
- An in-app settings screen.
- Accessibility and performance improvements.
- Bug fixes with a clear reproduction.

## Reporting bugs
Include your device model, Android version, steps to reproduce, and what you
expected vs. what happened. Screenshots help.
