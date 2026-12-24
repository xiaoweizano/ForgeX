<#assign requiredColumns = table.columns?filter(c -> !c.primaryKey && !c.nullable)>
import type { ${table.className}, ${table.className}Input } from './${table.className}';
import { ${table.className}Store } from './${table.className}Store';

/**
 * CRUD service for the ${table.tableName} table (generated from scaffolding metadata).
 * Required columns are validated before delegating to the store.
 */
export class ${table.className}Service {
  constructor(private readonly store: ${table.className}Store = new ${table.className}Store()) {}

  list(): ${table.className}[] {
    return this.store.list();
  }

  get(id: string): ${table.className} | undefined {
    return this.store.findById(id);
  }

  create(input: ${table.className}Input): ${table.className} {
    this.validate(input);
    return this.store.create(input);
  }

  update(id: string, input: ${table.className}Input): ${table.className} | undefined {
    this.validate(input);
    return this.store.update(id, input);
  }

  delete(id: string): boolean {
    return this.store.delete(id);
  }

  private validate(input: ${table.className}Input): void {
    const raw: Record<string, unknown> = { ...input };
<#if requiredColumns?has_content>
<#list requiredColumns as column>
<#if column.javaType == "string">
    const ${column.camelName}Value = raw['${column.camelName}'];
    if (typeof ${column.camelName}Value !== 'string' || ${column.camelName}Value.trim().length === 0) {
      throw new Error('${table.className}.${column.camelName} is required');
    }
<#else>
    const ${column.camelName}Value = raw['${column.camelName}'];
    if (${column.camelName}Value === undefined || ${column.camelName}Value === null) {
      throw new Error('${table.className}.${column.camelName} is required');
    }
</#if>
</#list>
<#else>
    void raw;
</#if>
  }
}
