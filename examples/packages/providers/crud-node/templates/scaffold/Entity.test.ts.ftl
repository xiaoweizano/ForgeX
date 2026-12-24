<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredColumns = table.columns?filter(c -> !c.primaryKey && !c.nullable)>
<#macro sample column><#if column.javaType == "string">'sample-${column.camelName}'<#elseif column.javaType == "number">1<#elseif column.javaType == "boolean">true<#else>null</#if></#macro>
import test from 'node:test';
import assert from 'node:assert/strict';

import type { ${table.className}Input } from './${table.className}';
import { ${table.className}Service } from './${table.className}Service';

test('creates, updates and deletes ${table.tableName} records', () => {
  const service = new ${table.className}Service();
  const input: ${table.className}Input = {
<#list requiredColumns as column>
    ${column.camelName}: <@sample column/>,
</#list>
  };

  const created = service.create(input);
  assert.equal(service.list().length, 1);
  const found = service.get(String(created.${primaryKey.camelName}));
  assert.ok(found);

  const updated = service.update(String(created.${primaryKey.camelName}), input);
  assert.ok(updated);
  assert.equal(updated.${primaryKey.camelName}, created.${primaryKey.camelName});

  assert.equal(service.delete(String(created.${primaryKey.camelName})), true);
  assert.equal(service.list().length, 0);
});
<#if requiredColumns?has_content>

test('rejects ${table.tableName} records missing required columns', () => {
  const service = new ${table.className}Service();
  assert.throws(() => service.create({} as unknown as ${table.className}Input), /is required/);
});
</#if>
