/**
 * CRUD modules generated from the project specification's scaffolding metadata.
 */
<#list scaffolding as table>
export type { ${table.className}, ${table.className}Input } from './${table.className}';
export { ${table.className}Store } from './${table.className}Store';
export { ${table.className}Service } from './${table.className}Service';
</#list>
