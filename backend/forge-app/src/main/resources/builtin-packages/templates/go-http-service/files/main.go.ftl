// Package main is the generated service entry point. Greet is kept trivial on purpose so the
// generated test has something real to assert; the handler shows the standard-library wiring.
package main

import (
	"encoding/json"
	"log"
	"net/http"
	"strings"
)

// Greets a name; blank names fall back to a stranger greeting.
func Greet(name string) string {
	name = strings.TrimSpace(name)
	if name == "" {
		return "Hello, stranger"
	}
	return "Hello, " + name
}

func greetHandler(w http.ResponseWriter, r *http.Request) {
	name := r.URL.Query().Get("name")
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(map[string]string{"greeting": Greet(name)})
}

func main() {
	http.HandleFunc("/greet", greetHandler)
	log.Println("listening on :8080")
	log.Fatal(http.ListenAndServe(":8080", nil))
}
