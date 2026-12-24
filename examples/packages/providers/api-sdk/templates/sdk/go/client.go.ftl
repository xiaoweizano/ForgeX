<#macro goType column><#if column.sqlType == "BOOLEAN">bool<#elseif column.sqlType == "INTEGER" || column.sqlType == "BIGINT">int<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>float64<#else>string</#if></#macro>
<#macro goFieldType column><#if column.nullable>*</#if><@goType column/></#macro>
// Package sdk is a typed client for the generated CRUD API (OpenAPI contract: ../openapi.yaml).
package sdk

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
)
<#list scaffolding as table>
<#assign maxFieldName = 0>
<#assign maxFieldType = 0>
<#list table.columns as column>
<#assign nameLength = column.camelName?cap_first?length>
<#assign fieldType><@goFieldType column/></#assign>
<#assign typeLength = fieldType?length>
<#if (nameLength > maxFieldName)><#assign maxFieldName = nameLength></#if>
<#if (typeLength > maxFieldType)><#assign maxFieldType = typeLength></#if>
</#list>

// ${table.className} represents a ${table.tableName} resource.
type ${table.className} struct {
<#list table.columns as column>
<#assign fieldType><@goFieldType column/></#assign>
	${column.camelName?cap_first?right_pad(maxFieldName + 1)}${fieldType?right_pad(maxFieldType + 1)}`json:"${column.camelName}"`
</#list>
}
</#list>

// Client calls the generated CRUD API.
type Client struct {
	BaseURL    string
	HTTPClient *http.Client
	Headers    map[string]string
}

// NewClient creates a client backed by the standard HTTP client.
func NewClient(baseURL string) *Client {
	return &Client{BaseURL: strings.TrimRight(baseURL, "/"), HTTPClient: http.DefaultClient}
}

// APIError is returned for non-2xx responses.
type APIError struct {
	Method     string
	Path       string
	StatusCode int
}

func (e *APIError) Error() string {
	return fmt.Sprintf("%s %s failed with status %d", e.Method, e.Path, e.StatusCode)
}

func escapeID(id string) string {
	return url.PathEscape(id)
}

func (c *Client) request(ctx context.Context, method, path string, body any, out any) error {
	var reader io.Reader
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil {
			return err
		}
		reader = bytes.NewReader(encoded)
	}
	request, err := http.NewRequestWithContext(ctx, method, c.BaseURL+path, reader)
	if err != nil {
		return err
	}
	request.Header.Set("Accept", "application/json")
	if body != nil {
		request.Header.Set("Content-Type", "application/json")
	}
	for key, value := range c.Headers {
		request.Header.Set(key, value)
	}
	httpClient := c.HTTPClient
	if httpClient == nil {
		httpClient = http.DefaultClient
	}
	response, err := httpClient.Do(request)
	if err != nil {
		return err
	}
	defer response.Body.Close()
	if response.StatusCode < http.StatusOK || response.StatusCode >= http.StatusMultipleChoices {
		_, _ = io.Copy(io.Discard, response.Body)
		return &APIError{Method: method, Path: path, StatusCode: response.StatusCode}
	}
	if out == nil || response.StatusCode == http.StatusNoContent {
		return nil
	}
	return json.NewDecoder(response.Body).Decode(out)
}
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>

// List${table.className} lists ${table.tableName} records.
func (c *Client) List${table.className}(ctx context.Context) ([]${table.className}, error) {
	var result []${table.className}
	if err := c.request(ctx, http.MethodGet, "/api/${table.tableName}s", nil, &result); err != nil {
		return nil, err
	}
	return result, nil
}

// Get${table.className} fetches a single ${table.tableName} record.
func (c *Client) Get${table.className}(ctx context.Context, id <@goType primaryKey/>) (*${table.className}, error) {
	var result ${table.className}
	path := "/api/${table.tableName}s/" + escapeID(fmt.Sprintf("%v", id))
	if err := c.request(ctx, http.MethodGet, path, nil, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// Create${table.className} creates a ${table.tableName} record.
func (c *Client) Create${table.className}(ctx context.Context, entity ${table.className}) (*${table.className}, error) {
	var result ${table.className}
	if err := c.request(ctx, http.MethodPost, "/api/${table.tableName}s", entity, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// Update${table.className} replaces a ${table.tableName} record.
func (c *Client) Update${table.className}(ctx context.Context, id <@goType primaryKey/>, entity ${table.className}) (*${table.className}, error) {
	var result ${table.className}
	path := "/api/${table.tableName}s/" + escapeID(fmt.Sprintf("%v", id))
	if err := c.request(ctx, http.MethodPut, path, entity, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// Delete${table.className} removes a ${table.tableName} record.
func (c *Client) Delete${table.className}(ctx context.Context, id <@goType primaryKey/>) error {
	path := "/api/${table.tableName}s/" + escapeID(fmt.Sprintf("%v", id))
	return c.request(ctx, http.MethodDelete, path, nil, nil)
}
</#list>
