# Python CRUD Scaffolding provider

Implements the `crud-scaffolding` capability for the Python project family
(`python-pytest-service` template): per table in the project spec's `scaffolding.tables`
metadata, it generates a dataclass model, an in-memory repository, a validating service and a
pytest suite under `src/crud/` / `tests/crud/`, plus a barrel package `src/crud/__init__.py`.
Column types come from the Python family's `scaffoldingTypes` mapping in the compatibility catalog.

Needs the `source` and `documentation` slots of the `python-pytest-service` template.
