# GitHub Actions CI Pipeline provider

Implements the `ci-pipeline` capability as opt-in repository content: contributes
`.github/workflows/ci.yml` (running the project family's recorded build and test commands) and a
README section. Works with every template that exposes the `ci` files slot (`targetRoot:
.github/workflows`) and a `documentation` slot. Nothing is uploaded or executed by the platform —
the workflow only runs when the generated repository is pushed to GitHub.
