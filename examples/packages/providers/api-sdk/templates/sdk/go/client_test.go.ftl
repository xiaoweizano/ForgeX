<#macro goZero column><#if column.sqlType == "BOOLEAN">false<#elseif column.sqlType == "INTEGER" || column.sqlType == "BIGINT">0<#elseif column.sqlType?starts_with("DECIMAL") || column.sqlType?starts_with("NUMERIC") || column.sqlType?starts_with("DOUBLE") || column.sqlType?starts_with("FLOAT")>0<#else>""</#if></#macro>
<#assign firstTable = scaffolding?first>
package sdk

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestClientCRUDRequests(t *testing.T) {
	var calls []string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls = append(calls, r.Method+" "+r.URL.Path)
		if r.Method == http.MethodDelete {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		if r.Method == http.MethodGet {
			_, _ = w.Write([]byte("[]"))
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{})
	}))
	defer server.Close()

	client := NewClient(server.URL)
<#list scaffolding as table>
<#assign primaryKey = table.columns?filter(c -> c.primaryKey)?first>
	if _, err := client.List${table.className}(context.Background()); err != nil {
		t.Fatalf("list ${table.tableName} failed: %v", err)
	}
	if _, err := client.Create${table.className}(context.Background(), ${table.className}{}); err != nil {
		t.Fatalf("create ${table.tableName} failed: %v", err)
	}
	if err := client.Delete${table.className}(context.Background(), <@goZero primaryKey/>); err != nil {
		t.Fatalf("delete ${table.tableName} failed: %v", err)
	}
</#list>
	if len(calls) == 0 || calls[0] != "GET /api/${firstTable.tableName}s" {
		t.Fatalf("unexpected first call: %v", calls)
	}
}

func TestClientReturnsAPIError(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusNotFound)
	}))
	defer server.Close()

	client := NewClient(server.URL)
	_, err := client.List${firstTable.className}(context.Background())
	var apiErr *APIError
	if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusNotFound {
		t.Fatalf("expected API error 404, got %v", err)
	}
}
