-- CRUD scaffolding migration generated from the project specification's table metadata.
<#if scaffolding?has_content>
<#list scaffolding as table>
CREATE TABLE IF NOT EXISTS ${table.tableName} (
<#list table.columns as column>
    ${column.name} ${column.sqlType}<#if column.primaryKey> PRIMARY KEY</#if><#if !column.nullable && !column.primaryKey> NOT NULL</#if><#if column?has_next>,</#if>
</#list>
);
</#list>
<#else>
-- No scaffolding tables were provided in the spec.
</#if>
