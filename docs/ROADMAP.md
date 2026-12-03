# Known limitations and roadmap

CI checks compilation and domain tests. It does not verify model inference or
device reliability. The app remains experimental.

Priority work:

- Verify model installation, inference, cancellation, and memory use on physical devices.
- Improve model-download progress, storage checks, and interrupted-install recovery.
- Evaluate photo retrieval with synthetic datasets and expected results.
- Test onboarding with denied, partial, and revoked permissions.
- Validate native libraries on 16 KB page-size devices.
- Replace embedded cloud credentials before distributing cloud-enabled builds.
- Validate billing entitlements against store configuration.

Accessibility fixes, search regression tests, and reproducible bug reports are
welcome. Include device and model details, but never personal phone content.

Agent-style multi-step tool use is a possible future direction, not a shipped feature.
