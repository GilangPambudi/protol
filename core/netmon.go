//go:build android

package core

import (
	"net"
	"net/netip"
	"sync"
	"time"

	"tailscale.com/net/netmon"
)

func registerPlatform() {
	netmon.RegisterInterfaceGetter(interfaces)
}

func reportNetwork(ifName, gateway string) {
	setDefaultInterface(ifName)
	netmon.UpdateLastKnownDefaultRouteInterface(ifName)
	netmon.UpdateLastKnownDefaultGateway(gateway)
}

var defaultInterface struct {
	sync.Mutex
	name  string
	known bool
}

func setDefaultInterface(name string) {
	defaultInterface.Lock()
	defer defaultInterface.Unlock()
	defaultInterface.name = name
	defaultInterface.known = true
}

func interfaces() ([]netmon.Interface, error) {
	defaultInterface.Lock()
	name, known := defaultInterface.name, defaultInterface.known
	defaultInterface.Unlock()
	if known && name == "" {
		return nil, nil
	}
	return interfacesNamed(name, outboundAddrs()), nil
}

func interfacesNamed(name string, addrs []net.Addr) []netmon.Interface {
	if len(addrs) == 0 {
		return nil
	}
	if name == "" {
		name = "android"
	}
	return []netmon.Interface{{
		Interface: &net.Interface{Index: 1, MTU: 1500, Name: name, Flags: net.FlagUp | net.FlagRunning},
		AltAddrs:  addrs,
	}}
}

func outboundAddrs() []net.Addr {
	var addrs []net.Addr
	if ip, ok := outboundIP("udp4", "8.8.8.8:53"); ok {
		addrs = append(addrs, &net.IPNet{IP: ip.AsSlice(), Mask: net.CIDRMask(32, 32)})
	}
	if ip, ok := outboundIP("udp6", "[2001:4860:4860::8888]:53"); ok {
		addrs = append(addrs, &net.IPNet{IP: ip.AsSlice(), Mask: net.CIDRMask(128, 128)})
	}
	return addrs
}

func outboundIP(network, addr string) (netip.Addr, bool) {
	d := net.Dialer{Timeout: 2 * time.Second}
	c, err := d.Dial(network, addr)
	if err != nil {
		return netip.Addr{}, false
	}
	defer c.Close()
	ua, ok := c.LocalAddr().(*net.UDPAddr)
	if !ok {
		return netip.Addr{}, false
	}
	ip, ok := netip.AddrFromSlice(ua.IP)
	if !ok {
		return netip.Addr{}, false
	}
	ip = ip.Unmap()
	if ip.IsLoopback() || ip.IsUnspecified() {
		return netip.Addr{}, false
	}
	return ip, true
}
