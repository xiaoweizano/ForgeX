<#macro tsType column><#if column.sqlType == "BOOLEAN">boolean<#elseif column.sqlType == "BIGINT" || column.sqlType == "INTEGER" || column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>number<#else>string</#if></#macro>
/**
 * Typed client for the generated CRUD API, derived from the project specification's scaffolding
 * metadata. The matching OpenAPI contract is ../openapi.yaml next to this SDK.
 */

export interface ForgeXClientOptions {
  /** Base URL of the running service, for example http://localhost:8080 */
  baseUrl: string
  /** Optional fetch implementation (defaults to the global fetch). */
  fetchImpl?: typeof fetch
  /** Extra headers sent with every request. */
  headers?: Record<string, string>
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

<#list scaffolding as table>
export interface ${table.className} {
<#list table.columns as column>
  ${column.camelName}<#if column.nullable>?</#if>: <@tsType column/><#if column.nullable> | null</#if>
</#list>
}

</#list>
export class ForgeXClient {
  private readonly baseUrl: string
  private readonly fetchImpl: typeof fetch
  private readonly headers: Record<string, string>

  constructor(options: ForgeXClientOptions) {
    this.baseUrl = options.baseUrl.replace(/\/+$/, '')
    this.fetchImpl = options.fetchImpl ?? fetch
    this.headers = options.headers ?? {}
  }

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    const headers: Record<string, string> = {
      Accept: 'application/json',
      ...this.headers,
    }
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json'
    }
    const response = await this.fetchImpl(this.baseUrl + path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
    if (!response.ok) {
      throw new ApiError(response.status, method + ' ' + path + ' failed with status ' + response.status)
    }
    if (response.status === 204) {
      return undefined as T
    }
    return (await response.json()) as T
  }
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>

  list${table.className}(): Promise<${table.className}[]> {
    return this.request<${table.className}[]>('GET', '/api/${table.tableName}s')
  }

  get${table.className}(id: <@tsType primaryKey/>): Promise<${table.className}> {
    return this.request<${table.className}>('GET', '/api/${table.tableName}s/' + encodeURIComponent(String(id)))
  }

  create${table.className}(entity: ${table.className}): Promise<${table.className}> {
    return this.request<${table.className}>('POST', '/api/${table.tableName}s', entity)
  }

  update${table.className}(id: <@tsType primaryKey/>, entity: ${table.className}): Promise<${table.className}> {
    return this.request<${table.className}>(
      'PUT',
      '/api/${table.tableName}s/' + encodeURIComponent(String(id)),
      entity,
    )
  }

  delete${table.className}(id: <@tsType primaryKey/>): Promise<void> {
    return this.request<void>('DELETE', '/api/${table.tableName}s/' + encodeURIComponent(String(id)))
  }
</#list>
}
