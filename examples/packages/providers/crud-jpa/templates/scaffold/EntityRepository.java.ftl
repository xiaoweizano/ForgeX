<#assign idColumn = table.columns?filter(c -> c.primaryKey)?first>
package ${table.packageName}.crud;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repository for {@link ${table.className}}. */
public interface ${table.className}Repository extends JpaRepository<${table.className}, ${idColumn.javaType}> {}
