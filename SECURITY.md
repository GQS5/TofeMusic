# Security Policy

## Supported Versions

TofeMusic is pre-1.0. Only the latest release receives security fixes.

| Version | Supported |
| --- | --- |
| v0.2.x | ✅ Latest release |
| v0.1.x | ❌ Not supported |
| v0.0.x / snapshots | ❌ Not supported |

When v1.0.0 is released, this table will be updated with the maintained
support window.

## Security considerations for this project

TofeMusic parses **untrusted song files** (downloaded `.nbs` files) on the
server. A crafted file is a potential denial-of-service or memory-exhaustion
vector. The parser is hardened with bounded limits
(`ParserLimits` — file size, note count, layer count, tick count) and rejects
files that exceed them. Treat any file you did not create yourself as
untrusted.

## Reporting a vulnerability

Please **do not open a public issue** for security problems. Report privately:

- **GitHub:** use the repository's "Report a vulnerability" private advisory
  flow (Security tab → Report a vulnerability), if the repository is hosted on
  GitHub.
- **Email:** `security@tofemusic.example` (placeholder — replace with the real
  address once published).

### What to include

- Affected version(s) and platform (Paper/Folia, Minecraft version, Java version).
- A description of the vulnerability and its impact.
- A minimal reproduction (sample file or steps), if available.
- Any suggested fix, if you have one.

### What happens next

1. We acknowledge your report within **72 hours**.
2. We triage, reproduce, and (if confirmed) fix it.
3. We coordinate a release and disclose the issue after the fix ships, crediting
   you unless you prefer to stay anonymous.

We ask that you allow us a reasonable disclosure window before going public.

## Reporting non-security bugs

Non-security issues belong in the issue tracker — see [SUPPORT.md](SUPPORT.md).
