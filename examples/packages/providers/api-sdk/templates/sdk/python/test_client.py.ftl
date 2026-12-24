<#macro pyZero column><#if column.sqlType == "BOOLEAN">False<#elseif column.sqlType == "INTEGER" || column.sqlType == "BIGINT">0<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>0.0<#else>''</#if></#macro>
import pytest

from forgex_client import ApiError, ForgeXClient


def test_lists_and_deletes_with_stub_transport() -> None:
    calls: list[tuple[str, str]] = []

    def transport(method: str, url: str, body: object, headers: dict[str, str]) -> tuple[int, object]:
        calls.append((method, url))
        if method == "DELETE":
            return 204, None
        return 200, []

    client = ForgeXClient("http://localhost:8080/", transport=transport)
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
    assert client.list_${table.tableName}() == []
    client.delete_${table.tableName}(<@pyZero primaryKey/>)
    assert ("GET", "http://localhost:8080/api/${table.tableName}s") in calls
    assert ("DELETE", "http://localhost:8080/api/${table.tableName}s/" + str(<@pyZero primaryKey/>)) in calls
</#list>


def test_raises_api_error_for_non_success_status() -> None:
    client = ForgeXClient(
        "http://localhost:8080",
        transport=lambda method, url, body, headers: (404, None),
    )
<#if scaffolding?has_content>
<#assign firstTable = scaffolding?first>
    with pytest.raises(ApiError) as error:
        client.list_${firstTable.tableName}()
    assert error.value.status == 404
</#if>
