<#macro scalarType column><#if column.sqlType == "BOOLEAN">boolean<#elseif column.sqlType == "BIGINT" || column.sqlType == "INTEGER">integer<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>number<#else>string</#if></#macro>
openapi: 3.0.3
info:
  title: "${project.name}"
  version: "${project.version}"
  description: "Generated from the project specification's scaffolding metadata."
paths:
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
  /api/${table.tableName}s:
    get:
      operationId: list${table.className}
      responses:
        '200':
          description: List of ${table.tableName} records.
          content:
            application/json:
              schema:
                type: array
                items:
                  $ref: '#/components/schemas/${table.className}'
    post:
      operationId: create${table.className}
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/${table.className}'
      responses:
        '201':
          description: Created ${table.tableName} record.
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/${table.className}'
  /api/${table.tableName}s/{id}:
    parameters:
      - name: id
        in: path
        required: true
        schema:
          type: <@scalarType primaryKey/>
<#if primaryKey.sqlType == "BIGINT">
          format: int64
<#elseif primaryKey.sqlType == "INTEGER">
          format: int32
</#if>
    get:
      operationId: get${table.className}
      responses:
        '200':
          description: Single ${table.tableName} record.
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/${table.className}'
    put:
      operationId: update${table.className}
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/${table.className}'
      responses:
        '200':
          description: Updated ${table.tableName} record.
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/${table.className}'
    delete:
      operationId: delete${table.className}
      responses:
        '204':
          description: Deleted ${table.tableName} record.
</#list>
components:
  schemas:
<#list scaffolding as table>
    ${table.className}:
      type: object
      required:
<#list table.columns as column>
<#if !column.nullable>
        - ${column.camelName}
</#if>
</#list>
      properties:
<#list table.columns as column>
        ${column.camelName}:
          type: <@scalarType column/>
<#if column.sqlType == "BIGINT">
          format: int64
<#elseif column.sqlType == "INTEGER">
          format: int32
<#elseif column.sqlType == "DATE">
          format: date
<#elseif column.sqlType?starts_with("TIMESTAMP")>
          format: date-time
</#if>
<#if column.nullable>
          nullable: true
</#if>
<#if column.length??>
          maxLength: ${column.length}
</#if>
</#list>
</#list>
