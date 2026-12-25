<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredStrings = table.columns?filter(c -> !c.primaryKey && !c.nullable && c.javaType == "string")>
namespace ForgeX.Crud;

/// <summary>Domain model for the ${table.tableName} table (generated from scaffolding metadata).</summary>
public sealed class ${table.className}
{
<#list table.columns as column>
    public ${column.javaType}<#if column.nullable>?</#if> ${column.camelName?cap_first} { get; set; }<#if !column.nullable && column.javaType == "string"> = string.Empty;</#if>
</#list>
}

/// <summary>In-memory repository for ${table.tableName} records keyed by ${primaryKey.camelName}.</summary>
public sealed class ${table.className}Repository
{
    private readonly Dictionary<string, ${table.className}> _records = new();
<#if primaryKey.javaType != "Guid">
    private int _sequence;
</#if>

    public IReadOnlyList<${table.className}> List()
    {
        return _records
            .OrderBy(pair => pair.Key, StringComparer.Ordinal)
            .Select(pair => pair.Value)
            .ToList();
    }

    public ${table.className}? Find(string id)
    {
        return _records.TryGetValue(id, out var existing) ? existing : null;
    }

    public ${table.className} Create(${table.className} entity)
    {
        entity.${primaryKey.camelName?cap_first} = NextId();
        _records[Key(entity.${primaryKey.camelName?cap_first})] = entity;
        return entity;
    }

    public ${table.className}? Update(string id, ${table.className} entity)
    {
        if (!_records.TryGetValue(id, out var existing))
        {
            return null;
        }
        entity.${primaryKey.camelName?cap_first} = existing.${primaryKey.camelName?cap_first};
        _records[id] = entity;
        return entity;
    }

    public bool Delete(string id)
    {
        return _records.Remove(id);
    }

    private static string Key(${primaryKey.javaType} id)
    {
        return id.ToString() ?? string.Empty;
    }

    private ${primaryKey.javaType} NextId()
    {
<#if primaryKey.javaType == "Guid">
        return Guid.NewGuid();
<#elseif primaryKey.javaType == "string">
        _sequence++;
        return _sequence.ToString();
<#else>
        _sequence++;
        return (${primaryKey.javaType})_sequence;
</#if>
    }
}

/// <summary>CRUD service for ${table.tableName} records (generated from scaffolding metadata).</summary>
public sealed class ${table.className}Service
{
    private readonly ${table.className}Repository _repository = new();

    public IReadOnlyList<${table.className}> List()
    {
        return _repository.List();
    }

    public ${table.className} Get(string id)
    {
        return _repository.Find(id)
            ?? throw new KeyNotFoundException("${table.tableName} record not found: " + id);
    }

    public ${table.className} Create(${table.className} entity)
    {
        Validate(entity);
        return _repository.Create(entity);
    }

    public ${table.className} Update(string id, ${table.className} entity)
    {
        Validate(entity);
        return _repository.Update(id, entity)
            ?? throw new KeyNotFoundException("${table.tableName} record not found: " + id);
    }

    public bool Delete(string id)
    {
        return _repository.Delete(id);
    }

    private static void Validate(${table.className} entity)
    {
<#if requiredStrings?has_content>
<#list requiredStrings as column>
        if (string.IsNullOrWhiteSpace(entity.${column.camelName?cap_first}))
        {
            throw new ArgumentException("${table.className}.${column.name} is required");
        }
</#list>
<#else>
        _ = entity;
</#if>
    }
}
