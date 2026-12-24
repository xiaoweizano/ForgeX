<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
import type { ${table.className}, ${table.className}Input } from './${table.className}';

/**
 * Repository for the ${table.tableName} table (generated from scaffolding metadata).
 * Records live in memory and are keyed by ${primaryKey.camelName}.
 */
export class ${table.className}Store {
  private readonly records = new Map<string, ${table.className}>();
  private nextSequence = 0;

  list(): ${table.className}[] {
    return [...this.records.values()];
  }

  findById(id: string): ${table.className} | undefined {
    return this.records.get(id);
  }

  create(input: ${table.className}Input): ${table.className} {
    const record: ${table.className} = { ...input, ${primaryKey.camelName}: this.nextId() };
    this.records.set(String(record.${primaryKey.camelName}), record);
    return record;
  }

  update(id: string, input: ${table.className}Input): ${table.className} | undefined {
    const existing = this.records.get(id);
    if (existing === undefined) {
      return undefined;
    }
    const updated: ${table.className} = {
      ...existing,
      ...input,
      ${primaryKey.camelName}: existing.${primaryKey.camelName},
    };
    this.records.set(id, updated);
    return updated;
  }

  delete(id: string): boolean {
    return this.records.delete(id);
  }

  private nextId(): ${primaryKey.javaType} {
    this.nextSequence += 1;
<#if primaryKey.javaType == "number">
    return this.nextSequence;
<#elseif primaryKey.javaType == "boolean">
    return this.nextSequence % 2 === 0;
<#else>
    return String(this.nextSequence);
</#if>
  }
}
