<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredColumns = table.columns?filter(c -> !c.primaryKey && !c.nullable)>
<#assign nonNullableColumns = table.columns?filter(c -> !c.nullable)>
<#macro sample column><#if column.javaType == "str">'sample-${column.name}'<#elseif column.javaType == "int">1<#elseif column.javaType == "float">1.0<#elseif column.javaType == "bool">True<#else>None</#if></#macro>
<#if requiredColumns?has_content>
import pytest
</#if>

from crud.${table.tableName} import ${table.className}, ${table.className}Service


def test_create_update_and_delete_${table.tableName}() -> None:
    service = ${table.className}Service()
    record = ${table.className}(
<#list nonNullableColumns as column>
        ${column.name}=<@sample column/>,
</#list>
    )

    created = service.create(record)
    assert created.${primaryKey.name} == <#if primaryKey.javaType == "str">'1'<#else>1</#if>
    assert service.list() == [created]
    assert service.get(str(created.${primaryKey.name})) is created

    replacement = ${table.className}(
<#list nonNullableColumns as column>
        ${column.name}=<@sample column/>,
</#list>
    )
    updated = service.update(str(created.${primaryKey.name}), replacement)
    assert updated.${primaryKey.name} == created.${primaryKey.name}
    assert service.get(str(created.${primaryKey.name})) is replacement

    assert service.delete(str(created.${primaryKey.name})) is True
    assert service.list() == []
<#if requiredColumns?has_content>

def test_rejects_${table.tableName}_records_missing_required_columns() -> None:
    service = ${table.className}Service()
    record = ${table.className}(
        ${primaryKey.name}=<@sample primaryKey/>,
<#list requiredColumns as column>
        ${column.name}=None,
</#list>
    )
    with pytest.raises(ValueError):
        service.create(record)
</#if>
