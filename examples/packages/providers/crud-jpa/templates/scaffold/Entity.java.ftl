<#assign idColumn = table.columns?filter(c -> c.primaryKey)?first>
package ${table.packageName}.crud;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** JPA entity mapped to the {@code ${table.tableName}} table (scaffolded from spec metadata). */
@Entity
@Table(name = "${table.tableName}")
public class ${table.className} {

<#list table.columns as column>
<#if column.primaryKey>
    @Id
<#if column.javaType == "Long">
    @GeneratedValue(strategy = GenerationType.IDENTITY)
</#if>
<#else>
    @Column(name = "${column.name}"<#if !column.nullable>, nullable = false</#if>)
</#if>
    private ${column.javaType} ${column.camelName};

</#list>
<#list table.columns as column>
    public ${column.javaType} get${column.camelName?cap_first}() {
        return ${column.camelName};
    }

    public void set${column.camelName?cap_first}(${column.javaType} ${column.camelName}) {
        this.${column.camelName} = ${column.camelName};
    }

</#list>
}
