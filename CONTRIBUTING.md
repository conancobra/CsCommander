# Contributing

Read [AGENTS.md](AGENTS.md) and [docs/TECHNICAL.md](docs/TECHNICAL.md) before
changing architecture or behaviour.

- Build and test with `mvn --batch-mode clean verify`.
- Keep file-system operations behind testable service classes as the project
  grows.
- Never commit credentials, private paths, or user files.
- Add tests for destructive operations and path edge cases.
- Keep provider-specific behavior behind the common file-provider abstraction
  planned for Phase 5.
- Keep user-visible strings in English. The column header is `Ext`.
- F4 must never execute `.bat`, `.cmd`, `.exe`, `.com`, or `.lnk` files. Text
  files are opened in a plain editor.
- Preserve archive path-traversal and Zip-Slip checks.
- Do not copy proprietary source code or assets from the reference
  application.
- `CsCommanderPortable/` and `CsCommanderPortable.zip` are generated artifacts
  and must not be committed.
- Update `docs/TECHNICAL.md` when commands, architecture, or security-relevant
  behaviour changes.
