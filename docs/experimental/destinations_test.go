package main

import (
	"context"
	"io"
	"net/http"
	"net/http/httptrace"
	"os"
	"testing"
	"time"
)

func TestMultipleHTTPSDestinations(t *testing.T) {
	path := os.Getenv("TUNNEL_TEST_CONFIG")
	if path == "" {
		t.Skip("Configuration unavailable")
	}

	config, err := os.ReadFile(path)
	if err != nil {
		t.Fatal("Cannot read configuration")
	}
	defer clear(config)

	TunnelStop()
	defer TunnelStop()

	if result := startLifecycleTunnel(string(config)); result != 0 {
		t.Fatalf("Start failed: %d", result)
	}

	mu.Lock()
	ns := tunnelNet
	mu.Unlock()

	if ns == nil {
		t.Fatal("Network stack unavailable")
	}

	transport := &http.Transport{
		DialContext:         ns.DialContext,
		Proxy:               nil,
		TLSHandshakeTimeout: 15 * time.Second,
		IdleConnTimeout:     30 * time.Second,
		MaxIdleConns:        8,
		MaxIdleConnsPerHost: 2,
	}
	defer transport.CloseIdleConnections()

	client := &http.Client{
		Transport: transport,
		Timeout:   30 * time.Second,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}

	destinations := []string{
		"https://example.com/",
		"https://example.org/",
		"https://example.net/",
	}

	for round := 1; round <= 4; round++ {
		if round > 1 {
			t.Log("Session idle for 60 seconds")
			time.Sleep(60 * time.Second)

			if int(TunnelStatus()) != 1 {
				t.Fatal("Session stopped during idle period")
			}
		}

		for _, destination := range destinations {
			ctx, cancel := context.WithTimeout(
				context.Background(),
				30*time.Second,
			)

			req, err := http.NewRequestWithContext(
				ctx,
				http.MethodGet,
				destination,
				nil,
			)
			if err != nil {
				cancel()
				t.Fatal(err)
			}

			reused := false

			trace := &httptrace.ClientTrace{
				GotConn: func(info httptrace.GotConnInfo) {
					reused = info.Reused
				},
			}

			req = req.WithContext(
				httptrace.WithClientTrace(req.Context(), trace),
			)

			started := time.Now()
			resp, err := client.Do(req)
			if err != nil {
				cancel()
				t.Fatalf("%s: %v", destination, err)
			}

			n, readErr := io.Copy(
				io.Discard,
				io.LimitReader(resp.Body, 1024*1024),
			)
			resp.Body.Close()
			cancel()

			if readErr != nil {
				t.Fatal(readErr)
			}

			t.Logf(
				"Round %d: %s connection reused=%t",
				round, destination, reused,
			)

			if resp.StatusCode != 200 {
				t.Fatalf(
					"%s returned HTTP %d",
					destination,
					resp.StatusCode,
				)
			}

			if resp.TLS == nil ||
				len(resp.TLS.VerifiedChains) == 0 {
				t.Fatal("TLS verification missing")
			}

			if n == 0 {
				t.Fatal("Empty response")
			}

			t.Logf(
				"Round %d: %s HTTP %d, %d bytes, %v",
				round,
				destination,
				resp.StatusCode,
				n,
				time.Since(started),
			)
		}
	}

	if int(TunnelStatus()) != 1 {
		t.Fatal("Session unexpectedly stopped")
	}
}
