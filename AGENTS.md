# AGENTS.md

Authority for agents and contributors working in this repository. Keep it short; details live in the linked docs.

## Authority order

1. Explicit instruction from the maintainer (`waydefu`) in the current task
2. This file
3. [docs/SPEC.md](docs/SPEC.md) (product decisions) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (structure)
4. Code and tests

When a change contradicts SPEC.md, stop and ask; do not silently change the product.

## Rules

- All work goes through a pull request into `main`. No force-push, no direct push after bootstrap.
- One writer per branch/worktree. Do not edit files owned by another in-flight branch.
- A PR states what was verified and how (exact commands, results). Unverified items are listed, not implied.
- Never commit secrets: signing keystores, `local.properties`, cookies, tokens. Release signing keys stay outside the repo.
- No telemetry, analytics or remote crash reporting. Debug data stays on the device unless the user exports it (see SPEC.md §Privacy).
- Do not add code that circumvents DRM. Site extraction is delegated to yt-dlp; do not vendor site-specific extractors.
- Logs must redact cookies, auth headers and full media URLs (keep host only).
- Pin GitHub Actions by commit SHA. Workflows get `contents: read` unless a job needs more, and say why.

## Module rules (docs/ARCHITECTURE.md §2, §8; enforced by `scripts/check_module_deps.py`)

- Read `:core` and the module you are changing; if you must touch a third module, say why in the PR.
- `:feature-*` modules depend only on `:core` and `:ui`: never on each other, `:data`, `:download` or `:engine-ytdlp`.
- `youtubedl-android` types appear only in `:engine-ytdlp`, and never in its `public` signatures.
- Public types in `:core` are add-only; renaming or removing one needs an issue first.
- A new `FailureKind` ships with its user-facing text and a `YtDlpErrorMapper` sample test in the same PR.
- A new library, permission or `exported` component updates `docs/DEPENDENCIES.md` or the `governance/` allow list in the same PR, and the PR title says so.
- Rule logic (ordering, naming, state, redaction) changes come with JVM tests. Device-only checks list which `docs/DEVICE_CHECKLIST.md` items were run and their results.
- Every logged string goes through `Redactor`; never write URLs or headers with `android.util.Log`.
- Build locally with `./gradlew` through the `f8-heavy` queue on the maintainer's aarch64 host; see `.claude/skills/nyxel-build/SKILL.md`.

## Map

| Task | Start here | Check |
|---|---|---|
| Picking up work | HANDOFF.md | update it before ending a session |
| Product behavior, UI decisions | docs/SPEC.md | maintainer review |
| Code structure, modules | docs/ARCHITECTURE.md, governance/module-deps.json | CI `final-gate` |
| Libraries | gradle/libs.versions.toml, docs/DEPENDENCIES.md | CI `final-gate` |
| Issue labels | governance/labels.json | CI `final-gate` |
| CI / gates | .github/workflows/ci.yml | review gate changes separately |
| Security reports | SECURITY.md | private advisory only |
