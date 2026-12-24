<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
/**
 * Domain model for the ${table.tableName} table (generated from scaffolding metadata).
 */
export interface ${table.className} {
<#list table.columns as column>
  /** ${column.name} (${column.sqlType})<#if column.primaryKey> — primary key</#if><#if column.nullable> — nullable</#if>. */
  ${column.camelName}<#if column.nullable>?</#if>: ${column.javaType}<#if column.nullable> | null</#if>;
</#list>
}

/** Input accepted when creating or updating a ${table.className}; ${primaryKey.camelName} is assigned by the store. */
export type ${table.className}Input = Omit<${table.className}, '${primaryKey.camelName}'>;
