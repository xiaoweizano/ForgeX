<#macro pyType column><#if column.sqlType == "BOOLEAN">bool<#elseif column.sqlType == "INTEGER" || column.sqlType == "BIGINT">int<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>float<#else>str</#if></#macro>
"""Typed client for the generated CRUD API (OpenAPI contract: ../../openapi.yaml)."""
from __future__ import annotations

from dataclasses import asdict, dataclass
import json
from typing import Any, Callable
import urllib.error
import urllib.request

Transport = Callable[[str, str, Any, dict[str, str]], tuple[int, Any]]


class ApiError(Exception):
    """Raised when the API answers with a non-2xx status."""

    def __init__(self, status: int, message: str) -> None:
        super().__init__(message)
        self.status = status


def default_transport(method: str, url: str, body: Any, headers: dict[str, str]) -> tuple[int, Any]:
    """Sends a request with the standard library and returns (status, parsed JSON)."""
    data = None if body is None else json.dumps(body).encode("utf-8")
    request_headers = {"Accept": "application/json", **headers}
    if data is not None:
        request_headers["Content-Type"] = "application/json"
    request = urllib.request.Request(url, data=data, headers=request_headers, method=method)
    try:
        with urllib.request.urlopen(request) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, None

<#list scaffolding as table>
@dataclass
class ${table.className}:
<#list table.columns?filter(c -> !c.nullable) as column>
    ${column.camelName}: <@pyType column/>
</#list>
<#list table.columns?filter(c -> c.nullable) as column>
    ${column.camelName}: <@pyType column/> | None = None
</#list>


</#list>
class ForgeXClient:
    """CRUD client for the generated API; pass a custom transport for testing."""

    def __init__(
        self,
        base_url: str,
        transport: Transport | None = None,
        headers: dict[str, str] | None = None,
    ) -> None:
        self._base_url = base_url.rstrip("/")
        self._transport = transport if transport is not None else default_transport
        self._headers = dict(headers or {})

    def _request(self, method: str, path: str, body: Any = None) -> Any:
        status, payload = self._transport(method, self._base_url + path, body, dict(self._headers))
        if status < 200 or status >= 300:
            raise ApiError(status, method + " " + path + " failed with status " + str(status))
        return payload
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>

    def list_${table.tableName}(self) -> list[${table.className}]:
        payload = self._request("GET", "/api/${table.tableName}s")
        return [${table.className}(**item) for item in payload]

    def get_${table.tableName}(self, id: <@pyType primaryKey/>) -> ${table.className}:
        payload = self._request("GET", "/api/${table.tableName}s/" + str(id))
        return ${table.className}(**payload)

    def create_${table.tableName}(
        self, entity: ${table.className} | dict[str, Any]
    ) -> ${table.className}:
        body = asdict(entity) if isinstance(entity, ${table.className}) else entity
        return ${table.className}(**self._request("POST", "/api/${table.tableName}s", body))

    def update_${table.tableName}(
        self, id: <@pyType primaryKey/>, entity: ${table.className} | dict[str, Any]
    ) -> ${table.className}:
        body = asdict(entity) if isinstance(entity, ${table.className}) else entity
        payload = self._request("PUT", "/api/${table.tableName}s/" + str(id), body)
        return ${table.className}(**payload)

    def delete_${table.tableName}(self, id: <@pyType primaryKey/>) -> None:
        self._request("DELETE", "/api/${table.tableName}s/" + str(id))
</#list>
