<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredColumns = table.columns?filter(c -> !c.primaryKey && !c.nullable)>
<#assign nonNullableColumns = table.columns?filter(c -> !c.nullable)>
<#assign optionalColumns = table.columns?filter(c -> c.nullable)>
from __future__ import annotations

from dataclasses import dataclass


@dataclass
class ${table.className}:
    """Domain model for the ${table.tableName} table (generated from scaffolding metadata)."""

<#list nonNullableColumns as column>
    ${column.name}: ${column.javaType}
</#list>
<#list optionalColumns as column>
    ${column.name}: ${column.javaType} | None = None
</#list>


class ${table.className}Repository:
    """In-memory repository for ${table.tableName} records keyed by ${primaryKey.name}."""

    def __init__(self) -> None:
        self._records: dict[str, ${table.className}] = {}
        self._next_sequence = 0

    def list(self) -> list[${table.className}]:
        return list(self._records.values())

    def find(self, record_id: str) -> ${table.className} | None:
        return self._records.get(record_id)

    def create(self, record: ${table.className}) -> ${table.className}:
        record.${primaryKey.name} = self._next_id()
        self._records[str(record.${primaryKey.name})] = record
        return record

    def update(self, record_id: str, record: ${table.className}) -> ${table.className} | None:
        existing = self._records.get(record_id)
        if existing is None:
            return None
        record.${primaryKey.name} = existing.${primaryKey.name}
        self._records[record_id] = record
        return record

    def delete(self, record_id: str) -> bool:
        return self._records.pop(record_id, None) is not None

    def _next_id(self) -> ${primaryKey.javaType}:
        self._next_sequence += 1
<#if primaryKey.javaType == "str">
        return str(self._next_sequence)
<#else>
        return self._next_sequence
</#if>


class ${table.className}Service:
    """CRUD service for ${table.tableName} records (generated from scaffolding metadata)."""

    def __init__(self, repository: ${table.className}Repository | None = None) -> None:
        self._repository = repository if repository is not None else ${table.className}Repository()

    def list(self) -> list[${table.className}]:
        return self._repository.list()

    def get(self, record_id: str) -> ${table.className}:
        record = self._repository.find(record_id)
        if record is None:
            raise KeyError('${table.className} not found: ' + record_id)
        return record

    def create(self, record: ${table.className}) -> ${table.className}:
        self._validate(record)
        return self._repository.create(record)

    def update(self, record_id: str, record: ${table.className}) -> ${table.className}:
        self._validate(record)
        updated = self._repository.update(record_id, record)
        if updated is None:
            raise KeyError('${table.className} not found: ' + record_id)
        return updated

    def delete(self, record_id: str) -> bool:
        return self._repository.delete(record_id)

    def _validate(self, record: ${table.className}) -> None:
<#if requiredColumns?has_content>
<#list requiredColumns as column>
<#if column.javaType == "str">
        if not isinstance(record.${column.name}, str) or not record.${column.name}.strip():
            raise ValueError('${table.className}.${column.name} is required')
<#else>
        if record.${column.name} is None:
            raise ValueError('${table.className}.${column.name} is required')
</#if>
</#list>
<#else>
        return None
</#if>
