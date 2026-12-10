package core

import (
	"bufio"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"net/url"
	"strings"
	"sync"
	"testing"
	"time"
)

type fakeListener struct {
	mu      sync.Mutex
	entries []entry
}

func (f *fakeListener) Changed()           {}
func (f *fakeListener) Active(int, string) {}
func (f *fakeListener) Request(s string) {
	var e entry
	if err := json.Unmarshal([]byte(s), &e); err != nil {
		panic(err)
	}
	f.mu.Lock()
	f.entries = append(f.entries, e)
	f.mu.Unlock()
}

func (f *fakeListener) last(t *testing.T) entry {
	t.Helper()
	deadline := time.Now().Add(2 * time.Second)
	for time.Now().Before(deadline) {
		f.mu.Lock()
		n := len(f.entries)
		var e entry
		if n > 0 {
			e = f.entries[n-1]
		}
		f.mu.Unlock()
		if n > 0 {
			return e
		}
		time.Sleep(10 * time.Millisecond)
	}
	t.Fatal("no request was logged")
	return entry{}
}

func newTestProxy(t *testing.T, caller string) (*proxy, *fakeListener, *url.URL) {
	t.Helper()
	l := &fakeListener{}
	p := newProxy(func(context.Context, string) (string, bool) { return caller, caller != "" }, l)
	srv := httptest.NewServer(p)
	t.Cleanup(srv.Close)
	u, _ := url.Parse(srv.URL)
	return p, l, u
}

func clientVia(u *url.URL) *http.Client {
	return &http.Client{Transport: &http.Transport{Proxy: http.ProxyURL(u)}, Timeout: 5 * time.Second}
}

func TestDeniedNode(t *testing.T) {
	p, l, u := newTestProxy(t, "stranger")
	p.setAllowed("sumopod")
	resp, err := clientVia(u).Get("http://example.com/")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusForbidden {
		t.Fatalf("status %d, want 403", resp.StatusCode)
	}
	if e := l.last(t); e.Reason != reasonNode || e.OK {
		t.Fatalf("entry %+v", e)
	}
}

func TestPrivateBlocked(t *testing.T) {
	origin := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { io.WriteString(w, "hi") }))
	defer origin.Close()
	p, l, u := newTestProxy(t, "sumopod")
	p.setAllowed("SumoPod, laptop")
	resp, err := clientVia(u).Get(origin.URL)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusForbidden {
		t.Fatalf("status %d, want 403", resp.StatusCode)
	}
	if e := l.last(t); e.Reason != reasonPrivate {
		t.Fatalf("entry %+v", e)
	}
}

func TestPaused(t *testing.T) {
	p, l, u := newTestProxy(t, "sumopod")
	p.setAllowed("sumopod")
	p.paused.Store(true)
	resp, err := clientVia(u).Get("http://example.com/")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusServiceUnavailable {
		t.Fatalf("status %d, want 503", resp.StatusCode)
	}
	if e := l.last(t); e.Reason != reasonPaused {
		t.Fatalf("entry %+v", e)
	}
}

func TestForward(t *testing.T) {
	origin := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Proxy-Connection") != "" {
			t.Errorf("hop header reached the origin")
		}
		body, _ := io.ReadAll(r.Body)
		fmt.Fprintf(w, "got %s %s", r.Method, body)
	}))
	defer origin.Close()
	p, l, u := newTestProxy(t, "sumopod")
	p.setAllowed("sumopod")
	p.blockPrivate.Store(false)
	resp, err := clientVia(u).Post(origin.URL, "text/plain", strings.NewReader("ping"))
	if err != nil {
		t.Fatal(err)
	}
	body, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if string(body) != "got POST ping" {
		t.Fatalf("body %q", body)
	}
	e := l.last(t)
	if !e.OK || e.Node != "sumopod" || e.Up != 4 || e.Down != int64(len(body)) || e.Method != http.MethodPost {
		t.Fatalf("entry %+v", e)
	}
}

func TestConnect(t *testing.T) {
	echo, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer echo.Close()
	go func() {
		c, err := echo.Accept()
		if err != nil {
			return
		}
		defer c.Close()
		io.Copy(c, c)
	}()
	p, l, u := newTestProxy(t, "sumopod")
	p.setAllowed("sumopod")
	p.blockPrivate.Store(false)
	conn, err := net.Dial("tcp", u.Host)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	fmt.Fprintf(conn, "CONNECT %s HTTP/1.1\r\nHost: %s\r\n\r\n", echo.Addr(), echo.Addr())
	br := bufio.NewReader(conn)
	resp, err := http.ReadResponse(br, &http.Request{Method: http.MethodConnect})
	if err != nil {
		t.Fatal(err)
	}
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("status %d", resp.StatusCode)
	}
	io.WriteString(conn, "hello")
	buf := make([]byte, 5)
	if _, err := io.ReadFull(br, buf); err != nil || string(buf) != "hello" {
		t.Fatalf("echo %q %v", buf, err)
	}
	conn.(*net.TCPConn).CloseWrite()
	e := l.last(t)
	if !e.OK || e.Up != 5 || e.Down != 5 || e.Port == 0 {
		t.Fatalf("entry %+v", e)
	}
}

func TestBadRequest(t *testing.T) {
	p, l, u := newTestProxy(t, "sumopod")
	p.setAllowed("sumopod")
	resp, err := http.Get(u.String() + "/not-a-proxy-request")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusBadRequest {
		t.Fatalf("status %d", resp.StatusCode)
	}
	if e := l.last(t); e.Reason != reasonBad {
		t.Fatalf("entry %+v", e)
	}
}

func TestBlocked(t *testing.T) {
	cases := map[string]bool{
		"10.1.2.3":          true,
		"172.16.0.1":        true,
		"192.168.1.1":       true,
		"127.0.0.1":         true,
		"100.101.7.24":      true,
		"169.254.1.1":       true,
		"0.0.0.0":           true,
		"::1":               true,
		"fe80::1":           true,
		"fd7a:115c:a1e0::1": true,
		"::ffff:10.0.0.1":   true,
		"142.250.4.100":     false,
		"8.8.8.8":           false,
		"2607:f8b0::200e":   false,
	}
	for text, want := range cases {
		if got := blocked(netip.MustParseAddr(text)); got != want {
			t.Errorf("blocked(%s) = %v, want %v", text, got, want)
		}
	}
}

func TestPeerName(t *testing.T) {
	if got := peerName("sumopod.tail1234.ts.net.", "Sumopod-VPS"); got != "sumopod" {
		t.Fatalf("got %q", got)
	}
	if got := peerName("", "V14-G2-ALC"); got != "v14-g2-alc" {
		t.Fatalf("got %q", got)
	}
}
