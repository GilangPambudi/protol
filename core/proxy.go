package core

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/netip"
	"strconv"
	"strings"
	"sync/atomic"
	"time"
)

type entry struct {
	Time   int64  `json:"time"`
	Host   string `json:"host"`
	Port   int    `json:"port"`
	Node   string `json:"node"`
	Source string `json:"source"`
	Method string `json:"method"`
	Up     int64  `json:"up"`
	Down   int64  `json:"down"`
	Millis int64  `json:"millis"`
	OK     bool   `json:"ok"`
	Reason string `json:"reason,omitempty"`
}

const (
	reasonNode    = "node"
	reasonPrivate = "private"
	reasonPaused  = "paused"
	reasonBad     = "bad"
	reasonDial    = "dial"
)

var errBlocked = errors.New("protol: private address")

type proxy struct {
	whoIs        func(context.Context, string) (string, bool)
	listener     Listener
	allowed      atomic.Pointer[map[string]bool]
	blockPrivate atomic.Bool
	paused       atomic.Bool
	active       atomic.Int64
	lookup       func(context.Context, string) ([]netip.Addr, error)
	dialer       net.Dialer
	transport    *http.Transport
}

func newProxy(whoIs func(context.Context, string) (string, bool), listener Listener) *proxy {
	p := &proxy{whoIs: whoIs, listener: listener, dialer: net.Dialer{Timeout: 15 * time.Second, KeepAlive: 30 * time.Second}}
	empty := map[string]bool{}
	p.allowed.Store(&empty)
	p.blockPrivate.Store(true)
	p.lookup = lookupHost
	p.transport = &http.Transport{
		Proxy:                 nil,
		DialContext:           p.dialContext,
		ForceAttemptHTTP2:     false,
		MaxIdleConns:          32,
		IdleConnTimeout:       60 * time.Second,
		TLSHandshakeTimeout:   15 * time.Second,
		ResponseHeaderTimeout: 60 * time.Second,
	}
	return p
}

func (p *proxy) setAllowed(names string) {
	set := map[string]bool{}
	for _, name := range strings.Split(names, ",") {
		name = strings.ToLower(strings.TrimSpace(name))
		if name != "" {
			set[name] = true
		}
	}
	p.allowed.Store(&set)
}

func (p *proxy) allowedSet() map[string]bool {
	return *p.allowed.Load()
}

func (p *proxy) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	start := time.Now()
	e := entry{Time: start.UnixMilli(), Method: r.Method, Source: hostOnly(r.RemoteAddr)}
	host, port, ok := target(r)
	e.Host, e.Port = host, port
	defer func() {
		e.Millis = time.Since(start).Milliseconds()
		p.emit(e)
	}()
	name, known := p.whoIs(r.Context(), r.RemoteAddr)
	e.Node = name
	if !known || !p.allowedSet()[name] {
		e.Reason = reasonNode
		http.Error(w, "protol: this device may not use the proxy", http.StatusForbidden)
		return
	}
	if p.paused.Load() {
		e.Reason = reasonPaused
		http.Error(w, "protol: the proxy is paused", http.StatusServiceUnavailable)
		return
	}
	if !ok {
		e.Reason = reasonBad
		http.Error(w, "protol: not a proxy request", http.StatusBadRequest)
		return
	}
	p.track(1, host)
	defer p.track(-1, host)
	if r.Method == http.MethodConnect {
		p.connect(w, r, &e)
	} else {
		p.forward(w, r, &e)
	}
}

func (p *proxy) track(delta int64, host string) {
	count := p.active.Add(delta)
	if p.listener != nil {
		p.listener.Active(int(count), host)
	}
}

func (p *proxy) emit(e entry) {
	if p.listener == nil {
		return
	}
	b, err := json.Marshal(e)
	if err == nil {
		p.listener.Request(string(b))
	}
}

func (p *proxy) connect(w http.ResponseWriter, r *http.Request, e *entry) {
	upstream, err := p.dial(r.Context(), e.Host, e.Port)
	if err != nil {
		p.fail(w, e, err)
		return
	}
	defer upstream.Close()
	hj, ok := w.(http.Hijacker)
	if !ok {
		e.Reason = reasonBad
		http.Error(w, "protol: cannot tunnel", http.StatusInternalServerError)
		return
	}
	client, buf, err := hj.Hijack()
	if err != nil {
		e.Reason = reasonBad
		return
	}
	defer client.Close()
	if _, err := client.Write([]byte("HTTP/1.1 200 Connection Established\r\n\r\n")); err != nil {
		e.Reason = reasonBad
		return
	}
	e.OK = true
	var fromClient io.Reader = client
	if buf != nil && buf.Reader.Buffered() > 0 {
		fromClient = io.MultiReader(io.LimitReader(buf.Reader, int64(buf.Reader.Buffered())), client)
	}
	e.Up, e.Down = pipe(client, upstream, fromClient)
}

