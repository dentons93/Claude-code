package main

import (
	"net/http"
	"net/http/httptest"
	"testing"
)

func post(h http.Handler, path, pin string) int {
	r := httptest.NewRequest(http.MethodPost, path, nil)
	r.RemoteAddr = "192.168.1.50:40000"
	if pin != "" {
		r.Header.Set("X-Pin", pin)
	}
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	return w.Code
}

func TestPinAndLockout(t *testing.T) {
	h := newServer("pc", func() string { return "1234" }).handler()
	if c := post(h, "/api/auth", "1234"); c != 200 {
		t.Fatalf("right pin: got %d", c)
	}
	if c := post(h, "/api/key?k=playpause", "0000"); c != 401 {
		t.Fatalf("wrong pin: got %d", c)
	}
	if c := post(h, "/api/key?k=nope", "1234"); c != 400 {
		t.Fatalf("unknown key: got %d", c)
	}
	for i := 0; i < maxFails; i++ {
		post(h, "/api/auth", "9999")
	}
	if c := post(h, "/api/auth", "1234"); c != 429 {
		t.Fatalf("after %d wrong pins expected lockout, got %d", maxFails, c)
	}
}

func TestAllKeysAccepted(t *testing.T) {
	h := newServer("pc", func() string { return "1234" }).handler()
	for k := range keyNames {
		if c := post(h, "/api/key?k="+k, "1234"); c != 200 {
			t.Errorf("key %s: got %d", k, c)
		}
	}
}
