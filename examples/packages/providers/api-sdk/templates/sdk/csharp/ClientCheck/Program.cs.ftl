<#macro csZero column><#if column.sqlType == "BOOLEAN">false<#elseif column.sqlType == "BIGINT" || column.sqlType == "INTEGER">0<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>0m<#else>"sample-id"</#if></#macro>
<#macro urlId column><#if column.sqlType == "BOOLEAN">False<#elseif column.sqlType == "BIGINT" || column.sqlType == "INTEGER">0<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>0<#else>sample-id</#if></#macro>
using System.Net;
using System.Text;
using ForgeX.Sdk;

var calls = new List<string>();
using var httpClient = new HttpClient(new StubHandler(request =>
{
    calls.Add(request.Method + " " + request.RequestUri!.AbsolutePath);
    if (request.Method == HttpMethod.Delete)
    {
        return new HttpResponseMessage(HttpStatusCode.NoContent);
    }
    var payload = request.Method == HttpMethod.Get ? "[]" : "{}";
    return new HttpResponseMessage(HttpStatusCode.OK)
    {
        Content = new StringContent(payload, Encoding.UTF8, "application/json"),
    };
}));
var client = new ForgeXClient("http://localhost:8080/", httpClient);
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
await client.List${table.className}Async();
await client.Create${table.className}Async(new ${table.className}());
await client.Delete${table.className}Async(<@csZero primaryKey/>);
Expect(calls.Contains("GET /api/${table.tableName}s"), "list ${table.tableName}");
Expect(calls.Contains("POST /api/${table.tableName}s"), "create ${table.tableName}");
Expect(calls.Contains("DELETE /api/${table.tableName}s/<@urlId primaryKey/>"), "delete ${table.tableName}");
</#list>

using var failingClient = new HttpClient(new StubHandler(_ => new HttpResponseMessage(HttpStatusCode.NotFound)))
{
    BaseAddress = new Uri("http://localhost:8080/"),
};
var failingApi = new ForgeXClient("http://localhost:8080/", failingClient);
try
{
    await failingApi.List${scaffolding?first.className}Async();
    throw new InvalidOperationException("expected an ApiError for a 404 response");
}
catch (ApiError error)
{
    Expect(error.Status == 404, "404 ApiError");
}

Console.WriteLine("SDK check passed");

static void Expect(bool condition, string label)
{
    if (!condition)
    {
        throw new InvalidOperationException("SDK check failed: " + label);
    }
}

sealed class StubHandler : HttpMessageHandler
{
    private readonly Func<HttpRequestMessage, HttpResponseMessage> _respond;

    public StubHandler(Func<HttpRequestMessage, HttpResponseMessage> respond)
    {
        _respond = respond;
    }

    protected override Task<HttpResponseMessage> SendAsync(
        HttpRequestMessage request, CancellationToken cancellationToken)
    {
        return Task.FromResult(_respond(request));
    }
}
