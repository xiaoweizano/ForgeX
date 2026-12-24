# Go CRUD Scaffolding provider

Implements the `crud-scaffolding` capability for the Go family (`go-http-service` template): per
table in the project spec's `scaffolding.tables` metadata, it generates a typed struct, an
in-memory repository, a validating service and a `go test` suite under `cmd/service/crud/`.
Column types come from the Go family's `scaffoldingTypes` mapping in the compatibility catalog;
required string columns are validated in the service.

Needs the `documentation` slot of the `go-http-service` template. The Go family is `declared` — its
output is verified with `gofmt -e` and content assertions while the local Go toolchain cannot
compile its own standard library.