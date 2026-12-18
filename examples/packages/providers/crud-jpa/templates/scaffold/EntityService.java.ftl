<#assign idColumn = table.columns?filter(c -> c.primaryKey)?first>
package ${table.packageName}.crud;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transactional CRUD service for {@link ${table.className}}. */
@Service
@Transactional
public class ${table.className}Service {

    private final ${table.className}Repository repository;

    public ${table.className}Service(${table.className}Repository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<${table.className}> findAll() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public ${table.className} find(${idColumn.javaType} id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "${table.className} not found: " + id));
    }

    public ${table.className} create(${table.className} entity) {
        entity.set${idColumn.camelName?cap_first}(null);
        return repository.save(entity);
    }

    public ${table.className} update(${idColumn.javaType} id, ${table.className} entity) {
        find(id);
        entity.set${idColumn.camelName?cap_first}(id);
        return repository.save(entity);
    }

    public void delete(${idColumn.javaType} id) {
        find(id);
        repository.deleteById(id);
    }
}
