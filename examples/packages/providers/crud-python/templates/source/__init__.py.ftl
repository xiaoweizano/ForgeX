"""CRUD modules generated from the project specification's scaffolding metadata."""
<#list scaffolding as table>
from .${table.tableName} import ${table.className}, ${table.className}Repository, ${table.className}Service
</#list>

__all__ = [
<#list scaffolding as table>
    '${table.className}',
    '${table.className}Repository',
    '${table.className}Service',
</#list>
]
