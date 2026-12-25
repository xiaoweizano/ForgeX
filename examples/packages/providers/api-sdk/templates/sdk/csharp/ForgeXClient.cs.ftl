<#macro csType column><#if column.sqlType == "BOOLEAN">bool<#elseif column.sqlType == "BIGINT">long<#elseif column.sqlType == "INTEGER">int<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>decimal<#else>string</#if></#macro>
<#macro csDefault column><#if !column.nullable && column.sqlType != "BOOLEAN" && column.sqlType != "BIGINT" && column.sqlType != "INTEGER" && !column.sqlType?starts_with("DECIMAL") && !column.sqlType?starts_with("NUMERIC") && !column.sqlType?starts_with("DOUBLE") && !column.sqlType?starts_with("FLOAT")> = string.Empty;</#if></#macro>
using System.Net.Http.Json;

namespace ForgeX.Sdk;

public sealed class ApiError : Exception
{
    public ApiError(int status, string method, string path)
        : base(method + " " + path + " failed with status " + status)
    {
        Status = status;
        Method = method;
        Path = path;
    }

    public int Status { get; }

    public string Method { get; }

    public string Path { get; }
}
<#list scaffolding as table>

public sealed class ${table.className}
{
<#list table.columns as column>
    public <@csType column/><#if column.nullable>?</#if> ${column.camelName?cap_first} { get; set; }<@csDefault column/>
</#list>
}
</#list>

public sealed class ForgeXClient
{
    private readonly HttpClient _httpClient;

    public ForgeXClient(string baseUrl, HttpClient? httpClient = null)
    {
        _httpClient = httpClient ?? new HttpClient();
        _httpClient.BaseAddress = new Uri(baseUrl.EndsWith('/') ? baseUrl : baseUrl + "/");
    }

    private async Task<T> ReadJsonAsync<T>(
        HttpMethod method, string path, object? body, CancellationToken cancellationToken)
    {
        using var request = new HttpRequestMessage(method, path.TrimStart('/'));
        if (body is not null)
        {
            request.Content = JsonContent.Create(body);
        }
        using var response = await _httpClient.SendAsync(request, cancellationToken);
        if (!response.IsSuccessStatusCode)
        {
            throw new ApiError((int)response.StatusCode, method.Method, path);
        }
        var result = await response.Content.ReadFromJsonAsync<T>(cancellationToken);
        return result ?? throw new InvalidOperationException("Empty response body for " + path);
    }

    private async Task DeleteAsync(string path, CancellationToken cancellationToken)
    {
        using var request = new HttpRequestMessage(HttpMethod.Delete, path.TrimStart('/'));
        using var response = await _httpClient.SendAsync(request, cancellationToken);
        if (!response.IsSuccessStatusCode)
        {
            throw new ApiError((int)response.StatusCode, HttpMethod.Delete.Method, path);
        }
    }
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>

    public async Task<List<${table.className}>> List${table.className}Async(
        CancellationToken cancellationToken = default)
    {
        return await ReadJsonAsync<List<${table.className}>>(
            HttpMethod.Get, "/api/${table.tableName}s", null, cancellationToken);
    }

    public async Task<${table.className}> Get${table.className}Async(
        <@csType primaryKey/> id, CancellationToken cancellationToken = default)
    {
        var path = "/api/${table.tableName}s/" + Uri.EscapeDataString(id.ToString() ?? string.Empty);
        return await ReadJsonAsync<${table.className}>(HttpMethod.Get, path, null, cancellationToken);
    }

    public async Task<${table.className}> Create${table.className}Async(
        ${table.className} entity, CancellationToken cancellationToken = default)
    {
        return await ReadJsonAsync<${table.className}>(HttpMethod.Post, "/api/${table.tableName}s", entity, cancellationToken);
    }

    public async Task<${table.className}> Update${table.className}Async(
        <@csType primaryKey/> id, ${table.className} entity, CancellationToken cancellationToken = default)
    {
        var path = "/api/${table.tableName}s/" + Uri.EscapeDataString(id.ToString() ?? string.Empty);
        return await ReadJsonAsync<${table.className}>(HttpMethod.Put, path, entity, cancellationToken);
    }

    public async Task Delete${table.className}Async(
        <@csType primaryKey/> id, CancellationToken cancellationToken = default)
    {
        var path = "/api/${table.tableName}s/" + Uri.EscapeDataString(id.ToString() ?? string.Empty);
        await DeleteAsync(path, cancellationToken);
    }
</#list>
}
