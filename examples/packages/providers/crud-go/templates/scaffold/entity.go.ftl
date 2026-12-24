<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
<#assign requiredStrings = table.columns?filter(c -> !c.primaryKey && !c.nullable && c.javaType == "string")>
<#assign maxFieldName = 0>
<#assign maxFieldType = 0>
<#list table.columns as column>
<#assign fieldNameLength = column.camelName?cap_first?length>
<#assign fieldTypeLength = column.javaType?length>
<#if (fieldNameLength > maxFieldName)><#assign maxFieldName = fieldNameLength></#if>
<#if (fieldTypeLength > maxFieldType)><#assign maxFieldType = fieldTypeLength></#if>
</#list>
package crud

import (
<#if requiredStrings?has_content>
	"errors"
</#if>
	"fmt"
	"sort"
<#if requiredStrings?has_content>
	"strings"
</#if>
)

// ${table.className} is the domain model for the ${table.tableName} table (generated from scaffolding metadata).
type ${table.className} struct {
<#list table.columns as column>
	${column.camelName?cap_first?right_pad(maxFieldName + 1)}${column.javaType?right_pad(maxFieldType + 1)}`json:"${column.camelName}"`
</#list>
}

func ${table.className}RecordKey(value ${primaryKey.javaType}) string {
	return fmt.Sprintf("%v", value)
}

// ${table.className}Repository is an in-memory repository for ${table.tableName} records keyed by ${primaryKey.camelName}.
type ${table.className}Repository struct {
	records      map[string]${table.className}
	nextSequence int
}

// New${table.className}Repository creates an empty ${table.tableName} repository.
func New${table.className}Repository() *${table.className}Repository {
	return &${table.className}Repository{records: map[string]${table.className}{}}
}

// List returns every stored record ordered by key.
func (r *${table.className}Repository) List() []${table.className} {
	keys := make([]string, 0, len(r.records))
	for key := range r.records {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	result := make([]${table.className}, 0, len(keys))
	for _, key := range keys {
		result = append(result, r.records[key])
	}
	return result
}

// Find returns the record with the given key when present.
func (r *${table.className}Repository) Find(id string) (${table.className}, bool) {
	record, ok := r.records[id]
	return record, ok
}

// Create assigns the next primary key and stores the record.
func (r *${table.className}Repository) Create(record ${table.className}) ${table.className} {
	record.${primaryKey.camelName?cap_first} = r.nextID()
	r.records[${table.className}RecordKey(record.${primaryKey.camelName?cap_first})] = record
	return record
}

// Update replaces an existing record while keeping its primary key.
func (r *${table.className}Repository) Update(id string, record ${table.className}) (${table.className}, bool) {
	existing, ok := r.records[id]
	if !ok {
		return ${table.className}{}, false
	}
	record.${primaryKey.camelName?cap_first} = existing.${primaryKey.camelName?cap_first}
	r.records[id] = record
	return record, true
}

// Delete removes the record with the given key.
func (r *${table.className}Repository) Delete(id string) bool {
	if _, ok := r.records[id]; !ok {
		return false
	}
	delete(r.records, id)
	return true
}

func (r *${table.className}Repository) nextID() ${primaryKey.javaType} {
	r.nextSequence++
<#if primaryKey.javaType == "string">
	return fmt.Sprintf("%d", r.nextSequence)
<#elseif primaryKey.javaType == "int">
	return r.nextSequence
<#elseif primaryKey.javaType == "float64">
	return float64(r.nextSequence)
<#else>
	return r.nextSequence%2 == 0
</#if>
}

// ${table.className}Service provides CRUD operations for ${table.tableName} records.
type ${table.className}Service struct {
	repository *${table.className}Repository
}

// New${table.className}Service creates a service backed by an empty in-memory repository.
func New${table.className}Service() *${table.className}Service {
	return &${table.className}Service{repository: New${table.className}Repository()}
}

// List returns every record.
func (s *${table.className}Service) List() []${table.className} {
	return s.repository.List()
}

// Get returns the record with the given key or an error.
func (s *${table.className}Service) Get(id string) (${table.className}, error) {
	record, ok := s.repository.Find(id)
	if !ok {
		return ${table.className}{}, fmt.Errorf("${table.tableName} record not found: %s", id)
	}
	return record, nil
}

// Create validates and stores a new record.
func (s *${table.className}Service) Create(record ${table.className}) (${table.className}, error) {
	if err := s.validate(record); err != nil {
		return ${table.className}{}, err
	}
	return s.repository.Create(record), nil
}

// Update validates and replaces the record with the given key.
func (s *${table.className}Service) Update(id string, record ${table.className}) (${table.className}, error) {
	if err := s.validate(record); err != nil {
		return ${table.className}{}, err
	}
	updated, ok := s.repository.Update(id, record)
	if !ok {
		return ${table.className}{}, fmt.Errorf("${table.tableName} record not found: %s", id)
	}
	return updated, nil
}

// Delete removes the record with the given key.
func (s *${table.className}Service) Delete(id string) bool {
	return s.repository.Delete(id)
}

func (s *${table.className}Service) validate(record ${table.className}) error {
<#if requiredStrings?has_content>
<#list requiredStrings as column>
	if strings.TrimSpace(record.${column.camelName?cap_first}) == "" {
		return errors.New("${table.className}.${column.name} is required")
	}
</#list>
<#else>
	_ = record
</#if>
	return nil
}
