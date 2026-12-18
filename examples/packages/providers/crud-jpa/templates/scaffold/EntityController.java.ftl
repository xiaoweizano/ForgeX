<#assign idColumn = table.columns?filter(c -> c.primaryKey)?first>
package ${table.packageName}.crud;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST CRUD endpoints for {@link ${table.className}}. */
@RestController
@RequestMapping("/api/${table.tableName}s")
public class ${table.className}Controller {

    private final ${table.className}Service service;

    public ${table.className}Controller(${table.className}Service service) {
        this.service = service;
    }

    @GetMapping
    public List<${table.className}> list() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public ${table.className} get(@PathVariable ${idColumn.javaType} id) {
        return service.find(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ${table.className} create(@RequestBody ${table.className} entity) {
        return service.create(entity);
    }

    @PutMapping("/{id}")
    public ${table.className} update(@PathVariable ${idColumn.javaType} id, @RequestBody ${table.className} entity) {
        return service.update(id, entity);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable ${idColumn.javaType} id) {
        service.delete(id);
    }
}
