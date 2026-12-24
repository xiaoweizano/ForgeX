<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredStrings = table.columns?filter(c -> !c.primaryKey && !c.nullable && c.javaType == "string")>
<#assign writableNonNullable = table.columns?filter(c -> !c.primaryKey && !c.nullable)>
<#assign maxKeyLength = 0>
<#list writableNonNullable as column>
<#assign keyLength = column.camelName?cap_first?length>
<#if (keyLength > maxKeyLength)><#assign maxKeyLength = keyLength></#if>
</#list>
<#macro sample column><#if column.javaType == "string">"sample-${column.name}"<#elseif column.javaType == "int">1<#elseif column.javaType == "float64">1.0<#elseif column.javaType == "bool">true<#else>""</#if></#macro>
package crud

import "testing"

func Test${table.className}CreateUpdateDelete(t *testing.T) {
	service := New${table.className}Service()
	created, err := service.Create(${table.className}{
<#list writableNonNullable as column>
		${(column.camelName?cap_first + ":")?right_pad(maxKeyLength + 2)}<@sample column/>,
</#list>
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
<#if primaryKey.javaType == "string">
	if created.${primaryKey.camelName?cap_first} != "1" {
		t.Fatalf("unexpected primary key: %v", created.${primaryKey.camelName?cap_first})
	}
<#elseif primaryKey.javaType == "int" || primaryKey.javaType == "float64">
	if created.${primaryKey.camelName?cap_first} != 1 {
		t.Fatalf("unexpected primary key: %v", created.${primaryKey.camelName?cap_first})
	}
<#else>
	if created.${primaryKey.camelName?cap_first} != false {
		t.Fatalf("unexpected primary key: %v", created.${primaryKey.camelName?cap_first})
	}
</#if>
	if len(service.List()) != 1 {
		t.Fatalf("expected one record, got %d", len(service.List()))
	}
	id := ${table.className}RecordKey(created.${primaryKey.camelName?cap_first})
	fetched, err := service.Get(id)
	if err != nil || fetched.${primaryKey.camelName?cap_first} != created.${primaryKey.camelName?cap_first} {
		t.Fatalf("get failed: %v", err)
	}
	updated, err := service.Update(id, ${table.className}{
<#list writableNonNullable as column>
		${(column.camelName?cap_first + ":")?right_pad(maxKeyLength + 2)}<@sample column/>,
</#list>
	})
	if err != nil {
		t.Fatalf("update failed: %v", err)
	}
	if updated.${primaryKey.camelName?cap_first} != created.${primaryKey.camelName?cap_first} {
		t.Fatalf("primary key changed on update: %v", updated.${primaryKey.camelName?cap_first})
	}
	if !service.Delete(id) {
		t.Fatal("expected delete to report true")
	}
	if len(service.List()) != 0 {
		t.Fatalf("expected no records after delete, got %d", len(service.List()))
	}
}
<#if requiredStrings?has_content>

func Test${table.className}RejectsMissingRequiredFields(t *testing.T) {
	service := New${table.className}Service()
	if _, err := service.Create(${table.className}{}); err == nil {
		t.Fatal("expected validation error for missing required fields")
	}
}
</#if>
