## CI pipeline

This project includes an opt-in GitHub Actions workflow at `.github/workflows/ci.yml`. It runs the
recorded build and test commands for the `${build.system}` build system on every push to `main` and
on pull requests. The workflow is plain repository content — ForgeX never calls CI provider APIs.
