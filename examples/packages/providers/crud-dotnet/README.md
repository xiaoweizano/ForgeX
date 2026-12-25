# .NET CRUD Scaffolding provider

Implements the `crud-scaffolding` capability for the .NET family (`dotnet-web-api` template): per
table in the project spec's `scaffolding.tables` metadata, it generates `Crud/${className}.cs` with
a typed model class, an in-memory repository and a validating CRUD service. Column types come from
the .NET family's `scaffoldingTypes` mapping in the compatibility catalog; required string columns
are validated in the service.

Needs the `documentation` slot of the `dotnet-web-api` template.