func pipe(client, upstream net.Conn, fromClient io.Reader) (int64, int64) {
	var up, down int64
	done := make(chan struct{})
	go func() {
		up, _ = io.Copy(upstream, fromClient)
		closeWrite(upstream)
		close(done)
	}()
	down, _ = io.Copy(client, upstream)
	closeWrite(client)
	select {
	case <-done:
	case <-time.After(5 * time.Second):
		client.Close()
		upstream.Close()
		<-done
	}
	return up, down
}

func closeWrite(c net.Conn) {
	if cw, ok := c.(interface{ CloseWrite() error }); ok {
		cw.CloseWrite()
		return
	}
	c.Close()
}

var hopHeaders = []string{"Connection", "Proxy-Connection", "Keep-Alive", "Proxy-Authenticate", "Proxy-Authorization", "Te", "Trailer", "Transfer-Encoding", "Upgrade"}

func (p *proxy) forward(w http.ResponseWriter, r *http.Request, e *entry) {
	out := r.Clone(r.Context())
	out.RequestURI = ""
	for _, h := range hopHeaders {
		out.Header.Del(h)
	}
	var up countingReader
	if r.Body != nil && r.Body != http.NoBody {
		up.r = r.Body
		out.Body = io.NopCloser(&up)
	}
	resp, err := p.transport.RoundTrip(out)
	if err != nil {
		p.fail(w, e, err)
		return
	}
	defer resp.Body.Close()
	for _, h := range hopHeaders {
		resp.Header.Del(h)
	}
	for k, vs := range resp.Header {
		for _, v := range vs {
			w.Header().Add(k, v)
		}
	}
	w.WriteHeader(resp.StatusCode)
	down, _ := io.Copy(w, resp.Body)
	e.Up, e.Down, e.OK = up.n, down, true
}

func (p *proxy) fail(w http.ResponseWriter, e *entry, err error) {
	if errors.Is(err, errBlocked) {
		e.Reason = reasonPrivate
		http.Error(w, "protol: private addresses are blocked", http.StatusForbidden)
		return
	}
	e.Reason = reasonDial
	http.Error(w, "protol: "+err.Error(), http.StatusBadGateway)
}

func (p *proxy) dialContext(ctx context.Context, network, addr string) (net.Conn, error) {
	host, portText, err := net.SplitHostPort(addr)
	if err != nil {
		return nil, err
	}
	port, err := strconv.Atoi(portText)
	if err != nil {
		return nil, err
	}
	return p.dial(ctx, host, port)
}

func (p *proxy) dial(ctx context.Context, host string, port int) (net.Conn, error) {
	ips, err := p.lookup(ctx, host)
	if err != nil {
		return nil, err
	}
	if p.blockPrivate.Load() {
		for _, ip := range ips {
			if blocked(ip) {
				return nil, errBlocked
			}
		}
	}
	var last error
	for _, ip := range ips {
		c, err := p.dialer.DialContext(ctx, "tcp", netip.AddrPortFrom(ip, uint16(port)).String())
		if err == nil {
			return c, nil
		}
		last = err
	}
	if last == nil {
		last = errors.New("no address")
	}
	return nil, last
}

func (p *proxy) selfTest() (string, error) {
	client := &http.Client{Transport: p.transport, Timeout: 15 * time.Second}
	resp, err := client.Get("https://api.ipify.org")
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	b, err := io.ReadAll(io.LimitReader(resp.Body, 128))
	if err != nil {
		return "", err
	}
	return strings.TrimSpace(string(b)), nil
}

func target(r *http.Request) (string, int, bool) {
	if r.Method == http.MethodConnect {
		host, portText, err := net.SplitHostPort(r.Host)
		if err != nil {
			return "", 0, false
		}
		port, err := strconv.Atoi(portText)
		if err != nil || port <= 0 || port > 65535 || host == "" {
			return host, 0, false
		}
		return host, port, true
	}
	if r.URL == nil || !r.URL.IsAbs() || r.URL.Hostname() == "" {
		return "", 0, false
	}
	port := 80
	if r.URL.Scheme == "https" {
		port = 443
	}
	if text := r.URL.Port(); text != "" {
		n, err := strconv.Atoi(text)
		if err != nil || n <= 0 || n > 65535 {
			return r.URL.Hostname(), 0, false
		}
		port = n
	}
	return r.URL.Hostname(), port, true
}

func hostOnly(addr string) string {
	host, _, err := net.SplitHostPort(addr)
	if err != nil {
		return addr
	}
	return host
}

type countingReader struct {
	r io.Reader
	n int64
}

func (c *countingReader) Read(b []byte) (int, error) {
	n, err := c.r.Read(b)
	c.n += int64(n)
	return n, err
}
