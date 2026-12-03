# Public repository preparation

Run `python3 scripts/export_public_source.py` to create `dist/public-source`.
The exporter includes non-ignored source files, checks common credential patterns,
and excludes Git history, models, editor settings, local configuration and build output.
It refuses to overwrite an existing export. Review the files before publishing.

Start the new repository from that directory:

```bash
cd dist/public-source
git init -b main
git add .
git commit -m "Initial public source snapshot"
```

Create an empty repository on GitHub and add its remote there. Do not push the
original history: ignore rules do not remove previously committed files.
The export checks the current snapshot, not historical commits.

Downloaded models remain in the original workspace. Review their licenses
separately before redistribution. Revoke any previously exposed credentials.

The MIT license covers original project source. Third-party dependencies and
separately downloaded model assets retain their own terms.
