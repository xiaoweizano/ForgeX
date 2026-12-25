var builder = WebApplication.CreateBuilder(args);
var app = builder.Build();

app.MapGet("/health", () => Results.Json(new Health("ok", "${project.artifactId}")));

app.MapGet("/greet", (string? name) =>
{
    var trimmed = string.IsNullOrWhiteSpace(name) ? null : name.Trim();
    var message = trimmed is null ? "Hello, stranger" : "Hello, " + trimmed;
    return Results.Json(new Greeting(message));
});

app.Run();

public sealed record Greeting(string Message);

public sealed record Health(string Status, string Service);
