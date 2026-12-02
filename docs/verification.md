# Verification record

Verified locally on 2 December 2026 on Windows, using Java 21 / Maven 3.9.11 or Python 3.12 as applicable.

- `mvn verify`: **4 tests passed**, no skipped tests.
- Started the real application process(es), waited for HTTP health, and ran the repository's `scripts/demo.py`: **passed**.
- API documentation was fetched from the running service.
- YAML and JSON configuration files parsed successfully.

Live demo output:

```text
PASS: capacity, waiting list, duplicate request and cancellation promotion
```

Docker is unavailable in the local authoring environment. GitHub Actions is configured to build the container, start the Compose stack and run the same demo; its actual result appears on the repository's Actions page. Oracle runtime execution was not performed locally. AWS templates/workflows are supplied but have not been deployed to an AWS account. Do not describe those paths as deployed or Oracle-tested until you have run them.
