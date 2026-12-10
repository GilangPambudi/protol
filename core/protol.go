package core

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"

	"tailscale.com/ipn"
	"tailscale.com/tsnet"
	"tailscale.com/types/logger"
)

type Listener interface {
	Changed()
	Request(entry string)
	Active(count int, host string)
}

type Node struct {
	srv   *tsnet.Server
	ln    net.Listener
	http  *http.Server
	proxy *proxy
	stop  context.CancelFunc

	mu        sync.Mutex
	lastError string
}

var registerOnce = sync.OnceFunc(registerPlatform)

var errNotStarted = errors.New("protol: the node was not made by Start")

func Start(dir, hostname, authKey string, port int, listener Listener) (*Node, error) {
	if listener == nil {
		return nil, errors.New("protol: no listener")
	}
	if port <= 0 || port > 65535 {
		return nil, fmt.Errorf("protol: bad port %d", port)
	}
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	registerOnce()
	srv := &tsnet.Server{
		Dir:      filepath.Join(dir, "tsnet"),
		Hostname: hostname,
		AuthKey:  authKey,
		UserLogf: log.Printf,
		Logf:     logger.Discard,
	}
	if err := srv.Start(); err != nil {
		return nil, fmt.Errorf("protol: starting the node: %w", err)
	}
	ln, err := srv.Listen("tcp", fmt.Sprintf(":%d", port))
	if err != nil {
		srv.Close()
		return nil, fmt.Errorf("protol: listening on the tailnet: %w", err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	n := &Node{srv: srv, ln: ln, stop: cancel}
	n.proxy = newProxy(n.whoIs, listener)
	n.http = &http.Server{Handler: n.proxy, ReadHeaderTimeout: 30 * time.Second, ErrorLog: log.New(io.Discard, "", 0)}
	go n.http.Serve(ln)
	go n.watch(ctx, listener)
	return n, nil
}

func (n *Node) whoIs(ctx context.Context, remote string) (string, bool) {
	lc, err := n.srv.LocalClient()
	if err != nil {
		return "", false
	}
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()
	who, err := lc.WhoIs(ctx, remote)
	if err != nil || who == nil || who.Node == nil {
		return "", false
	}
	name := who.Node.ComputedName
	if name == "" {
		name = firstLabel(who.Node.Name)
	}
	if name == "" {
		return "", false
	}
	return strings.ToLower(name), true
}

func (n *Node) watch(ctx context.Context, listener Listener) {
	lc, err := n.srv.LocalClient()
	if err != nil {
		return
	}
	watcher, err := lc.WatchIPNBus(ctx, ipn.NotifyInitialState)
	if err != nil {
		return
	}
	defer watcher.Close()
	for {
		note, err := watcher.Next()
		if err != nil {
			return
		}
		n.mu.Lock()
		if note.ErrMessage != nil {
			n.lastError = *note.ErrMessage
		}
		if note.State != nil && *note.State == ipn.Running {
			n.lastError = ""
		}
		n.mu.Unlock()
		if note.State != nil || note.SelfChange != nil || note.LoginFinished != nil || note.BrowseToURL != nil || note.ErrMessage != nil || note.NetMap != nil {
			listener.Changed()
		}
	}
}

type statusJSON struct {
	State   string   `json:"state"`
	AuthURL string   `json:"authUrl,omitempty"`
	Name    string   `json:"name"`
	IPs     []string `json:"ips"`
	Error   string   `json:"error,omitempty"`
	Route   string   `json:"route"`
	Relay   string   `json:"relay,omitempty"`
	Active  int      `json:"active"`
}

func (n *Node) Status() (string, error) {
	if n.srv == nil {
		return "", errNotStarted
	}
	lc, err := n.srv.LocalClient()
	if err != nil {
		return "", err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil {
		return "", err
	}
	out := statusJSON{State: st.BackendState, AuthURL: st.AuthURL, IPs: []string{}, Route: "none", Active: int(n.proxy.active.Load())}
	if st.Self != nil {
		out.Name = peerName(st.Self.DNSName, st.Self.HostName)
	}
	for _, ip := range st.TailscaleIPs {
		out.IPs = append(out.IPs, ip.String())
	}
	n.mu.Lock()
	out.Error = n.lastError
	n.mu.Unlock()
	allowed := n.proxy.allowedSet()
	for _, p := range st.Peer {
		if p == nil || !p.Online || !allowed[peerName(p.DNSName, p.HostName)] {
			continue
		}
		if p.CurAddr != "" {
			out.Route = "direct"
			out.Relay = ""
			break
		}
		if p.Relay != "" && out.Route != "direct" {
			out.Route = "relay"
			out.Relay = p.Relay
		}
	}
	b, err := json.Marshal(out)
	return string(b), err
}

type peerJSON struct {
	Name   string `json:"name"`
	IP     string `json:"ip"`
	OS     string `json:"os"`
	Online bool   `json:"online"`
}

func (n *Node) Peers() (string, error) {
	if n.srv == nil {
		return "", errNotStarted
	}
	lc, err := n.srv.LocalClient()
	if err != nil {
		return "", err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil {
		return "", err
	}
	peers := []peerJSON{}
	for _, p := range st.Peer {
		if p == nil {
			continue
		}
		ip := ""
		for _, a := range p.TailscaleIPs {
			if a.Is4() {
				ip = a.String()
				break
			}
		}
		if ip == "" && len(p.TailscaleIPs) > 0 {
			ip = p.TailscaleIPs[0].String()
		}
		peers = append(peers, peerJSON{Name: peerName(p.DNSName, p.HostName), IP: ip, OS: p.OS, Online: p.Online})
	}
	sort.Slice(peers, func(i, j int) bool { return peers[i].Name < peers[j].Name })
	b, err := json.Marshal(peers)
	return string(b), err
}

func (n *Node) SetAllowed(names string) {
	if n.proxy != nil {
		n.proxy.setAllowed(names)
	}
}

func (n *Node) SetBlockPrivate(block bool) {
	if n.proxy != nil {
		n.proxy.blockPrivate.Store(block)
	}
}

func (n *Node) SetPaused(paused bool) {
	if n.proxy != nil {
		n.proxy.paused.Store(paused)
	}
}

func (n *Node) NetworkChanged(ifName, gateway string) {
	reportNetwork(ifName, gateway)
	if n.srv == nil {
		return
	}
	if mon, ok := n.srv.Sys().NetMon.GetOK(); ok {
		mon.InjectEvent()
	}
}

func (n *Node) SelfTest() (string, error) {
	if n.proxy == nil {
		return "", errNotStarted
	}
	return n.proxy.selfTest()
}

func (n *Node) Logout() error {
	if n.srv == nil {
		return errNotStarted
	}
	defer n.Close()
	lc, err := n.srv.LocalClient()
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	return lc.Logout(ctx)
}

func (n *Node) Close() error {
	if n.srv == nil {
		return errNotStarted
	}
	n.stop()
	if n.http != nil {
		n.http.Close()
	}
	if n.ln != nil {
		n.ln.Close()
	}
	return n.srv.Close()
}

func peerName(dnsName, hostName string) string {
	if name := firstLabel(dnsName); name != "" {
		return strings.ToLower(name)
	}
	return strings.ToLower(hostName)
}

func firstLabel(name string) string {
	name = strings.TrimSuffix(name, ".")
	if i := strings.IndexByte(name, '.'); i >= 0 {
		return name[:i]
	}
	return name
}
