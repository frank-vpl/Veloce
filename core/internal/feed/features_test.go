package feed

import (
	"encoding/json"
	"strings"
	"testing"
)

func asMap(t *testing.T, raw string) M {
	t.Helper()
	var m M
	if err := json.Unmarshal([]byte(raw), &m); err != nil {
		t.Fatal(err)
	}
	return m
}
func TestNetworkOverrides(t *testing.T) {
	p := testPolicy()
	p.FakeDNS = true
	p.Mux = "h2mux"
	p.MuxStreams = 12
	p.MuxPadding = true
	p.Fragment = "segment"
	p.FragmentDelay = 300
	p.MTU = 1400
	p.ShareLAN = true
	p.LANAddress = "192.168.10.4"
	p.LANPassword = "example-only-pass"
	p.LANPort = 2080
	raw, e := Build(one(t, link1).Out, p, t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	doc := asMap(t, raw)
	if obj(doc["log"])["level"] != "warn" {
		t.Fatal("default log")
	}
	proxy := head(doc["outbounds"])
	if obj(proxy["tls"])["fragment_fallback_delay"] != "300ms" {
		t.Fatal("fragment")
	}
	if num(obj(proxy["multiplex"])["max_streams"]) != 12 {
		t.Fatal("mux")
	}
	dns := obj(doc["dns"])
	if len(list(dns["servers"])) != 3 || head(dns["rules"])["server"] != "fake" {
		t.Fatal("fake DNS")
	}
	in := list(doc["inbounds"])
	if len(in) != 2 || num(obj(in[0])["mtu"]) != 1400 || obj(in[1])["listen"] != p.LANAddress ||
		head(obj(in[1])["users"])["username"] != "veloce" {
		t.Fatal("LAN binding")
	}
	p.LANAddress = "0.0.0.0"
	if _, e = Build(one(t, link1).Out, p, ""); e == nil {
		t.Fatal("wildcard should fail")
	}
	p.ShareLAN = false
	p.MuxStreams = 0
	if p.Validate() == nil {
		t.Fatal("stream bounds")
	}
}
func TestRealDelayIsolated(t *testing.T) {
	p := testPolicy()
	p.Iran = "auto"
	raw, e := ProbeConfig(one(t, link2).Out, p)
	if e != nil {
		t.Fatal(e)
	}
	doc := asMap(t, raw)
	if doc["inbounds"] != nil || len(list(doc["outbounds"])) != 1 || head(doc["outbounds"])["type"] != "trojan" ||
		obj(doc["route"])["final"] != "probe" {
		t.Fatal("probe must use only requested node")
	}
	if _, e = ProbeConfig(M{"_config": M{}}, p); e == nil {
		t.Fatal("group test must not report a direct time")
	}
}
func TestWireGuard(t *testing.T) {
	text := "[Interface]\nPrivateKey = example-only\nAddress=10.6.1.1/32, fd00::4/128\n[Peer]\nPublicKey=example-only\nEndpoint=[2001:db8::1]:51820\nAllowedIPs=0.0.0.0/0, ::/0\n"
	n := one(t, text)
	if n.Type != "wireguard" || n.Port != 51820 {
		t.Fatal("wireguard parse")
	}
	raw, e := Build(n.Out, testPolicy(), "")
	if e != nil {
		t.Fatal(e)
	}
	if head(asMap(t, raw)["endpoints"])["type"] != "wireguard" {
		t.Fatal("endpoint")
	}
	if _, e = Parse(text + "\nPostUp = ignored"); e == nil {
		t.Fatal("unsupported hook")
	}
}
func TestNativeFields(t *testing.T) {
	v := M{"type": "vless", "tag": "Home", "server": "node.example", "server_port": 443,
		"uuid": "11111111-2222-4333-8444-555555555555", "tls": M{"enabled": true, "min_version": "1.3"},
		"connect_timeout": "6s", "tcp_fast_open": true, "multiplex": M{"enabled": true, "protocol": "smux"}}
	n, e := Native(v, "outbound", "")
	if e != nil {
		t.Fatal(e)
	}
	raw, e := Build(n.Out, testPolicy(), "")
	if e != nil {
		t.Fatal(e)
	}
	if !strings.Contains(raw, "tcp_fast_open") || !strings.Contains(raw, "min_version") {
		t.Fatal("fields lost")
	}
	v["tls"] = M{"enabled": true, "certificate_path": "/tmp/key"}
	if _, e = Native(v, "outbound", ""); e == nil {
		t.Fatal("local file access")
	}
}
func TestNativePolicy(t *testing.T) {
	conf := M{"outbounds": []any{M{"type": "socks", "tag": "exit", "server": "192.0.2.1", "server_port": 1080}},
		"route": M{"final": "exit"}}
	n, e := Native(conf, "config", "Manual")
	if e != nil {
		t.Fatal(e)
	}
	raw, e := Build(n.Out, testPolicy(), "")
	if e != nil {
		t.Fatal(e)
	}
	doc := asMap(t, raw)
	if obj(doc["route"])["final"] != "exit" || head(doc["inbounds"])["type"] != "tun" {
		t.Fatal("policy")
	}
	conf["inbounds"] = []any{M{"type": "mixed", "listen": "0.0.0.0"}}
	if _, e = Native(conf, "config", ""); e == nil {
		t.Fatal("listener was accepted")
	}
}
