# Security and maintenance

Report a security issue privately using GitHub's **Report a vulnerability**
option if available. Otherwise contact the maintainer through a private channel
listed on the maintainer's GitHub profile to arrange disclosure. Do not put
secrets, production logs, personal data or exploit details in public issues.

Include the CoreUI version, Android version, affected API, a minimal reproducer
using synthetic data and the observed impact. Maintainers should reproduce on
the latest release, assess affected versions, prepare regression tests and
publish a fixed version and advisory together. Revoke exposed credentials
through the issuing service immediately.

The latest stable release is the primary target for fixes. Older releases are
assessed case by case. Snapshots are for evaluation. This project makes no
contractual response-time or backport commitment.

The stock error mapper does not forward arbitrary messages. Host-supplied
mappers, route arguments, retry closures and extras remain the host's data
boundary. Keep credentials and personal information out of those values.
