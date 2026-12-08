# Example: Spring Boot JPA template

A reference template demonstrating ORM and database as **template-provided capabilities**
(`orm`, `database`) backed by Spring Data JPA and embedded H2 for development. A production
database provider (MySQL/PostgreSQL) contributes the driver and configuration through the
`dependencies` and `application-config` slots without the template hard-coding a vendor.

This package is exercised by the compiler/generator conformance tests and is not yet an officially
published catalog template.
