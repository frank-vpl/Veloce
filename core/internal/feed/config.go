// Core configuration builder: DNS, routing and TUN options.
package feed

import (
	"encoding/json"
	"errors"
	"net"
	"net/url"
	"path/filepath"
	"strings"
)

type Policy struct {
	DNS                                                        string
	Bootstrap                                                  string
	DNSDirect                                                  bool
	NoCache                                                    bool
	IPStrategy                                                 string
	MTU                                                        int
	Stack                                                      string
	BypassLAN                                                  bool
	Iran                                                       string
	GeoIP                                                      bool
	GeoSite                                                    bool
	FakeDNS, MuxPadding, WarmDelay, ShareLAN                   bool
	LogLevel, Mux, Fragment, ProbeURL, LANAddress, LANPassword string
	MuxStreams, FragmentDelay, ProbeTimeout, LANPort           int
}

func DNSOptions(address string) (M, error) {
	bad := errors.New("invalid resolver")
	if !strings.Contains(address, "://") {
		if net.ParseIP(address) == nil {
			return nil, bad
		}
		address = "udp://" + net.JoinHostPort(address, "53")
	}
	u, e := url.Parse(address)
	if e != nil || !hostOK(u.Hostname()) || u.User != nil || u.RawQuery != "" || u.Fragment != "" {
		return nil, bad
	}
	o := M{"type": u.Scheme, "server": u.Hostname()}
	if u.Port() != "" {
		n := num(u.Port())
		if n < 1 || n > 65535 {
			return nil, bad
		}
		o["server_port"] = n
	}
	switch u.Scheme {
	case "https":
		o["path"] = first(u.Path, "/dns-query")
	case "tls", "tcp", "udp":
		if u.Path != "" && u.Path != "/" {
			return nil, bad
		}
	default:
		return nil, bad
	}
	if u.Scheme == "tls" || u.Scheme == "https" {
		o["tls"] = M{"enabled": true, "server_name": u.Hostname()}
	}
	return o, nil
}
func (p Policy) Validate() error {
	if _, e := DNSOptions(p.DNS); e != nil {
		return e
	}
	switch p.LogLevel {
	case "", "off", "trace", "debug", "info", "warn", "error", "fatal", "panic":
	default:
		return errors.New("unknown log level")
	}
	switch p.Mux {
	case "off", "":
	case "smux", "yamux", "h2mux":
		if p.MuxStreams < 1 || p.MuxStreams > 256 {
			return errors.New("invalid streams")
		}
	default:
		return errors.New("invalid multiplex protocol")
	}
	switch p.Fragment {
	case "off", "", "record", "disorder":
	case "segment":
		if p.FragmentDelay < 1 || p.FragmentDelay > 5000 {
			return errors.New("invalid fallback")
		}
	default:
		return errors.New("invalid TLS fragment mode")
	}
	if p.ShareLAN && (p.LANPort < 1024 || p.LANPort > 65535 || len(p.LANPassword) < 12 || len(p.LANPassword) > 128) {
		return errors.New("invalid LAN settings")
	}
	if p.ProbeURL != "" {
		u, e := url.Parse(p.ProbeURL)
		if e != nil || u.Scheme != "https" || !hostOK(u.Hostname()) || u.User != nil || u.Fragment != "" || p.ProbeTimeout < 2 || p.ProbeTimeout > 30 {
			return errors.New("invalid test settings")
		}
	}
	if net.ParseIP(p.Bootstrap) == nil {
		return errors.New("bootstrap must be an IP")
	}
	if p.MTU < 1280 || p.MTU > 9000 {
		return errors.New("invalid MTU")
	}
	switch p.IPStrategy {
	case "prefer_ipv4", "prefer_ipv6", "ipv4_only", "ipv6_only", "":
	default:
		return errors.New("bad strategy")
	}
	switch p.Stack {
	case "mixed", "system", "gvisor":
	default:
		return errors.New("bad stack")
	}
	switch p.Iran {
	case "off", "auto", "custom":
	default:
		return errors.New("bad routing mode")
	}
	return nil
}
func Build(out M, p Policy, home string) (string, error) {
	if e := p.Validate(); e != nil {
		return "", e
	}
	if raw := obj(out["_config"]); raw != nil {
		return fullConfig(raw, p)
	}
	o, endpoint, e := prepared(out, p)
	if e != nil {
		return "", e
	}
	o["tag"] = "proxy"
	// Bootstrap resolves only infrastructure names, independent of the proxy.
	boot := M{"type": "udp", "tag": "bootstrap", "server": p.Bootstrap, "server_port": 53}
	remote, _ := DNSOptions(p.DNS)
	remote["tag"] = "resolver"
	if !p.DNSDirect {
		remote["detour"] = "proxy"
	} else if net.ParseIP(str(remote["server"])) == nil {
		remote["domain_resolver"] = "bootstrap"
	}
	if server := str(o["server"]); server != "" && net.ParseIP(server) == nil && o["domain_resolver"] == nil {
		o["domain_resolver"] = "bootstrap"
	}
	directDNS := M{"type": "local", "tag": "direct-dns"}
	dns := M{"servers": []M{boot, remote, directDNS}, "final": "resolver", "reverse_mapping": true, "disable_cache": p.NoCache}
	if p.IPStrategy != "" {
		dns["strategy"] = p.IPStrategy
	}
	if p.FakeDNS {
		fake := M{"type": "fakeip", "tag": "fake", "inet4_range": "198.18.0.0/15", "inet6_range": "2001:2::/48"}
		dns["servers"] = []M{boot, remote, directDNS, fake}
		var filters []M
		if p.Iran == "auto" || p.Iran == "custom" && p.GeoSite {
			filters = append(filters, M{"rule_set": []string{"geosite-ir"}, "action": "route", "server": "resolver"},
				M{"domain_suffix": []string{".ir", ".xn--mgba3a4f16a"}, "action": "route", "server": "resolver"})
		}
		dns["rules"] = append(filters, M{"inbound": []string{"vpn-in"}, "query_type": []string{"A", "AAAA"}, "action": "route", "server": "fake"})
	}
	if !p.FakeDNS && (p.Iran == "auto" || p.Iran == "custom" && p.GeoSite) {
		dns["rules"] = []M{
			{"rule_set": []string{"geosite-ir"}, "action": "route", "server": "direct-dns"},
			{"domain_suffix": []string{".ir", ".xn--mgba3a4f16a"}, "action": "route", "server": "direct-dns"},
		}
	}
	rules := []M{{"port": 53, "action": "hijack-dns"}, {"protocol": "quic", "action": "reject"}, {"action": "sniff", "timeout": "300ms", "override_destination": true}, {"protocol": "dns", "action": "hijack-dns"}}
	var sets []M
	if p.FakeDNS && (p.BypassLAN || p.Iran == "auto" || p.Iran == "custom" && p.GeoIP) {
		rules = append(rules, M{"action": "resolve", "server": "resolver"})
	}
	if p.BypassLAN {
		rules = append(rules, M{"ip_is_private": true, "action": "route", "outbound": "direct"})
	}
	include := func(name string) {
		sets = append(sets, M{"type": "local", "tag": name, "format": "binary", "path": filepath.Join(home, name+".srs")})
		rules = append(rules, M{"rule_set": []string{name}, "action": "route", "outbound": "direct"})
	}
	if p.Iran == "auto" || p.Iran == "custom" && p.GeoSite {
		rules = append(rules, M{"domain_suffix": []string{".ir", ".xn--mgba3a4f16a"}, "action": "route", "outbound": "direct"})
		include("geosite-ir")
	}
	if p.Iran == "auto" || p.Iran == "custom" && p.GeoIP {
		include("geoip-ir")
	}
	route := M{"auto_detect_interface": true, "default_domain_resolver": "bootstrap", "rules": rules, "final": "proxy"}
	if len(sets) > 0 {
		route["rule_set"] = sets
	}
	tun := M{"type": "tun", "tag": "vpn-in", "mtu": p.MTU, "stack": p.Stack, "auto_route": true, "strict_route": true,
		"address": []string{"172.19.0.1/30", "fdfe:dcba:9876::1/126"}}
	inputs, e := userInbounds(tun, p)
	if e != nil {
		return "", e
	}
	doc := M{"log": logs(p), "dns": dns, "inbounds": inputs, "route": route}
	direct := M{"type": "direct", "tag": "direct"}
	if endpoint {
		doc["endpoints"] = []M{o}
		doc["outbounds"] = []M{direct}
	} else {
		doc["outbounds"] = []M{o, direct}
	}
	b, e := json.Marshal(doc)
	return string(b), e
}
